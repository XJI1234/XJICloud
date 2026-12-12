import type { TrainingJobRepository } from '../../domain/repositories/training-job.repository'

/** Start or retry training with the provider selected for this dataset. */
export function startTrainingUseCase(jobs: TrainingJobRepository, datasetId: string) {
  return jobs.startTraining!(datasetId)
}
