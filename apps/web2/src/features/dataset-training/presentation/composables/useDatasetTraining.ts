import { inject } from 'vue'
import { CONTAINER_KEY } from '@/shared/di'
import type { TrainingProvider } from '../../domain/entities/training-job.entity'
import { buildDatasetArchive, buildPreparedDatasetArchive, projectPreparedDataset } from '../../domain/services/dataset-archive.service'
import { inspectDatasetFolderUseCase, prepareDatasetUseCase } from '../../application/use-cases/prepare-dataset.usecase'
import { applyFolderRules } from '../../domain/services/dataset-preprocessing.service'
import { submitDatasetUseCase } from '../../application/use-cases/submit-dataset.usecase'
import { startTrainingUseCase } from '../../application/use-cases/start-training.usecase'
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
    archivePrepared: buildPreparedDatasetArchive,
    inspectFolder: inspectDatasetFolderUseCase,
    resolveFolderRules: applyFolderRules,
    projectPrepared: projectPreparedDataset,
    prepare: (input: Parameters<typeof prepareDatasetUseCase>[1]) =>
      prepareDatasetUseCase({ conversion: container.imageConversion }, input),
    submit: (input: Parameters<typeof submitDatasetUseCase>[1]) =>
      submitDatasetUseCase({ jobs: container.jobs, objectStorage: container.objectStorage }, input),
    list: (projectId: string) => container.jobs.listDatasets!(projectId),
    startTraining: (datasetId: string, provider?: TrainingProvider) =>
      startTrainingUseCase({ jobs: container.jobs }, { datasetId, provider }),
    deleteDataset: (datasetId: string) => container.jobs.deleteDataset!(datasetId),
    cancelJob: (jobId: string) => container.jobs.cancel(jobId),
    watchHub: container.jobWatch,
    isActiveJob,
    computeStatusCategory,
    isCleanupPending,
    jobMutation,
    shouldWatchJob,
  }
}
