import { DomainError } from '@/shared/domain-error'
import { err, ok, type Result } from '@/shared/result'
import type { PreparedDataset, PreparedImage, SkippedFile } from '../entities/dataset-preprocessing.entity'
import type { ArchivedImageFile, DatasetArchive, DatasetManifest } from '../entities/training-job.entity'

const IMAGE_EXTENSIONS = new Set(['.jpg', '.jpeg', '.png', '.webp'])

const MIME_BY_EXT: Record<string, string> = {
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.png': 'image/png',
  '.webp': 'image/webp',
}

function getExtension(name: string) {
  const index = name.lastIndexOf('.')
  return index >= 0 ? name.slice(index).toLowerCase() : ''
}

function detectContentType(name: string) {
  return MIME_BY_EXT[getExtension(name)] ?? 'application/octet-stream'
}

function isImageFile(file: File) {
  const extension = getExtension(file.name)
  if (IMAGE_EXTENSIONS.has(extension)) {
    return true
  }
  return false
}

export function buildDatasetArchive(rawFiles: File[]): Result<DatasetArchive> {
  const imageFiles = rawFiles.filter(isImageFile)
  if (imageFiles.length === 0) {
    return err(new DomainError('DATASET_NO_IMAGES'))
  }

  imageFiles.sort((left, right) => left.webkitRelativePath.localeCompare(right.webkitRelativePath))

  const files: ArchivedImageFile[] = imageFiles.map((file, index) => {
    const extension = getExtension(file.name) || '.jpg'
    const archivedName = `${String(index + 1).padStart(4, '0')}${extension}`
    return {
      archivedName,
      originalName: file.name,
      contentType: detectContentType(file.name),
      sizeBytes: file.size,
      file,
    }
  })

  const manifest: DatasetManifest = {
    version: 1,
    imageCount: files.length,
    files: files.map(({ archivedName, originalName, contentType, sizeBytes }) => ({
      archivedName,
      originalName,
      contentType,
      sizeBytes,
    })),
  }

  const manifestBlob = new Blob([JSON.stringify(manifest, null, 2)], { type: 'application/json' })
  return ok({ manifest, files, manifestBlob })
}

export function totalArchiveBytes(archive: DatasetArchive) {
  return archive.files.reduce((sum, file) => sum + file.sizeBytes, archive.manifestBlob.size)
}

function createArchiveMetadata(images: readonly PreparedImage[]) {
  if (images.length === 0) {
    return err<{ sortedImages: PreparedImage[]; files: ArchivedImageFile[]; manifest: DatasetManifest }>(
      new DomainError('DATASET_NO_IMAGES'),
    )
  }
  if (images.length > 9999) {
    return err<{ sortedImages: PreparedImage[]; files: ArchivedImageFile[]; manifest: DatasetManifest }>(
      new DomainError('DATASET_TOO_MANY_IMAGES'),
    )
  }

  const sortedImages = [...images].sort((left, right) => {
    const leftPath = left.source.relativePath
    const rightPath = right.source.relativePath
    return leftPath < rightPath ? -1 : leftPath > rightPath ? 1 : 0
  })

  const files: ArchivedImageFile[] = sortedImages.map((image, index) => {
    const archivedName = `${String(index + 1).padStart(4, '0')}.jpg`
    return {
      archivedName,
      originalName: image.source.originalName,
      contentType: 'image/jpeg',
      sizeBytes: image.file.size,
      file: image.file,
    }
  })

  const manifest: DatasetManifest = {
    version: 1,
    imageCount: files.length,
    files: files.map(({ archivedName, originalName, contentType, sizeBytes }, index) => ({
      archivedName,
      originalName,
      contentType,
      sizeBytes,
      sourceRelativePath: sortedImages[index]!.source.relativePath,
    })),
  }

  return ok({ sortedImages, files, manifest })
}

function serializeManifest(manifest: DatasetManifest) {
  return JSON.stringify(manifest, null, 2)
}

export type PreparedDatasetProjection = {
  canArchive: boolean
  archiveError: 'DATASET_NO_IMAGES' | 'DATASET_TOO_MANY_IMAGES' | null
  imageCount: number
  actions: { kept: number; converted: number }
  skipped: { directoryExcluded: number; nonImageIgnored: number; notConverted: number; conversionFailed: number }
  imageBytes: number
  totalBytes: number | null
  entries: readonly {
    sourceRelativePath: string
    archivedName: string | null
    action: PreparedImage['action'] | null
    reason: SkippedFile['reason'] | null
    error: SkippedFile['error']
  }[]
}

function comparePaths(left: string, right: string): number {
  return left < right ? -1 : left > right ? 1 : 0
}

export function projectPreparedDataset(prepared: PreparedDataset): PreparedDatasetProjection {
  const imageCount = prepared.images.length
  const archiveError = imageCount === 0
    ? 'DATASET_NO_IMAGES'
    : imageCount > 9999
      ? 'DATASET_TOO_MANY_IMAGES'
      : null
  const metadata = archiveError === null ? createArchiveMetadata(prepared.images)[1] : null
  const sortedImages = metadata?.sortedImages ?? [...prepared.images].sort((left, right) =>
    comparePaths(left.source.relativePath, right.source.relativePath),
  )
  const imageEntries = sortedImages.map((image, index) => ({
    sourceRelativePath: image.source.relativePath,
    archivedName: metadata?.files[index]?.archivedName ?? null,
    action: image.action,
    reason: null,
    error: null,
  }))
  const skippedEntries = prepared.skipped.map((item) => ({
    sourceRelativePath: item.source.relativePath,
    archivedName: null,
    action: null,
    reason: item.reason,
    error: item.error,
  }))
  const entries = [...imageEntries, ...skippedEntries].sort((left, right) =>
    comparePaths(left.sourceRelativePath, right.sourceRelativePath),
  )
  const imageBytes = prepared.images.reduce((sum, image) => sum + image.file.size, 0)
  const manifestBytes = metadata
    ? new TextEncoder().encode(serializeManifest(metadata.manifest)).byteLength
    : null

  return {
    canArchive: archiveError === null,
    archiveError,
    imageCount,
    actions: {
      kept: prepared.images.filter((image) => image.action === 'kept').length,
      converted: prepared.images.filter((image) => image.action === 'converted').length,
    },
    skipped: {
      directoryExcluded: prepared.skipped.filter((item) => item.reason === 'directory-excluded').length,
      nonImageIgnored: prepared.skipped.filter((item) => item.reason === 'non-image-ignored').length,
      notConverted: prepared.skipped.filter((item) => item.reason === 'not-converted').length,
      conversionFailed: prepared.skipped.filter((item) => item.reason === 'conversion-failed').length,
    },
    imageBytes,
    totalBytes: manifestBytes === null ? null : imageBytes + manifestBytes,
    entries,
  }
}

export function buildPreparedDatasetArchive(images: readonly PreparedImage[]): Result<DatasetArchive> {
  const [error, metadata] = createArchiveMetadata(images)
  if (error || !metadata) return err(error ?? new DomainError('UNKNOWN'))

  const manifestBlob = new Blob([serializeManifest(metadata.manifest)], { type: 'application/json' })
  return ok({ manifest: metadata.manifest, files: metadata.files, manifestBlob })
}

export function summarizeDatasetArchive(
  images: readonly PreparedImage[],
): Result<{ imageCount: number; totalBytes: number }> {
  const [error, metadata] = createArchiveMetadata(images)
  if (error || !metadata) return err(error ?? new DomainError('UNKNOWN'))

  const manifestBytes = new TextEncoder().encode(serializeManifest(metadata.manifest)).byteLength
  const imageBytes = metadata.files.reduce((sum, file) => sum + file.sizeBytes, 0)
  return ok({ imageCount: metadata.files.length, totalBytes: imageBytes + manifestBytes })
}
