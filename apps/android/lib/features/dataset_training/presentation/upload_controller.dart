import 'dart:async';

import 'package:flutter/foundation.dart';

import '../../../shared/domain/result.dart';
import '../../../shared/domain/domain_error.dart';
import '../../../shared/domain/cancellation.dart';
import '../../identity/domain/session_access.dart';
import '../domain/selected_image.dart';
import '../domain/dataset_manifest.dart';
import '../domain/training_job.dart';
import '../domain/training_job_repository.dart';
import '../domain/training_output_port.dart';
import '../domain/object_storage_port.dart';
import '../domain/job_event_port.dart';
import '../domain/job_policy.dart';
import '../domain/upload_checkpoint_port.dart';
import '../application/prepare_dataset.dart';
import '../application/submit_dataset.dart';
import '../application/resume_dataset.dart';
import '../application/watch_job.dart';
import '../application/mutate_job.dart';

/// Account-scoped owner of the fixed-target upload and shared foreground watchers.
final class UploadController extends ChangeNotifier {
  UploadController(
    this.repository,
    this.sources,
    ObjectStoragePort storage,
    this.checkpoints,
    JobEventPort events,
    this.sessions, {
    this.outputs,
  }) : submitter = SubmitDataset(repository, sources, storage, checkpoints),
       watchers = JobWatchers(repository, events);
  final TrainingJobRepository repository;
  final ImageSourcePort sources;
  final UploadCheckpointPort checkpoints;
  final SessionAccess sessions;
  final TrainingOutputPort? outputs;
  final SubmitDataset submitter;
  final JobWatchers watchers;
  String? userId, targetProjectId;
  int userGeneration = -1;
  DatasetManifest? draft;
  DatasetCheckpoint? checkpoint;
  DatasetTicket? _ticket;
  DomainError? error;
  bool busy = false, restoring = false, paused = false;
  bool _preparing = false, _foreground = true, _disposed = false;
  int sentBytes = 0, totalBytes = 0;
  Cancellation? _cancellation;
  Future<void> _operation = Future.value(), _restoreTask = Future.value();
  final _jobs = <String, List<TrainingJob>>{};
  final _datasets = <String, List<Dataset>>{};
  final _projectRefs = <String, int>{};
  final _leases = <String, JobWatchLease>{};
  final _loading = <String>{};
  final _listErrors = <String, DomainError>{};
  final _versions = <String, int>{};
  final _projectEpoch = <String, int>{};
  final _mutating = <String>{};
  final _downloads = <String, Cancellation>{};
  final _downloadTasks = <String, Future<void>>{};
  final _downloadProjects = <String, String>{};
  final _localOutputs = <String, TrainingOutputRef>{};
  final outputBytes = <String, int>{};
  bool _current(int g) =>
      !_disposed &&
      g == userGeneration &&
      g == sessions.generation &&
      userId == sessions.session?.userId &&
      userId != null;
  void _notify() {
    if (!_disposed) notifyListeners();
  }

  List<TrainingJob> jobsFor(String p) => _jobs[p] ?? const [];
  List<Dataset> datasetsFor(String p) => _datasets[p] ?? const [];
  bool loading(String p) => _loading.contains(p);
  DomainError? listError(String p) => _listErrors[p];
  bool mutating(String id) => _mutating.contains(id);
  bool downloading(String id) => _downloads.containsKey(id);
  TrainingOutputRef? outputFor(String id) => _localOutputs[id];
  void synchronize() {
    if (userGeneration == sessions.generation &&
        userId == sessions.session?.userId) {
      return;
    }
    final abandoned = checkpoint == null ? draft : null;
    if (abandoned != null) {
      for (final image in abandoned.files) {
        unawaited(sources.release(image.source));
      }
    }
    if (outputs != null) {
      for (final output in _localOutputs.values) {
        unawaited(outputs!.remove(output));
      }
    }
    pause();
    watchers.dispose();
    userGeneration = sessions.generation;
    userId = sessions.session?.userId;
    draft = null;
    checkpoint = null;
    _ticket = null;
    targetProjectId = null;
    error = null;
    busy = false;
    restoring = false;
    _preparing = false;
    paused = false;
    sentBytes = totalBytes = 0;
    _jobs.clear();
    _datasets.clear();
    _projectRefs.clear();
    _leases.clear();
    _loading.clear();
    _listErrors.clear();
    _versions.clear();
    _projectEpoch.clear();
    _mutating.clear();
    _downloads.clear();
    _downloadTasks.clear();
    _downloadProjects.clear();
    _localOutputs.clear();
    outputBytes.clear();
    _notify();
    if (userId != null) _restoreTask = _restore(userId!, userGeneration);
  }

  Future<void> _restore(String user, int g) async {
    restoring = true;
    _notify();
    final result = await checkpoints.read(user);
    if (!_current(g)) return;
    if (result case Success<DatasetCheckpoint?>(value: final state?)) {
      checkpoint = state;
      draft = state.manifest;
      targetProjectId = state.projectId;
      totalBytes = state.manifest.totalBytes;
      paused = true;
      error = DomainError(
        state.phase == DatasetUploadPhase.completed
            ? 'upload_completed_storage'
            : state.jobId == null
            ? 'dataset_create_uncertain'
            : 'dataset_restart_required',
      );
    } else if (result case Failure<DatasetCheckpoint?>(:final error)) {
      this.error = error;
    }
    restoring = false;
    _notify();
  }

  void foreground() {
    _foreground = true;
    watchers.foreground(true);
    final g = userGeneration;
    _operation.then<void>((_) {
      if (_current(g) && _foreground && checkpoint?.jobId != null && !busy) {
        resume();
      }
    }, onError: (Object _, StackTrace _) {});
  }

  void background() {
    _foreground = false;
    watchers.foreground(false);
    if (!_preparing) pause();
    for (final c in _downloads.values) {
      c.cancel();
    }
  }

  void pause() {
    _cancellation?.cancel();
    for (final c in _downloads.values) {
      c.cancel();
    }
    paused = checkpoint != null;
    _notify();
  }

  Future<void> choose(String projectId, {bool directory = false}) {
    if (busy ||
        restoring ||
        checkpoint != null ||
        draft != null ||
        userId == null) {
      return Future.value();
    }
    final g = userGeneration, c = Cancellation();
    _cancellation = c;
    targetProjectId = projectId;
    busy = true;
    _preparing = true;
    error = null;
    _notify();
    return _operation = () async {
      try {
        final result = await sources.choose(directory, c);
        if (result case Success<List<SelectedImage>?>(value: final selected?)) {
          if (!_current(g) || c.isCancelled) {
            for (final image in selected) {
              await sources.release(image);
            }
            return;
          }
          final prepared = prepareDataset(selected);
          if (prepared case Success<DatasetManifest>(:final value)) {
            draft = value;
            totalBytes = value.totalBytes;
          } else {
            for (final image in selected) {
              await sources.release(image);
            }
            if (_current(g)) {
              error = (prepared as Failure<DatasetManifest>).error;
            }
          }
        } else if (result case Failure<List<SelectedImage>?>(:final error)) {
          if (_current(g)) this.error = error;
        }
      } finally {
        if (_current(g)) {
          if (draft == null && checkpoint == null) {
            targetProjectId = null;
          }
          busy = false;
          _preparing = false;
          _notify();
        }
      }
    }();
  }

  Future<void> submit(String name) {
    if (!_foreground ||
        busy ||
        restoring ||
        checkpoint != null ||
        draft == null ||
        targetProjectId == null ||
        userId == null) {
      return Future.value();
    }
    if (name.trim().isEmpty || name.trim().length > 256) {
      error = const DomainError('dataset_validation');
      _notify();
      return Future.value();
    }
    final g = userGeneration,
        c = Cancellation(),
        manifest = draft!,
        project = targetProjectId!,
        user = userId!;
    _cancellation = c;
    busy = true;
    paused = false;
    error = null;
    _notify();
    return _operation = () async {
      try {
        final created = await submitter.create(
          user,
          project,
          name,
          manifest,
          g,
          () => _current(g),
          cancellation: c,
          onCheckpoint: (state) {
            if (_current(g)) {
              checkpoint = state;
              _notify();
            }
          },
        );
        if (!_current(g)) return;
        if (created case Success<DatasetTicket>(:final value)) {
          _ticket = value;
          if (!c.isCancelled) await _run(g, c, resume: false);
        } else {
          error = (created as Failure<DatasetTicket>).error;
          if (checkpoint?.jobId == null) await refresh(project);
        }
      } finally {
        if (_current(g)) {
          busy = false;
          paused = c.isCancelled;
          _notify();
        }
      }
    }();
  }

  Future<void> resume({bool retryCompletion = false}) {
    if (!_foreground ||
        busy ||
        restoring ||
        checkpoint == null ||
        userId == null) {
      return Future.value();
    }
    final g = userGeneration, c = Cancellation();
    _cancellation = c;
    busy = true;
    paused = false;
    error = null;
    _notify();
    return _operation = () async {
      try {
        await _run(g, c, resume: true, retryCompletion: retryCompletion);
      } finally {
        if (_current(g)) {
          busy = false;
          paused = c.isCancelled;
          _notify();
        }
      }
    }();
  }

  Future<void> _run(
    int g,
    Cancellation c, {
    required bool resume,
    bool retryCompletion = false,
  }) async {
    final state = checkpoint;
    if (state == null) return;
    void changed(DatasetCheckpoint next) {
      if (_current(g)) {
        checkpoint = next;
        _notify();
      }
    }

    void progress(int n, int total) {
      if (_current(g) && !c.isCancelled) {
        sentBytes = n;
        totalBytes = total;
        _notify();
      }
    }

    final result = resume
        ? await ResumeDataset(submitter)(
            state,
            _ticket,
            g,
            c,
            () => _current(g),
            retryCompletion: retryCompletion,
            onCheckpoint: changed,
            onProgress: progress,
          )
        : await submitter.run(
            state,
            _ticket!,
            g,
            c,
            () => _current(g),
            onCheckpoint: changed,
            onProgress: progress,
          );
    if (!_current(g)) return;
    if (result case Failure<Dataset>(:final error)) {
      this.error = error;
      if (error.code == 'signature_expired' ||
          error.code == 'dataset_restart_required') {
        _ticket = null;
      }
    } else {
      final dataset = (result as Success<Dataset>).value;
      _datasets[dataset.projectId] = [
        dataset,
        ...datasetsFor(dataset.projectId).where((row) => row.id != dataset.id),
      ];
      if (dataset.job != null) _updateJob(dataset.job!);
      _ticket = null;
      final removed = await checkpoints.remove(state.userId);
      if (!_current(g)) return;
      if (removed is Failure<void>) {
        error = removed.error;
        return;
      }
      checkpoint = null;
      draft = null;
      targetProjectId = null;
      for (final file in state.manifest.files) {
        final released = await sources.release(file.source);
        if (released is Failure<void> && _current(g)) error = released.error;
      }
      if (_current(g)) await refresh(state.projectId);
    }
  }

  void Function() retainProject(String project) {
    final g = userGeneration;
    _projectRefs.update(project, (n) => n + 1, ifAbsent: () => 1);
    _reconcileWatches(project, g);
    scheduleMicrotask(() {
      if (_current(g) && _projectRefs.containsKey(project)) refresh(project);
    });
    var released = false;
    return () {
      if (released) return;
      released = true;
      if (!_current(g)) return;
      final n = (_projectRefs[project] ?? 1) - 1;
      if (n <= 0) {
        _projectRefs.remove(project);
        for (final job in jobsFor(project)) {
          _leases.remove(job.id)?.release();
        }
      } else {
        _projectRefs[project] = n;
      }
    };
  }

  /// 只为仍需观察的任务保留共享 watcher；上一轮已确认结束而现在又需要观察时，
  /// 用 refresh 唤醒已结束的 watcher（不重建订阅、不重置健康轮询）。
  void _reconcileWatches(
    String project,
    int g, {
    Map<String, TrainingJob> previous = const {},
  }) {
    if (!_projectRefs.containsKey(project) || !_current(g)) return;
    for (final job in jobsFor(project)) {
      final hadLease = _leases.containsKey(job.id), before = previous[job.id];
      _watchJob(job, g);
      if (!hadLease || before == null || !shouldWatchJob(job)) continue;
      if (job.status == JobStatus.cancelled &&
          (before.status != job.status || !shouldWatchJob(before))) {
        watchers.reconcileCancellation(job, g);
      } else if (!shouldWatchJob(before)) {
        watchers.refresh(job.id, g);
      }
    }
  }

  void _watchJob(TrainingJob job, int g) {
    if (!_current(g) ||
        !_projectRefs.containsKey(job.projectId) ||
        !shouldWatchJob(job)) {
      return;
    }
    _leases.putIfAbsent(
      job.id,
      () => watchers.retain(
        job.id,
        g,
        () => _current(g),
        _updateJob,
        initialSnapshot: job,
        onError: (error) {
          if (_current(g)) {
            _listErrors[job.projectId] = error;
            _notify();
          }
        },
      ),
    );
  }

  /// 用取消返回的完整快照唤醒已结束的观察；健康观察立即校正一次。
  void _resumeWatch(TrainingJob job, int g) {
    if (!_leases.containsKey(job.id)) {
      _watchJob(job, g);
      return;
    }
    if (!shouldWatchJob(job)) return;
    if (job.status == JobStatus.cancelled) {
      watchers.reconcileCancellation(job, g);
    } else {
      watchers.refresh(job.id, g);
    }
  }

  void _updateJob(TrainingJob job) {
    final jobs = List.of(jobsFor(job.projectId)),
        index = jobs.indexWhere((j) => j.id == job.id);
    if (index < 0) {
      jobs.insert(0, job);
    } else {
      jobs[index] = job;
    }
    _jobs[job.projectId] = List.unmodifiable(jobs);
    _versions.update(job.id, (v) => v + 1, ifAbsent: () => 1);
    _notify();
  }

  Future<void> refresh(String project) async {
    final g = userGeneration,
        epoch = _projectEpoch[project] ?? 0,
        versions = Map.of(_versions);
    if (!_current(g) || _loading.contains(project)) return;
    _loading.add(project);
    _listErrors.remove(project);
    _notify();
    final result = await repository.list(project, g);
    if (!_current(g)) return;
    _loading.remove(project);
    if (epoch != (_projectEpoch[project] ?? 0)) {
      _notify();
      return;
    }
    if (result case Success<List<Dataset>>(:final value)) {
      _datasets[project] = List.unmodifiable(value);
      final incoming = value
          .where((row) => row.job != null)
          .map((row) => row.job!)
          .toList();
      final old = {for (final job in jobsFor(project)) job.id: job};
      _jobs[project] = [
        for (final job in incoming)
          if (versions[job.id] != _versions[job.id] && old[job.id] != null)
            old[job.id]!
          else
            job,
      ];
      for (final id in old.keys.where(
        (id) => !incoming.any((j) => j.id == id),
      )) {
        _leases.remove(id)?.release();
      }
      _reconcileWatches(project, g, previous: old);
    } else if (result case Failure<List<Dataset>>(:final error)) {
      _listErrors[project] = error;
    }
    _notify();
  }

  Future<void> resolveCandidate(String id) async {
    final state = checkpoint, g = userGeneration;
    if (state == null || state.jobId != null || busy) return;
    busy = true;
    _notify();
    try {
      final result = await repository.getDataset(state.projectId, id, g);
      if (!_current(g)) return;
      if (result case Success<Dataset>(:final value)
          when value.projectId == state.projectId) {
        final next = state.copy(
          jobId: value.id,
          phase: DatasetUploadPhase.uploading,
        );
        final saved = await checkpoints.write(next);
        if (!_current(g)) return;
        if (saved is Success<void>) {
          checkpoint = next;
          error = const DomainError('dataset_restart_required');
        } else {
          error = (saved as Failure<void>).error;
        }
      } else {
        error = result is Failure<Dataset>
            ? result.error
            : const DomainError('forbidden');
      }
    } finally {
      if (_current(g)) {
        busy = false;
        _notify();
      }
    }
  }

  /// Called only after the user has checked the authoritative candidate list.
  Future<void> confirmNoCreatedJob() async {
    if (checkpoint?.jobId != null || checkpoint == null || busy) return;
    final g = userGeneration, result = await checkpoints.remove(userId!);
    if (!_current(g)) return;
    if (result is Success<void>) {
      checkpoint = null;
      _ticket = null;
      error = null;
    } else {
      error = (result as Failure<void>).error;
    }
    _notify();
  }

  Future<void> restart() async {
    if (busy || checkpoint?.jobId == null) return;
    final name = checkpoint!.name;
    final cleared = await discard(keepDraft: true, onlyUploading: true);
    if (cleared && draft != null) await submit(name);
  }

  Future<bool> discard({
    bool keepDraft = false,
    bool onlyUploading = false,
  }) async {
    if (busy || restoring || userId == null) return false;
    final g = userGeneration, state = checkpoint, manifest = draft;
    busy = true;
    error = null;
    _notify();
    try {
      if (state?.jobId != null &&
          (state!.phase != DatasetUploadPhase.completed || onlyUploading)) {
        final actual = await repository.getDataset(
          state.projectId,
          state.jobId!,
          g,
        );
        if (!_current(g)) return false;
        if (actual case Failure<Dataset>(:final error)
            when error.code != 'not_found') {
          this.error = error;
          return false;
        }
        if (actual case Success<Dataset>(:final value)) {
          if (onlyUploading && value.status != DatasetStatus.uploading) {
            error = const DomainError('job_state');
            return false;
          }
          final removed = await repository.delete(value.id, g);
          if (!_current(g)) return false;
          if (removed case Failure<void>(:final error)) {
            this.error = error;
            return false;
          }
        }
      } else if (state != null && state.jobId == null) {
        error = const DomainError('dataset_create_uncertain');
        return false;
      }
      if (state != null) {
        final removed = await checkpoints.remove(state.userId);
        if (!_current(g)) return false;
        if (removed case Failure<void>(:final error)) {
          this.error = error;
          return false;
        }
      }
      checkpoint = null;
      _ticket = null;
      paused = false;
      if (!keepDraft) {
        draft = null;
        targetProjectId = null;
        if (manifest != null) {
          for (final file in manifest.files) {
            final result = await sources.release(file.source);
            if (!_current(g)) return false;
            if (result case Failure<void>(:final error)) {
              this.error = error;
            }
          }
        }
      }
      return true;
    } finally {
      if (_current(g)) {
        busy = false;
        _notify();
      }
    }
  }

  /// Starts training for a ready dataset and reloads its authoritative row.
  Future<void> startDataset(Dataset dataset) async {
    final g = userGeneration;
    if (!_current(g) || _mutating.contains(dataset.id)) return;
    _mutating.add(dataset.id);
    _notify();
    try {
      error = null;
      final result = await repository.startTraining(dataset.id, g);
      if (!_current(g)) return;
      if (result case Failure<TrainingJob>(:final error)) {
        this.error = error;
        return;
      }
      final job = (result as Success<TrainingJob>).value;
      if (job.projectId != dataset.projectId) {
        error = const DomainError('protocol');
        return;
      }
      final rows = datasetsFor(dataset.projectId);
      if (!rows.any((row) => row.id == dataset.id)) return;
      _projectEpoch.update(dataset.projectId, (v) => v + 1, ifAbsent: () => 1);
      _datasets[dataset.projectId] = List.unmodifiable([
        for (final row in rows) row.id == dataset.id ? row.withJob(job) : row,
      ]);
      _updateJob(job);
      _resumeWatch(job, g);
      await refresh(dataset.projectId);
    } finally {
      if (_current(g)) {
        _mutating.remove(dataset.id);
        _notify();
      }
    }
  }

  /// Deletes a dataset without a job, preserving it if the request fails.
  Future<void> deleteDataset(Dataset dataset) async {
    final g = userGeneration;
    if (!_current(g) || _mutating.contains(dataset.id)) return;
    _mutating.add(dataset.id);
    _notify();
    try {
      final current = datasetsFor(dataset.projectId)
          .where((row) => row.id == dataset.id)
          .firstOrNull;
      if (current == null || current.job != null) {
        error = const DomainError('job_state');
        return;
      }
      if (checkpoint?.jobId == dataset.id) {
        pause();
        await _operation;
        if (!_current(g)) return;
        final latest = datasetsFor(dataset.projectId)
            .where((row) => row.id == dataset.id)
            .firstOrNull;
        if (latest == null || latest.job != null) {
          error = const DomainError('job_state');
          return;
        }
      }
      error = null;
      final result = await repository.delete(dataset.id, g);
      if (!_current(g)) return;
      if (result case Failure<void>(:final error)) {
        this.error = error;
        return;
      }
      _projectEpoch.update(dataset.projectId, (v) => v + 1, ifAbsent: () => 1);
      _datasets[dataset.projectId] = datasetsFor(dataset.projectId)
          .where((row) => row.id != dataset.id)
          .toList();
      if (checkpoint?.jobId == dataset.id && userId != null) {
        final removed = await checkpoints.remove(userId!);
        if (!_current(g)) return;
        if (removed case Failure<void>(:final error)) {
          this.error = error;
          return;
        }
        final previousDraft = draft;
        checkpoint = null;
        _ticket = null;
        draft = null;
        targetProjectId = null;
        paused = false;
        if (previousDraft != null) {
          for (final image in previousDraft.files) {
            final released = await sources.release(image.source);
            if (released case Failure<void>(error: final releaseError)) {
              error = releaseError;
            }
          }
        }
      }
    } finally {
      if (_current(g)) {
        _mutating.remove(dataset.id);
        _notify();
      }
    }
  }

  Future<void> cancelJob(TrainingJob job) async {
    final g = userGeneration;
    if (!_current(g) || _mutating.contains(job.id)) return;
    _mutating.add(job.id);
    _notify();
    try {
      if (checkpoint?.jobId == job.id) {
        pause();
        await _operation;
        if (!_current(g)) return;
      }
      final current = jobsFor(job.projectId)
          .where((value) => value.id == job.id)
          .firstOrNull;
      if (current == null) {
        error = const DomainError('job_state');
        return;
      }
      final result = await MutateJob(repository).cancel(current, g);
      if (!_current(g)) return;
      if (result case Success<TrainingJob>(:final value)) {
        _updateJob(value);
        // 取消响应可能带回新的 pending：唤醒已结束的观察或立即校正现有观察。
        _resumeWatch(value, g);
      } else {
        error = (result as Failure<TrainingJob>).error;
      }
    } finally {
      if (_current(g)) {
        _mutating.remove(job.id);
        _notify();
      }
    }
  }

  Future<void> deleteJob(TrainingJob job) async {
    final g = userGeneration;
    if (!_current(g) || _mutating.contains(job.id)) return;
    _mutating.add(job.id);
    _notify();
    try {
      _downloads[job.id]?.cancel();
      await _downloadTasks[job.id];
      if (!_current(g)) return;
      final rows = datasetsFor(job.projectId)
          .where((row) => row.job?.id == job.id);
      final current = jobsFor(job.projectId)
          .where((value) => value.id == job.id)
          .firstOrNull;
      if (rows.isEmpty || current == null) {
        error = const DomainError('job_state');
        return;
      }
      final result = await MutateJob(repository)
          .delete(rows.first.id, current, g);
      if (!_current(g)) return;
      if (result is Success<void>) {
        _projectEpoch.update(job.projectId, (v) => v + 1, ifAbsent: () => 1);
        _jobs[job.projectId] = jobsFor(job.projectId)
            .where((j) => j.id != job.id)
            .toList();
        _datasets[job.projectId] = datasetsFor(job.projectId)
            .where((row) => row.job?.id != job.id)
            .toList();
        _leases.remove(job.id)?.release();
        final output = _localOutputs.remove(job.id);
        if (output != null) await outputs?.remove(output);
      } else {
        error = (result as Failure<void>).error;
      }
    } finally {
      if (_current(g)) {
        _mutating.remove(job.id);
        _notify();
      }
    }
  }

  Future<void> downloadOutput(TrainingJob job) {
    if (outputs == null ||
        userId == null ||
        _downloads.containsKey(job.id) ||
        job.status != JobStatus.completed) {
      return Future.value();
    }
    final g = userGeneration, user = userId!, c = Cancellation();
    _downloads[job.id] = c;
    _downloadProjects[job.id] = job.projectId;
    error = null;
    _notify();
    return _downloadTasks[job.id] = () async {
      try {
        var current = job;
        if (current.downloadUrl == null) {
          final full = await repository.get(job.id, g);
          if (!_current(g)) return;
          if (full case Success<TrainingJob>(:final value)) {
            current = value;
          } else {
            error = (full as Failure<TrainingJob>).error;
            return;
          }
        }
        for (var attempt = 0; attempt < 2; attempt++) {
          if (!_current(g) || c.isCancelled) return;
          if (current.downloadUrl == null) {
            error = const DomainError('output_unavailable');
            return;
          }
          final result = await outputs!.download(
            user,
            job.id,
            current.downloadUrl!,
            c,
            (n, total) {
              if (_current(g)) {
                outputBytes[job.id] = n;
                _notify();
              }
            },
          );
          if (!_current(g)) {
            if (result is Success<TrainingOutputRef>) {
              await outputs!.remove(result.value);
            }
            return;
          }
          if (result case Success<TrainingOutputRef>(:final value)) {
            final old = _localOutputs[job.id];
            _localOutputs[job.id] = value;
            if (old != null) await outputs!.remove(old);
            return;
          }
          final failure = (result as Failure<TrainingOutputRef>).error;
          if (failure.code != 'signature_expired') {
            error = failure;
            return;
          }
          if (attempt == 1) {
            error = const DomainError('output_url_expired');
            return;
          }
          final fresh = await repository.get(job.id, g);
          if (!_current(g)) return;
          if (fresh case Success<TrainingJob>(:final value)) {
            current = value;
            _updateJob(value);
          } else {
            error = (fresh as Failure<TrainingJob>).error;
            return;
          }
        }
      } finally {
        if (_current(g)) {
          _downloads.remove(job.id);
          _downloadTasks.remove(job.id);
          _downloadProjects.remove(job.id);
          outputBytes.remove(job.id);
          _notify();
        }
      }
    }();
  }

  void cancelDownload(String id) => _downloads[id]?.cancel();
  Future<Result<void>> stopProjectTransfers(String project) async {
    final g = userGeneration;
    await _restoreTask;
    if (!_current(g)) return const Failure(DomainError('cancelled'));
    if (targetProjectId == project) {
      _cancellation?.cancel();
      await _operation;
      if (!_current(g)) return const Failure(DomainError('cancelled'));
      if (!await discard()) {
        return Failure(error ?? const DomainError('request'));
      }
    }
    final ids = _downloadProjects.entries
        .where((e) => e.value == project)
        .map((e) => e.key)
        .toList();
    for (final id in ids) {
      _downloads[id]?.cancel();
    }
    for (final id in ids) {
      await _downloadTasks[id];
    }
    return _current(g)
        ? const Success(null)
        : const Failure(DomainError('cancelled'));
  }

  @override
  void dispose() {
    _disposed = true;
    if (checkpoint == null && draft != null) {
      for (final image in draft!.files) {
        unawaited(sources.release(image.source));
      }
    }
    _cancellation?.cancel();
    for (final c in _downloads.values) {
      c.cancel();
    }
    watchers.dispose();
    super.dispose();
  }
}
