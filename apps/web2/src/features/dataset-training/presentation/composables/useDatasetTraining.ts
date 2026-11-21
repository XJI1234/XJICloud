import { inject } from 'vue'
import { CONTAINER_KEY } from '@/shared/di'
import { buildDatasetArchive } from '../../domain/services/dataset-archive.service'
import { cancelOrDeleteJobUseCase, submitDatasetUseCase } from '../../application/use-cases/submit-dataset.usecase'
import {
  computeStatusCategory,
  isActiveJob,
  isCleanupPending,
  jobMutation,
  shouldWatchJob,
} from '../../domain/services/job-policy.service'

export function useDatasetTraining() {
  const container = inject(CONTAINER_KEY)!

  return {
    archiveFolder: buildDatasetArchive,
    submit: (input: Parameters<typeof submitDatasetUseCase>[1]) =>
      submitDatasetUseCase({ jobs: container.jobs, objectStorage: container.objectStorage }, input),
    list: (projectId: string) => container.jobs.listDatasets!(projectId),
    startTraining: (datasetId: string) => container.jobs.startTraining!(datasetId),
    deleteDataset: (datasetId: string) => container.jobs.deleteDataset!(datasetId),
    cancelJob: (jobId: string) => container.jobs.cancel(jobId),
    cancelOrDelete: (job: Parameters<typeof cancelOrDeleteJobUseCase>[1]) =>
      cancelOrDeleteJobUseCase({ jobs: container.jobs }, job),
    watchHub: container.jobWatch,
    isActiveJob,
    computeStatusCategory,
    isCleanupPending,
    jobMutation,
    shouldWatchJob,
  }
}
