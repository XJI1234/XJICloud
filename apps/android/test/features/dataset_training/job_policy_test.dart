import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/job_policy.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/job_event_port.dart';
import 'package:xjicloud_mobile/features/dataset_training/application/watch_job.dart';
import 'package:xjicloud_mobile/shared/domain/result.dart';
import 'package:xjicloud_mobile/shared/domain/cancellation.dart';

import 'submit_dataset_test.dart' show Jobs, job;

class Events implements JobEventPort {
  final streams = <StreamController<JobProgress>>[];
  @override
  Stream<JobProgress> subscribe(String id, int g, Cancellation c) {
    final stream = StreamController<JobProgress>();
    streams.add(stream);
    c.listen(() => stream.close());
    return stream.stream;
  }

  void emit(JobStatus s) => streams.last.add(
    JobProgress(jobId: 'j', status: s, progress: 75, message: '状态'),
  );
}

class DelayedJobs extends Jobs {
  final pending = <Completer<Result<TrainingJob>>>[];
  @override
  Future<Result<TrainingJob>> get(String id, int g) {
    gets++;
    final c = Completer<Result<TrainingJob>>();
    pending.add(c);
    return c.future;
  }
}

/// GET 返回可推进的 updatedAt，用于验证只有更晚的服务端状态才能校正。
class TimedJobs extends Jobs {
  DateTime updated = DateTime.utc(2026);
  @override
  Future<Result<TrainingJob>> get(String id, int g) async {
    gets++;
    final base = job(status);
    return Success(
      TrainingJob(
        id: base.id,
        projectId: base.projectId,
        name: base.name,
        status: status,
        progress: base.progress,
        createdAt: base.createdAt,
        updatedAt: updated,
      ),
    );
  }
}

TrainingJob policyJob(
  JobStatus status, {
  bool cancellationPending = false,
  bool cleanupPending = false,
}) => TrainingJob(
  id: 'j',
  projectId: 'p',
  name: 'scan',
  status: status,
  progress: 50,
  cancellationPending: cancellationPending,
  cleanupPending: cleanupPending,
  createdAt: DateTime.utc(2026),
  updatedAt: DateTime.utc(2026),
);

void main() {
  testWidgets('continuous healthy events cannot postpone the 15 second GET', (
    tester,
  ) async {
    final repo = Jobs(),
        events = Events(),
        registry = JobWatchers(repo, events);
    final lease = registry.retain('j', 1, () => true, (_) {});
    await tester.pump();
    for (var i = 0; i < 3; i++) {
      await tester.pump(const Duration(seconds: 5));
      events.emit(JobStatus.running);
      await tester.pump();
    }
    expect(repo.gets, 2);
    lease.release();
    registry.dispose();
  });
  test('cancel, delete, watch and cleanup hints follow the web2 matrix', () {
    for (final status in JobStatus.values) {
      for (final cancellationPending in [false, true]) {
        for (final cleanupPending in [false, true]) {
          final job = policyJob(
            status,
            cancellationPending: cancellationPending,
            cleanupPending: cleanupPending,
          );
          final active = isActiveJob(status);
          final reason = '$status C=$cancellationPending L=$cleanupPending';
          expect(
            canCancelJob(job),
            active && !cancellationPending,
            reason: reason,
          );
          expect(
            canDeleteJob(job),
            !active && !cancellationPending && !cleanupPending,
            reason: reason,
          );
          expect(
            shouldWatchJob(job),
            active || cancellationPending || cleanupPending,
            reason: reason,
          );
          expect(
            isCleanupPending(job),
            cleanupPending && (cancellationPending || !active),
            reason: reason,
          );
        }
      }
    }
  });
  test('FAILED is never cancellable and active cleanup still is', () {
    expect(canCancelJob(policyJob(JobStatus.failed)), isFalse);
    expect(canCancelJob(policyJob(JobStatus.cancelled)), isFalse);
    expect(canCancelJob(policyJob(JobStatus.completed)), isFalse);
    for (final status in [
      JobStatus.pending,
      JobStatus.uploading,
      JobStatus.queued,
      JobStatus.running,
    ]) {
      expect(canCancelJob(policyJob(status)), isTrue, reason: '$status');
      expect(
        canCancelJob(policyJob(status, cleanupPending: true)),
        isTrue,
        reason: '$status cleanup',
      );
      expect(
        canCancelJob(policyJob(status, cancellationPending: true)),
        isFalse,
        reason: '$status pending',
      );
    }
    expect(canDeleteJob(policyJob(JobStatus.completed)), isTrue);
    expect(
      canDeleteJob(policyJob(JobStatus.failed, cleanupPending: true)),
      isFalse,
    );
    expect(
      canDeleteJob(policyJob(JobStatus.cancelled, cancellationPending: true)),
      isFalse,
    );
  });
  test('terminal snapshots include CANCELLED but not active states', () {
    for (final status in JobStatus.values) {
      expect(
        needsTerminalSnapshot(status),
        isTerminalJob(status),
        reason: '$status',
      );
    }
    expect(needsTerminalSnapshot(JobStatus.cancelled), isTrue);
    expect(needsTerminalSnapshot(JobStatus.running), isFalse);
  });
  test('compute status aliases and fallbacks match web2', () {
    const waiting = [
      'PENDING',
      'QUEUED',
      'CREATE_PENDING',
      'WAITING',
      'WAITING_FOR_CREATE',
    ];
    for (final value in [...waiting, ...waiting.map((v) => v.toLowerCase())]) {
      expect(
        computeStatusCategory(value, null),
        ComputeStatusCategory.waiting,
        reason: value,
      );
    }
    for (final value in ['STARTING', 'CREATING', 'PROVISIONING']) {
      expect(
        computeStatusCategory(value, null),
        ComputeStatusCategory.starting,
      );
    }
    for (final value in ['RUNNING', 'ACTIVE']) {
      expect(computeStatusCategory(null, value), ComputeStatusCategory.running);
    }
    expect(
      computeStatusCategory('SUCCEEDED', null),
      ComputeStatusCategory.succeeded,
    );
    expect(computeStatusCategory('FAILED', null), ComputeStatusCategory.failed);
    expect(
      computeStatusCategory('CANCELLED', null),
      ComputeStatusCategory.cancelled,
    );
    expect(
      computeStatusCategory('UNKNOWN_CLOUD_STATE', 'running'),
      ComputeStatusCategory.running,
    );
    expect(computeStatusCategory('UNKNOWN', 'ALSO_UNKNOWN'), isNull);
    expect(computeStatusCategory(null, null), isNull);
    expect(computeStatusCategory('', ''), isNull);
    // COMPLETED 不是 web2 的云状态别名。
    expect(computeStatusCategory('COMPLETED', null), isNull);
  });
  test('stale snapshot comparison needs both server times', () {
    final now = DateTime.utc(2026, 11, 11, 0, 10);
    expect(
      isOlderSnapshot(now.subtract(const Duration(seconds: 1)), now),
      isTrue,
    );
    expect(isOlderSnapshot(now, now), isFalse);
    expect(isOlderSnapshot(now.add(const Duration(seconds: 1)), now), isFalse);
    expect(isOlderSnapshot(null, now), isFalse);
    expect(isOlderSnapshot(now, null), isFalse);
    expect(isNewerSnapshot(now.add(const Duration(seconds: 1)), now), isTrue);
    expect(isNewerSnapshot(now, now), isFalse);
    expect(isNewerSnapshot(now, null), isFalse);
    expect(isNewerSnapshot(null, now), isFalse);
  });
  testWidgets(
    'shared watcher GETs immediately and every 15 seconds on healthy SSE',
    (tester) async {
      final repo = Jobs(),
          events = Events(),
          registry = JobWatchers(repo, events);
      final values = <TrainingJob>[];
      final first = registry.retain('j', 1, () => true, (j) => values.add(j));
      final second = registry.retain('j', 1, () => true, (_) {});
      await tester.pump();
      expect(repo.gets, 1);
      expect(events.streams.length, 1);
      repo.status = JobStatus.completed;
      await tester.pump(const Duration(seconds: 15));
      await tester.pump();
      expect(repo.gets, 2);
      expect(values.last.status, JobStatus.completed);
      first.release();
      second.release();
      registry.dispose();
    },
  );
  testWidgets(
    'late GET cannot overwrite new SSE; terminal event fetches full output',
    (tester) async {
      final repo = DelayedJobs(),
          events = Events(),
          registry = JobWatchers(repo, events);
      final values = <TrainingJob>[];
      final lease = registry.retain('j', 1, () => true, values.add);
      await tester.pump();
      events.emit(JobStatus.running);
      await tester.pump();
      repo.pending.first.complete(Success(job()));
      await tester.pump();
      expect(values.where((j) => j.status == JobStatus.uploading), isEmpty);
      events.emit(JobStatus.completed);
      await tester.pump();
      expect(repo.gets, 2);
      final full = TrainingJob(
        id: 'j',
        projectId: 'p',
        name: 'scan',
        status: JobStatus.completed,
        progress: 100,
        downloadUrl: 'https://oss.test/output',
        createdAt: DateTime.utc(2026),
        updatedAt: DateTime.utc(2026),
      );
      repo.pending.last.complete(Success(full));
      await tester.pump();
      expect(values.last.downloadUrl, full.downloadUrl);
      await tester.pump(const Duration(seconds: 30));
      expect(repo.gets, 2);
      lease.release();
      registry.dispose();
    },
  );
  testWidgets(
    'CANCELLED closes SSE but reconciles a newer worker RUNNING and COMPLETED',
    (tester) async {
      final repo = TimedJobs(),
          events = Events(),
          registry = JobWatchers(repo, events);
      final values = <TrainingJob>[];
      final lease = registry.retain('j', 1, () => true, values.add);
      await tester.pump();
      events.emit(JobStatus.cancelled);
      await tester.pump();
      expect(events.streams.length, 1);
      repo
        ..status = JobStatus.running
        ..updated = DateTime.utc(2026, 1, 1, 0, 1);
      await tester.pump(const Duration(seconds: 15));
      await tester.pump();
      expect(values.last.status, JobStatus.running);
      expect(events.streams.length, 2);
      repo
        ..status = JobStatus.completed
        ..updated = DateTime.utc(2026, 1, 1, 0, 2);
      await tester.pump(const Duration(seconds: 15));
      await tester.pump();
      expect(values.last.status, JobStatus.completed);
      lease.release();
      registry.dispose();
    },
  );
  testWidgets(
    'failed SSE polls in five seconds; background and last release stop work',
    (tester) async {
      final repo = Jobs(),
          events = Events(),
          registry = JobWatchers(repo, events);
      final lease = registry.retain('j', 1, () => true, (_) {});
      await tester.pump();
      events.streams.last.addError(StateError('disconnect'));
      await tester.pump();
      await tester.pump(const Duration(seconds: 5));
      await tester.pump();
      expect(repo.gets, 2);
      registry.foreground(false);
      await tester.pump(const Duration(seconds: 30));
      expect(repo.gets, 2);
      registry.foreground(true);
      await tester.pump();
      expect(repo.gets, 3);
      lease.release();
      await tester.pump(const Duration(seconds: 30));
      expect(repo.gets, 3);
      registry.dispose();
    },
  );
}
