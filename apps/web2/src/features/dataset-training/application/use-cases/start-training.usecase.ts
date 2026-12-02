import type { Result } from '@/shared/result'
import type { TrainingJob, TrainingProvider } from '../../domain/entities/training-job.entity'
import type { TrainingJobRepository } from '../../domain/repositories/training-job.repository'
import { resolveTrainingProvider } from '../../domain/services/training-provider.service'

/** Starts or retries the dataset's current execution with the cloud provider selected for it. */
export async function startTrainingUseCase(
  deps: { jobs: TrainingJobRepository },
  input: { datasetId: string; provider?: TrainingProvider },
): Promise<Result<TrainingJob>> {
  return deps.jobs.startTraining!(input.datasetId, resolveTrainingProvider(input.provider))
}
