import '../../../shared/domain/result.dart';
import '../../../shared/domain/domain_error.dart';
import '../domain/job_policy.dart';
import '../domain/training_job.dart';
import '../domain/training_job_repository.dart';

final class MutateJob {
  const MutateJob(this.repository);
  final TrainingJobRepository repository;
  Future<Result<TrainingJob>> cancel(TrainingJob job, int generation) =>
      canCancelJob(job)
      ? repository.cancel(job.id, generation)
      : Future.value(const Failure(DomainError('job_state')));

  /// Deletes the owning dataset once its current job is clear of cloud work.
  Future<Result<void>> delete(
    String datasetId,
    TrainingJob job,
    int generation,
  ) => canDeleteJob(job)
      ? repository.delete(datasetId, generation)
      : Future.value(const Failure(DomainError('job_state')));
}
