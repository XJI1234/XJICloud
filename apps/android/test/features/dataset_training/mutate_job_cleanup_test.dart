import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/features/dataset_training/application/mutate_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/shared/domain/result.dart';

import 'job_policy_test.dart' show policyJob;
import 'submit_dataset_test.dart' show Jobs;

class MutateJobs extends Jobs {
  final deletedIds = <String>[];

  /// Counts delete requests at the use-case boundary.
  @override
  Future<Result<void>> delete(String id, int generation) async {
    deletedIds.add(id);
    return const Success(null);
  }
}

void main() {
  const datasetId = 'dataset-1';
  const terminal = [JobStatus.completed, JobStatus.failed, JobStatus.cancelled];

  test(
    'blocked cancel and delete return job_state without a request',
    () async {
      final repo = MutateJobs(), mutate = MutateJob(repo);
      final blockedCancel = isA<Failure<TrainingJob>>().having(
        (result) => result.error.code,
        'code',
        'job_state',
      );
      final blockedDelete = isA<Failure<void>>().having(
        (result) => result.error.code,
        'code',
        'job_state',
      );
      for (final status in JobStatus.values) {
        final pending = policyJob(status, cancellationPending: true);
        expect(await mutate.cancel(pending, 1), blockedCancel);
        expect(await mutate.delete(datasetId, pending, 1), blockedDelete);
      }
      for (final status in terminal) {
        expect(await mutate.cancel(policyJob(status), 1), blockedCancel);
        expect(
          await mutate.delete(
            datasetId,
            policyJob(status, cleanupPending: true),
            1,
          ),
          blockedDelete,
        );
      }
      expect(repo.cancels, 0);
      expect(repo.deletedIds, isEmpty);
    },
  );

  test(
    'active cleanup allows cancel and a clean terminal job allows delete',
    () async {
      final repo = MutateJobs(), mutate = MutateJob(repo);
      for (final status in [JobStatus.queued, JobStatus.running]) {
        final before = repo.cancels;
        expect(
          await mutate.cancel(policyJob(status, cleanupPending: true), 1),
          isA<Success<TrainingJob>>(),
        );
        expect(repo.cancels, before + 1);
      }
      expect(
        await mutate.delete(datasetId, policyJob(JobStatus.completed), 1),
        isA<Success<void>>(),
      );
      expect(repo.deletedIds, [datasetId]);
    },
  );
}
