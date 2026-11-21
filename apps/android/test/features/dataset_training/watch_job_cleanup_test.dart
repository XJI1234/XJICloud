import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/features/dataset_training/application/watch_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/dataset_manifest.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/job_event_port.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job_repository.dart';
import 'package:xjicloud_mobile/shared/domain/cancellation.dart';
import 'package:xjicloud_mobile/shared/domain/domain_error.dart';
import 'package:xjicloud_mobile/shared/domain/result.dart';

TrainingJob full({
  JobStatus status = JobStatus.completed,
  bool cancellationPending = false,
  bool cleanupPending = false,
  DateTime? updatedAt,
  int progress = 100,
  String? downloadUrl = 'https://oss.test/output',
  String? errorMessage = 'worker failed',
}) => TrainingJob(
  id: 'j',
  projectId: 'p',
  name: 'scan',
  status: status,
  progress: progress,
  downloadUrl: downloadUrl,
  errorMessage: errorMessage,
  cancellationPending: cancellationPending,
  cleanupPending: cleanupPending,
  createdAt: DateTime.utc(2026),
  updatedAt: updatedAt ?? DateTime.utc(2026),
);

/// 将训练任务放入对应的数据集列表行。
Dataset datasetForJob(TrainingJob job) => Dataset(
  id: job.id,
  projectId: job.projectId,
  name: job.name,
  status: DatasetStatus.ready,
  imageCount: 2,
  sizeBytes: 2,
  createdAt: job.createdAt,
  updatedAt: job.updatedAt,
  job: job,
);

class CleanupJobs implements TrainingJobRepository {
  CleanupJobs(this.job);
  TrainingJob job;
  int gets = 0;
  bool delayed = false;
  Result<TrainingJob>? failure;
  final pending = <Completer<Result<TrainingJob>>>[];
  @override
  Future<Result<TrainingJob>> get(String id, int g) {
    gets++;
    if (delayed) {
      final completer = Completer<Result<TrainingJob>>();
      pending.add(completer);
      return completer.future;
    }
    return Future.value(failure ?? Success(job));
  }

  @override
  Future<Result<DatasetTicket>> create(
    String projectId,
    String name,
    DatasetManifest manifest,
    int generation,
  ) async => const Failure(DomainError('unsupported'));
  @override
  Future<Result<Dataset>> complete(
    String projectId,
    String jobId,
    int generation,
  ) async => const Failure(DomainError('unsupported'));
  @override
  Future<Result<List<Dataset>>> list(String projectId, int generation) async =>
      Success([datasetForJob(job)]);
  @override
  Future<Result<Dataset>> getDataset(
    String projectId,
    String datasetId,
    int generation,
  ) async => const Failure(DomainError('unsupported'));
  @override
  Future<Result<TrainingJob>> startTraining(
    String datasetId,
    int generation,
  ) async => const Failure(DomainError('unsupported'));
  @override
  Future<Result<TrainingJob>> cancel(String jobId, int generation) async =>
      const Failure(DomainError('unsupported'));
  @override
  Future<Result<void>> delete(String jobId, int generation) async =>
      const Failure(DomainError('unsupported'));
}

class CleanupEvents implements JobEventPort {
  final streams = <StreamController<JobProgress>>[];
  @override
  Stream<JobProgress> subscribe(String id, int g, Cancellation c) {
    final stream = StreamController<JobProgress>();
    streams.add(stream);
    c.listen(() => stream.close());
    return stream.stream;
  }

  void emit(JobProgress event) => streams.last.add(event);
}

void main() {
  testWidgets(
    'terminal event GETs the full snapshot and polls a completed job until cleanup clears',
    (tester) async {
      final repo = CleanupJobs(
            full(status: JobStatus.running, progress: 40, downloadUrl: null),
          ),
          events = CleanupEvents(),
          registry = JobWatchers(repo, events);
      final values = <TrainingJob>[];
      final lease = registry.retain('j', 1, () => true, values.add);
      await tester.pump();
      expect(repo.gets, 1);
      expect(values.single.status, JobStatus.running);
      repo.job = full(
        cleanupPending: true,
        updatedAt: DateTime.utc(2026, 1, 1, 0, 1),
      );
      events.emit(
        JobProgress(
          jobId: 'j',
          status: JobStatus.completed,
          progress: 100,
          cleanupPending: true,
          updatedAt: DateTime.utc(2026, 1, 1, 0, 1),
        ),
      );
      await tester.pump();
      expect(repo.gets, 2);
      expect(values.last.status, JobStatus.completed);
      expect(values.last.cleanupPending, isTrue);
      expect(values.last.downloadUrl, 'https://oss.test/output');
      await tester.pump(const Duration(seconds: 15));
      await tester.pump();
      expect(repo.gets, 3);
      expect(values.last.cleanupPending, isTrue);
      repo.job = full(updatedAt: DateTime.utc(2026, 1, 1, 0, 2));
      await tester.pump(const Duration(seconds: 15));
      await tester.pump();
      expect(repo.gets, 4);
      expect(values.last.cleanupPending, isFalse);
      await tester.pump(const Duration(seconds: 30));
      expect(repo.gets, 4);
      expect(events.streams.length, 1);
      lease.release();
      registry.dispose();
    },
  );
  testWidgets(
    'cancelled job closes SSE but keeps polling while cancellation is pending',
    (tester) async {
      final repo = CleanupJobs(
            full(status: JobStatus.running, progress: 40, downloadUrl: null),
          ),
          events = CleanupEvents(),
          registry = JobWatchers(repo, events);
      final values = <TrainingJob>[];
      final lease = registry.retain('j', 1, () => true, values.add);
      await tester.pump();
      expect(repo.gets, 1);
      repo.job = full(
        status: JobStatus.cancelled,
        cancellationPending: true,
        updatedAt: DateTime.utc(2026, 1, 1, 0, 1),
      );
      events.emit(
        JobProgress(
          jobId: 'j',
          status: JobStatus.cancelled,
          progress: 40,
          cancellationPending: true,
          updatedAt: DateTime.utc(2026, 1, 1, 0, 1),
        ),
      );
      await tester.pump();
      expect(repo.gets, 2);
      expect(events.streams.length, 1);
      expect(values.last.status, JobStatus.cancelled);
      expect(values.last.cancellationPending, isTrue);
      await tester.pump(const Duration(seconds: 15));
      await tester.pump();
      expect(repo.gets, 3);
      expect(events.streams.length, 1);
      expect(values.last.cancellationPending, isTrue);
      repo.job = full(
        status: JobStatus.cancelled,
        updatedAt: DateTime.utc(2026, 1, 1, 0, 2),
      );
      await tester.pump(const Duration(seconds: 15));
      await tester.pump();
      expect(values.last.cancellationPending, isFalse);
      await tester.pump(const Duration(seconds: 30));
      expect(repo.gets, 4);
      expect(events.streams.length, 1);
      lease.release();
      registry.dispose();
    },
  );
  testWidgets('a terminal event alone cannot finish before the full snapshot', (
    tester,
  ) async {
    final repo = CleanupJobs(
          full(status: JobStatus.running, progress: 20, downloadUrl: null),
        )..delayed = true,
        events = CleanupEvents(),
        registry = JobWatchers(repo, events);
    final values = <TrainingJob>[];
    final lease = registry.retain('j', 1, () => true, values.add);
    await tester.pump();
    repo.pending.single.complete(
      Success(full(status: JobStatus.running, progress: 20, downloadUrl: null)),
    );
    await tester.pump();
    events.emit(
      JobProgress(
        jobId: 'j',
        status: JobStatus.completed,
        progress: 100,
        updatedAt: DateTime.utc(2026, 1, 1, 0, 1),
      ),
    );
    await tester.pump();
    expect(repo.gets, 2);
    expect(values.last.status, JobStatus.completed);
    expect(values.last.downloadUrl, isNull);
    repo.pending.last.complete(
      Success(full(updatedAt: DateTime.utc(2026, 1, 1, 0, 1))),
    );
    await tester.pump();
    expect(values.last.downloadUrl, 'https://oss.test/output');
    await tester.pump(const Duration(seconds: 30));
    expect(repo.gets, 2);
    lease.release();
    registry.dispose();
  });
  testWidgets('a failed terminal GET keeps the snapshot and retries in 5s', (
    tester,
  ) async {
    final repo = CleanupJobs(
          full(status: JobStatus.running, progress: 30, downloadUrl: null),
        ),
        events = CleanupEvents(),
        registry = JobWatchers(repo, events);
    final values = <TrainingJob>[], errors = <DomainError>[];
    final lease = registry.retain(
      'j',
      1,
      () => true,
      values.add,
      onError: errors.add,
    );
    await tester.pump();
    repo.failure = const Failure(DomainError('network'));
    events.emit(
      JobProgress(
        jobId: 'j',
        status: JobStatus.failed,
        progress: 30,
        cancellationPending: true,
        updatedAt: DateTime.utc(2026, 1, 1, 0, 1),
      ),
    );
    await tester.pump();
    expect(repo.gets, 2);
    expect(errors.single.code, 'network');
    expect(values.last.status, JobStatus.failed);
    await tester.pump(const Duration(seconds: 5));
    await tester.pump();
    expect(repo.gets, 3);
    repo
      ..failure = null
      ..job = full(
        status: JobStatus.failed,
        updatedAt: DateTime.utc(2026, 1, 1, 0, 3),
      );
    await tester.pump(const Duration(seconds: 5));
    await tester.pump();
    expect(repo.gets, 4);
    expect(values.last.cancellationPending, isFalse);
    expect(values.last.errorMessage, 'worker failed');
    await tester.pump(const Duration(seconds: 30));
    expect(repo.gets, 4);
    lease.release();
    registry.dispose();
  });
  testWidgets(
    'an explicit refresh restarts a finished watch when pending returns',
    (tester) async {
      final repo = CleanupJobs(full()), events = CleanupEvents();
      final registry = JobWatchers(repo, events);
      final values = <TrainingJob>[];
      final lease = registry.retain('j', 1, () => true, values.add);
      await tester.pump();
      expect(repo.gets, 1);
      await tester.pump(const Duration(seconds: 30));
      expect(repo.gets, 1);
      repo.job = full(
        cancellationPending: true,
        updatedAt: DateTime.utc(2026, 1, 1, 0, 2),
      );
      registry.refresh('j', 1);
      await tester.pump();
      expect(repo.gets, 2);
      expect(values.last.cancellationPending, isTrue);
      repo.job = full(updatedAt: DateTime.utc(2026, 1, 1, 0, 3));
      await tester.pump(const Duration(seconds: 15));
      await tester.pump();
      expect(repo.gets, 3);
      expect(values.last.cancellationPending, isFalse);
      await tester.pump(const Duration(seconds: 30));
      expect(repo.gets, 3);
      lease.release();
      registry.dispose();
    },
  );
  testWidgets('older events and snapshots cannot confirm cleanup', (
    tester,
  ) async {
    final repo = CleanupJobs(
          full(
            status: JobStatus.running,
            updatedAt: DateTime.utc(2026, 1, 1, 0, 10),
          ),
        ),
        events = CleanupEvents(),
        registry = JobWatchers(repo, events);
    final values = <TrainingJob>[];
    final lease = registry.retain('j', 1, () => true, values.add);
    await tester.pump();
    expect(values.length, 1);
    events.emit(
      JobProgress(
        jobId: 'j',
        status: JobStatus.running,
        progress: 3,
        updatedAt: DateTime.utc(2026, 1, 1, 0, 5),
      ),
    );
    await tester.pump();
    expect(values.length, 1);
    repo.job = full(
      cleanupPending: true,
      updatedAt: DateTime.utc(2026, 1, 1, 0, 11),
    );
    await tester.pump(const Duration(seconds: 15));
    await tester.pump();
    expect(repo.gets, 2);
    expect(values.last.cleanupPending, isTrue);
    repo.job = full(updatedAt: DateTime.utc(2026, 1, 1, 0, 9));
    await tester.pump(const Duration(seconds: 15));
    await tester.pump();
    expect(repo.gets, 3);
    expect(values.last.cleanupPending, isTrue);
    repo.job = full(updatedAt: DateTime.utc(2026, 1, 1, 0, 20));
    await tester.pump(const Duration(seconds: 5));
    await tester.pump();
    expect(repo.gets, 4);
    expect(values.last.cleanupPending, isFalse);
    await tester.pump(const Duration(seconds: 30));
    expect(repo.gets, 4);
    lease.release();
    registry.dispose();
  });
}
