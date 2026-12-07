import type { TrainingProvider } from '../../domain/entities/training-job.entity'
import type { TrainingJobRepository } from '../../domain/repositories/training-job.repository'

/** Start or retry training with the provider selected for this dataset. */
export function startTrainingUseCase(jobs: TrainingJobRepository, datasetId: string, provider: TrainingProvider) {
  return jobs.startTraining!(datasetId, provider)
}
