import type { Result } from '@/shared/result'
import type { DatasetArchive, DatasetUploadTicket, DatasetRow, TrainingJob } from '../entities/training-job.entity'

export interface TrainingJobRepository {
  listDatasets?(projectId: string): Promise<Result<DatasetRow[]>>
  completeUpload?(datasetId: string): Promise<Result<DatasetRow>>
  startTraining?(datasetId: string): Promise<Result<TrainingJob>>
  deleteDataset?(datasetId: string): Promise<Result<void>>
  createDataset(projectId: string, archive: DatasetArchive, name: string): Promise<Result<DatasetUploadTicket>>
  getById(jobId: string): Promise<Result<TrainingJob>>
  cancel(jobId: string): Promise<Result<TrainingJob>>
}
