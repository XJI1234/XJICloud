import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/features/dataset_training/application/watch_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/shared/domain/domain_error.dart';
import 'package:xjicloud_mobile/shared/domain/result.dart';

import 'job_policy_test.dart' show Events;
import 'submit_dataset_test.dart' show Jobs;

final serverTime = DateTime.utc(2026);
const outputUrl = 'https://oss.test/output';

/// Builds a REST snapshot with optional cloud work and full-only details.
TrainingJob snapshot(
  JobStatus status, {
  DateTime? updatedAt,
  bool cancellationPending = false,
  bool cleanupPending = false,
  String? downloadUrl,
  String? errorMessage,
}) => TrainingJob(
  id: 'j',
  projectId: 'p',
  name: 'scan',
  status: status,
  progress: 40,
  cancellationPending: cancellationPending,
  cleanupPending: cleanupPending,
  createdAt: serverTime,
  updatedAt: updatedAt ?? serverTime,
  downloadUrl: downloadUrl,
  errorMessage: errorMessage,
);

class CleanupJobs extends Jobs {
  Result<TrainingJob> response = Success(snapshot(JobStatus.running));
  Completer<Result<TrainingJob>>? pending;

  /// Returns the current REST result or waits for a test-controlled response.
  @override
  Future<Result<TrainingJob>> get(String id, int generation) async {
    gets++;
    return pending?.future ?? Future.value(response);
  }
}

void main() {
  for (final status in [
    JobStatus.completed,
    JobStatus.cancelled,
    JobStatus.failed,
  ]) {
    testWidgets('$status waits for REST and polls until cloud work clears', (
      tester,
    ) async {
      final repo = CleanupJobs(), events = Events();
      final registry = JobWatchers(repo, events);
      final values = <TrainingJob>[];
      final lease = registry.retain('j', 1, () => true, values.add);
      await tester.pump();
      expect(values.single.status, JobStatus.running);

      final rest = repo.pending = Completer<Result<TrainingJob>>();
      events.streams.single.add(
        JobProgress(
          jobId: 'j',
          status: status,
          progress: 100,
          updatedAt: serverTime,
        ),
      );
      await tester.pump();
      expect(repo.gets, 2);
      expect(values.last.status, status);
      expect(values.last.downloadUrl, isNull);
      if (status == JobStatus.cancelled) {
        expect(events.streams.single.isClosed, isTrue);
      }

      final pending = snapshot(
        status,
        cancellationPending: status != JobStatus.completed,
        cleanupPending: status != JobStatus.cancelled,
        downloadUrl: status == JobStatus.completed ? outputUrl : null,
      );
      repo
        ..pending = null
        ..response = Success(pending);
      rest.complete(repo.response);
      await tester.pump();
      expect(values.last, same(pending)); // Equal-time REST adds full details.
      expect(events.streams.single.isClosed, isTrue);
      await tester.pump(const Duration(seconds: 15));
      expect(repo.gets, 3);
      expect(values.last, same(pending));

      repo.response = Success(
        snapshot(status, downloadUrl: pending.downloadUrl),
      );
      await tester.pump(const Duration(seconds: 15));
      expect(repo.gets, 4);
      expect(values.last.cancellationPending, isFalse);
      expect(values.last.cleanupPending, isFalse);
      await tester.pump(const Duration(seconds: 30));
      expect(repo.gets, 4);
      expect(events.streams, hasLength(1));
      lease.release();
      registry.dispose();
    });
  }

  testWidgets(
    'terminal GET failure keeps SSE state and retries in five seconds',
    (tester) async {
      final repo = CleanupJobs(), events = Events();
      final registry = JobWatchers(repo, events);
      final values = <TrainingJob>[], errors = <DomainError>[];
      final lease = registry.retain(
        'j',
        1,
        () => true,
        values.add,
        onError: errors.add,
      );
      await tester.pump();
      repo.response = const Failure(DomainError('network'));
      events.emit(JobStatus.failed); // Legacy SSE has no server timestamp.
      await tester.pump();
      expect(repo.gets, 2);
      expect(errors.single.code, 'network');
      expect(values.last.status, JobStatus.failed);
      expect(values.last.updatedAt, serverTime);
      expect(values.last.errorMessage, isNull);

      final failedEvent = values.last;
      await tester.pump(const Duration(seconds: 5));
      expect(repo.gets, 3);
      expect(errors.map((error) => error.code), ['network', 'network']);
      expect(values.last, same(failedEvent));

      repo.response = Success(
        snapshot(JobStatus.failed, errorMessage: 'worker failed'),
      );
      await tester.pump(const Duration(seconds: 5));
      expect(repo.gets, 4);
      expect(values.last.errorMessage, 'worker failed');
      await tester.pump(const Duration(seconds: 30));
      expect(repo.gets, 4);
      lease.release();
      registry.dispose();
    },
  );

  for (final newerRunning in [false, true]) {
    testWidgets(
      'CANCELLED before initial GET ${newerRunning ? 'accepts newer RUNNING' : 'rejects older CANCELLED'}',
      (tester) async {
        final initial = Completer<Result<TrainingJob>>();
        final correction = Completer<Result<TrainingJob>>();
        final repo = CleanupJobs()..pending = initial;
        final events = Events(), values = <TrainingJob>[];
        final registry = JobWatchers(repo, events);
        final lease = registry.retain('j', 1, () => true, values.add);
        await tester.pump();
        expect(repo.gets, 1);

        repo.pending = correction;
        events.streams.single.add(
          JobProgress(
            jobId: 'j',
            status: JobStatus.cancelled,
            progress: 40,
            updatedAt: serverTime,
            cancellationPending: true,
          ),
        );
        await tester.pump();
        expect(repo.gets, 2);
        expect(events.streams.single.isClosed, isTrue);
        initial.complete(Success(snapshot(JobStatus.completed)));
        await tester.pump();
        expect(
          values.where((job) => job.status == JobStatus.completed),
          isEmpty,
        );

        repo.pending = null;
        final response = snapshot(
          newerRunning ? JobStatus.running : JobStatus.cancelled,
          updatedAt: serverTime.add(Duration(seconds: newerRunning ? 1 : -1)),
        );
        correction.complete(Success(response));
        await tester.pump();
        if (newerRunning) {
          expect(values.last, same(response));
          expect(events.streams, hasLength(2));
          expect(events.streams.last.isClosed, isFalse);
        } else {
          expect(values, isNot(contains(response)));
          expect(events.streams, hasLength(1));
          final pending = snapshot(
            JobStatus.cancelled,
            cancellationPending: true,
          );
          repo.response = Success(pending);
          await tester.pump(const Duration(seconds: 5));
          expect(repo.gets, 3);
          expect(values.last, same(pending));
        }
        lease.release();
        registry.dispose();
      },
    );
  }

  testWidgets('GET from before background cannot overwrite resumed state', (
    tester,
  ) async {
    final old = Completer<Result<TrainingJob>>();
    final repo = CleanupJobs()..pending = old;
    final registry = JobWatchers(repo, Events());
    final values = <TrainingJob>[];
    final lease = registry.retain('j', 1, () => true, values.add);
    await tester.pump();
    expect(repo.gets, 1);
    registry.foreground(false);
    final resumed = snapshot(JobStatus.running);
    repo
      ..pending = null
      ..response = Success(resumed);
    registry.foreground(true);
    await tester.pump();
    expect(repo.gets, 2);
    expect(values.single, same(resumed));
    old.complete(
      Success(
        snapshot(
          JobStatus.completed,
          updatedAt: serverTime.add(const Duration(seconds: 1)),
        ),
      ),
    );
    await tester.pump();
    expect(values.single, same(resumed));
    lease.release();
    registry.dispose();
  });

  testWidgets(
    'refresh restarts a finished watch when cancellation becomes pending',
    (tester) async {
      final repo = CleanupJobs()
        ..response = Success(snapshot(JobStatus.completed));
      final registry = JobWatchers(repo, Events());
      final values = <TrainingJob>[];
      final lease = registry.retain('j', 1, () => true, values.add);
      await tester.pump();
      await tester.pump(const Duration(seconds: 30));
      expect(repo.gets, 1);

      repo.response = Success(
        snapshot(JobStatus.completed, cancellationPending: true),
      );
      registry.refresh('j', 1);
      await tester.pump();
      expect(repo.gets, 2);
      expect(values.last.cancellationPending, isTrue);
      await tester.pump(const Duration(seconds: 15));
      expect(repo.gets, 3);
      lease.release();
      registry.dispose();
    },
  );

  testWidgets(
    'stale SSE and REST cannot replace newer state or confirm cleanup',
    (tester) async {
      final repo = CleanupJobs(), events = Events();
      final registry = JobWatchers(repo, events);
      final values = <TrainingJob>[];
      final lease = registry.retain('j', 1, () => true, values.add);
      await tester.pump();
      final older = serverTime.subtract(const Duration(seconds: 1));
      events.streams.single.add(
        JobProgress(
          jobId: 'j',
          status: JobStatus.completed,
          progress: 100,
          updatedAt: older,
        ),
      );
      await tester.pump();
      expect(values.single.status, JobStatus.running);
      expect(repo.gets, 1);

      final pending = snapshot(JobStatus.completed, cleanupPending: true);
      repo.response = Success(pending);
      await tester.pump(const Duration(seconds: 15));
      expect(repo.gets, 2);
      expect(values.last, same(pending));
      repo.response = Success(snapshot(JobStatus.completed, updatedAt: older));
      await tester.pump(const Duration(seconds: 15));
      expect(repo.gets, 3);
      expect(values.last, same(pending));

      repo.response = Success(
        snapshot(
          JobStatus.completed,
          updatedAt: serverTime.add(const Duration(seconds: 1)),
        ),
      );
      await tester.pump(const Duration(seconds: 5));
      expect(repo.gets, 4);
      expect(values.last.cleanupPending, isFalse);
      await tester.pump(const Duration(seconds: 30));
      expect(repo.gets, 4);
      lease.release();
      registry.dispose();
    },
  );
}
