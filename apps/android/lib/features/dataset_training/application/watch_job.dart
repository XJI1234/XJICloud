import 'dart:async';

import '../../../shared/domain/cancellation.dart';
import '../../../shared/domain/domain_error.dart';
import '../../../shared/domain/result.dart';
import '../domain/job_event_port.dart';
import '../domain/job_policy.dart';
import '../domain/training_job.dart';
import '../domain/training_job_repository.dart';

/// Only two known server times can prove one observation predates another.
bool _isBefore(DateTime? left, DateTime? right) =>
    left != null && right != null && left.isBefore(right);

final class JobWatchLease {
  JobWatchLease(this._release);
  void Function()? _release;
  void release() {
    _release?.call();
    _release = null;
  }
}

/// One subscription per account generation/job, shared by home and detail.
final class JobWatchers {
  JobWatchers(this.repository, this.events);
  final TrainingJobRepository repository;
  final JobEventPort events;
  final _watches = <String, _WatchJob>{};
  bool _foreground = true;
  JobWatchLease retain(
    String id,
    int generation,
    bool Function() current,
    void Function(TrainingJob) onChange, {
    TrainingJob? initialSnapshot,
    void Function(DomainError)? onError,
  }) {
    final key = '$generation:$id';
    final watch = _watches.putIfAbsent(
      key,
      () =>
          _WatchJob(repository, events, id, generation, current)
            ..snapshot = initialSnapshot,
    );
    final observer = _Observer(onChange, onError);
    watch.observers.add(observer);
    if (watch.snapshot != null) onChange(watch.snapshot!);
    if (_foreground) watch.start();
    return JobWatchLease(() {
      watch.observers.remove(observer);
      if (watch.observers.isEmpty) {
        watch.stop();
        _watches.remove(key);
      }
    });
  }

  void foreground(bool value) {
    _foreground = value;
    for (final w in _watches.values) {
      value ? w.start() : w.stop();
    }
  }

  /// 立即校正并重新开始已确认结束的观察（例如取消响应带回新的 pending）。
  void refresh(String id, int generation) =>
      _watches['$generation:$id']?.refresh();

  /// Reconcile a pending cancellation from a complete list or mutation response.
  void reconcileCancellation(TrainingJob job, int generation) {
    final watch = _watches['$generation:${job.id}'];
    if (watch == null || _isBefore(job.updatedAt, watch._observedAt)) return;
    watch.snapshot = job;
    watch._lastEvent = null;
    watch._closeEvents();
    watch.refresh();
  }

  void dispose() {
    for (final w in _watches.values) {
      w.stop();
    }
    _watches.clear();
  }
}

final class _Observer {
  _Observer(this.change, this.error);
  final void Function(TrainingJob) change;
  final void Function(DomainError)? error;
}

final class _WatchJob {
  _WatchJob(
    this.repository,
    this.events,
    this.id,
    this.generation,
    this.current,
  );
  final TrainingJobRepository repository;
  final JobEventPort events;
  final String id;
  final int generation;
  final bool Function() current;
  final observers = <_Observer>[];
  TrainingJob? snapshot;
  JobProgress? _lastEvent;
  Timer? _timer;
  Cancellation? _connection;
  StreamSubscription<JobProgress>? _subscription;
  int _revision = 0, _request = 0, _epoch = 0;
  bool _active = false, _degraded = false, _finished = false;
  bool get valid => _active && current() && observers.isNotEmpty;

  /// The first SSE event may arrive before a full snapshot is available.
  DateTime? get _observedAt => _lastEvent?.updatedAt ?? snapshot?.updatedAt;

  void start() {
    if (_active) return;
    _active = true;
    _finished = false;
    _epoch++;
    refresh();
    // 终态快照只需完整 GET 校正；确认仍在清理时才重新订阅。
    if (snapshot == null || isActiveJob(snapshot!.status)) _connect();
  }

  void stop() {
    _active = false;
    _epoch++;
    _cancelTimer();
    _closeEvents();
  }

  /// 立即 GET 完整快照，并按结果重新判定是否继续观察；也可唤醒已停止的观察。
  void refresh() {
    _finished = false;
    _schedule();
    unawaited(_load());
  }

  void _emit() {
    if (valid && snapshot != null) {
      for (final o in List.of(observers)) {
        o.change(snapshot!);
      }
    }
  }

  void _closeEvents() {
    final connection = _connection;
    _connection = null;
    connection?.cancel();
    _subscription?.cancel();
    _subscription = null;
  }

  void _cancelTimer() {
    _timer?.cancel();
    _timer = null;
  }

  void _schedule() {
    _cancelTimer();
    if (!valid || _finished) return;
    _timer = Timer(Duration(seconds: _degraded ? 5 : 15), refresh);
  }

  void _connect() {
    if (!valid || _connection != null || _finished) return;
    final token = Cancellation();
    _connection = token;
    void failed([Object? error]) {
      if (!valid || _connection != token) return;
      _closeEvents();
      _degraded = true;
      _schedule();
      if (error is DomainError) {
        for (final o in List.of(observers)) {
          o.error?.call(error);
        }
      }
    }

    _subscription = events
        .subscribe(id, generation, token)
        .listen(
          (event) {
            if (!valid || _connection != token || event.jobId != id) return;
            if (_isBefore(event.updatedAt, _observedAt)) return;
            _revision++;
            _lastEvent = event;
            final wasDegraded = _degraded;
            _degraded = false;
            snapshot = snapshot?.progressUpdate(event);
            _emit();
            if (!isActiveJob(event.status)) {
              // 终态事件没有产物/详细错误；先取完整快照，CANCELLED 同时关闭 SSE。
              if (event.status == JobStatus.cancelled) _closeEvents();
              refresh();
            } else if (wasDegraded) {
              _schedule();
            }
          },
          onError: failed,
          onDone: () => failed(),
        );
  }

  Future<void> _load() async {
    if (!valid) return;
    final epoch = _epoch, revision = _revision, request = ++_request;
    final result = await repository.get(id, generation);
    if (!valid || epoch != _epoch || request != _request) return;
    if (result case Failure<TrainingJob>(:final error)) {
      _degraded = true;
      _schedule();
      for (final o in List.of(observers)) {
        o.error?.call(error);
      }
      return;
    }
    final full = (result as Success<TrainingJob>).value;
    if (full.id != id) return;
    if (revision != _revision) {
      if (snapshot == null && _lastEvent != null) {
        snapshot = full.progressUpdate(_lastEvent!);
        _emit();
      }
      return;
    }
    // 终态事件必须由完整快照补齐；严格更旧的响应既不能确认清理结束，也不能覆盖较新状态。
    final observedStatus =
        _lastEvent?.status ??
        (snapshot?.status == JobStatus.cancelled && shouldWatchJob(snapshot!)
            ? JobStatus.cancelled
            : null);
    final currentTime = _observedAt;
    final pendingTerminal =
        observedStatus != null &&
        !isActiveJob(observedStatus) &&
        full.status != observedStatus &&
        !_isBefore(currentTime, full.updatedAt);
    if (pendingTerminal || _isBefore(full.updatedAt, currentTime)) {
      _degraded = true;
      _schedule();
      return;
    }
    snapshot = full;
    _lastEvent = null;
    _degraded = false;
    _emit();
    if (!shouldWatchJob(full)) {
      // 终态且取消/清理都已收敛：完整快照已证明云资源结束，停止观察。
      _finished = true;
      _cancelTimer();
      _closeEvents();
      return;
    }
    if (isActiveJob(full.status)) {
      _connect();
    } else {
      // 终态但仍是 pending：关闭 SSE，保留 15 秒完整 GET 直到两项归零。
      _closeEvents();
    }
    _schedule();
  }
}
