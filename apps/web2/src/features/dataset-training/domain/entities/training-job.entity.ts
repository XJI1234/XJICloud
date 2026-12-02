export type TrainingProvider = 'ALIYUN' | 'AUTODL'

export type JobStatus =
  | 'PENDING'
  | 'UPLOADING'
  | 'QUEUED'
  | 'RUNNING'
  | 'COMPLETED'
  | 'FAILED'
  | 'CANCELLED'

export type TrainingJob = {
  id: string
  projectId: string
  datasetId?: string
  name: string
  status: JobStatus
  progress: number
  stage: string | null
  message: string | null
  downloadUrl: string | null
  errorMessage: string | null
  createdAt: string
  updatedAt: string
  computeStatus?: string | null
  cloudStatus?: string | null
  computeStatusReason?: string | null
  cancellationPending?: boolean
  cleanupPending?: boolean
}

export type DatasetRow = {
  id: string
  projectId: string
  name: string
  status: 'UPLOADING' | 'READY'
  imageCount: number
  sizeBytes: number
  createdAt: string
  updatedAt: string
  job: TrainingJob | null
}

export type JobProgressEvent = {
  jobId: string
  status: JobStatus
  progress: number
  stage: string
  message: string
  computeStatus?: string | null
  cloudStatus?: string | null
  computeStatusReason?: string | null
  cancellationPending?: boolean
  cleanupPending?: boolean
  updatedAt?: string
}

export type ArchivedImageFile = {
  archivedName: string
  originalName: string
  contentType: string
  sizeBytes: number
  file: File
}

export type DatasetManifest = {
  version: 1
  imageCount: number
  files: Array<{
    archivedName: string
    originalName: string
    sourceRelativePath?: string
    contentType: string
    sizeBytes: number
  }>
}

export type DatasetArchive = {
  manifest: DatasetManifest
  files: ArchivedImageFile[]
  manifestBlob: Blob
}

export type PresignedUpload = {
  archivedName: string
  ossKey: string
  uploadUrl: string
  contentType: string
}

export type DatasetUploadTicket = {
  datasetId: string
  manifestUploadUrl: string
  uploads: PresignedUpload[]
}
