import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/features/dataset_training/application/mutate_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/dataset_manifest.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job_repository.dart';
import 'package:xjicloud_mobile/shared/domain/domain_error.dart';
import 'package:xjicloud_mobile/shared/domain/result.dart';

TrainingJob job(
  JobStatus status, {
  bool cancellationPending = false,
  bool cleanupPending = false,
}) => TrainingJob(
  id: 'j',
  projectId: 'p',
  name: 'scan',
  status: status,
  progress: 100,
  cancellationPending: cancellationPending,
  cleanupPending: cleanupPending,
  createdAt: DateTime.utc(2026),
  updatedAt: DateTime.utc(2026),
);

class MutateJobs implements TrainingJobRepository {
  int cancels = 0, deletes = 0;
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
  Future<Result<TrainingJob>> cancel(String id, int generation) async {
    cancels++;
    return Success(job(JobStatus.cancelled, cancellationPending: true));
  }

  @override
  Future<Result<void>> delete(String id, int generation) async {
    deletes++;
    return const Success(null);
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
      const Failure(DomainError('unsupported'));
  @override
  Future<Result<TrainingJob>> get(String id, int generation) async =>
      const Failure(DomainError('unsupported'));
}

void main() {
  test(
    'cancellation pending blocks cancel and delete without a request',
    () async {
      final repo = MutateJobs(), mutate = MutateJob(repo);
      for (final status in JobStatus.values) {
        final cancelled = await mutate.cancel(
          job(status, cancellationPending: true),
          1,
        );
        expect(
          (cancelled as Failure<TrainingJob>).error.code,
          'job_state',
          reason: '$status',
        );
        final removed = await mutate.delete(
          job(status, cancellationPending: true),
          1,
        );
        expect(
          (removed as Failure<void>).error.code,
          'job_state',
          reason: '$status',
        );
      }
      expect(repo.cancels, 0);
      expect(repo.deletes, 0);
    },
  );
  test('cleanup pending blocks delete but not an active cancel', () async {
    final repo = MutateJobs(), mutate = MutateJob(repo);
    for (final status in [
      JobStatus.completed,
      JobStatus.failed,
      JobStatus.cancelled,
    ]) {
      final removed = await mutate.delete(job(status, cleanupPending: true), 1);
      expect(
        (removed as Failure<void>).error.code,
        'job_state',
        reason: '$status',
      );
    }
    expect(repo.deletes, 0);
    for (final status in [JobStatus.queued, JobStatus.running]) {
      final cancelled = await mutate.cancel(
        job(status, cleanupPending: true),
        1,
      );
      expect(cancelled, isA<Success<TrainingJob>>(), reason: '$status');
    }
    expect(repo.cancels, 2);
  });
  test(
    'failed and terminal jobs cannot be cancelled; clean terminal deletes',
    () async {
      final repo = MutateJobs(), mutate = MutateJob(repo);
      for (final status in [
        JobStatus.completed,
        JobStatus.failed,
        JobStatus.cancelled,
      ]) {
        final cancelled = await mutate.cancel(job(status), 1);
        expect(
          (cancelled as Failure<TrainingJob>).error.code,
          'job_state',
          reason: '$status',
        );
      }
      expect(repo.cancels, 0);
      expect(
        await mutate.delete(job(JobStatus.completed), 1),
        isA<Success<void>>(),
      );
      expect(repo.deletes, 1);
      expect(
        await mutate.cancel(job(JobStatus.running), 1),
        isA<Success<TrainingJob>>(),
      );
      expect(repo.cancels, 1);
    },
  );
}
