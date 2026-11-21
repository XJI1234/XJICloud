import type { DatasetRow, DatasetUploadTicket, JobProgressEvent, JobStatus, TrainingJob } from '../../domain/entities/training-job.entity'

export type JobResponseDto = {
  id?: string
  projectId?: string
  datasetId?: string
  datasetName?: string
  name?: string
  status?: JobStatus
  progress?: number
  stage?: string | null
  message?: string | null
  downloadUrl?: string | null
  errorMessage?: string | null
  createdAt?: string
  updatedAt?: string
  computeStatus?: string | null
  cloudStatus?: string | null
  computeStatusReason?: string | null
  cancellationPending?: boolean
  cleanupPending?: boolean
}

export type CreateDatasetResponseDto = {
  jobId?: string
  datasetId?: string
  manifestUploadUrl?: string
  uploads?: Array<{
    archivedName?: string
    ossKey?: string
    uploadUrl?: string
    contentType?: string
  }>
}

export type JobProgressEventDto = {
  jobId?: string
  status?: JobStatus
  progress?: number
  stage?: string
  message?: string
  computeStatus?: string | null
  cloudStatus?: string | null
  computeStatusReason?: string | null
  cancellationPending?: boolean
  cleanupPending?: boolean
  updatedAt?: string
}

export function mapJobFromDto(dto: JobResponseDto): TrainingJob {
  return {
    id: dto.id ?? '',
    projectId: dto.projectId ?? '',
    datasetId: dto.datasetId,
    name: dto.name ?? '',
    status: dto.status ?? 'PENDING',
    progress: dto.progress ?? 0,
    stage: dto.stage ?? null,
    message: dto.message ?? null,
    downloadUrl: dto.downloadUrl ?? null,
    errorMessage: dto.errorMessage ?? null,
    createdAt: dto.createdAt ?? '',
    updatedAt: dto.updatedAt ?? '',
    computeStatus: dto.computeStatus ?? null,
    cloudStatus: dto.cloudStatus ?? null,
    computeStatusReason: dto.computeStatusReason ?? null,
    cancellationPending: dto.cancellationPending ?? false,
    cleanupPending: dto.cleanupPending ?? false,
  }
}

export type DatasetRowDto = {
  id: string; projectId: string; name: string; status: 'UPLOADING' | 'READY'
  imageCount: number; sizeBytes: number; createdAt: string; updatedAt?: string; job: JobResponseDto | null
}

/** Maps the API dataset row into the domain model. */
export function mapDatasetRow(dto: DatasetRowDto): DatasetRow {
  return { ...dto, updatedAt: dto.updatedAt ?? dto.createdAt, job: dto.job ? mapJobFromDto(dto.job) : null }
}

export function mapTicketFromDto(dto: CreateDatasetResponseDto): DatasetUploadTicket {
  return {
    datasetId: dto.datasetId ?? '',
    jobId: dto.jobId,
    manifestUploadUrl: dto.manifestUploadUrl ?? '',
    uploads: (dto.uploads ?? []).map((item) => ({
      archivedName: item.archivedName ?? '',
      ossKey: item.ossKey ?? '',
      uploadUrl: item.uploadUrl ?? '',
      contentType: item.contentType ?? 'application/octet-stream',
    })),
  }
}

export function mapProgressEventFromDto(dto: JobProgressEventDto): JobProgressEvent {
  return {
    jobId: dto.jobId ?? '',
    status: dto.status ?? 'PENDING',
    progress: dto.progress ?? 0,
    stage: dto.stage ?? '',
    message: dto.message ?? '',
    computeStatus: dto.computeStatus ?? null,
    cloudStatus: dto.cloudStatus ?? null,
    computeStatusReason: dto.computeStatusReason ?? null,
    cancellationPending: dto.cancellationPending ?? false,
    cleanupPending: dto.cleanupPending ?? false,
    updatedAt: dto.updatedAt ?? '',
  }
}
