import { DomainError } from '@/shared/domain-error'
import { err, ok, type Result } from '@/shared/result'
import type { DatasetPreparationProgress, DatasetSource, FolderSummary, PreparedDataset, PreparedImage, ProcessingRules, SkippedFile } from '../../domain/entities/dataset-preprocessing.entity'
import type { ImageConversionPort } from '../../domain/repositories/image-conversion.port'
import { applyFolderRules } from '../../domain/services/dataset-preprocessing.service'
import { checkImageFile, checkJpegFile } from '../../domain/services/dataset-file-check.service'

function comparePaths(left: string, right: string): number {
  return left < right ? -1 : left > right ? 1 : 0
}

function normalizeFolderPath(path: string | undefined): readonly string[] | null {
  if (!path) return null
  const segments = path.split('/').filter((segment) => segment.length > 0 && segment !== '.')
  if (segments.length < 2 || segments.includes('..')) return null
  return segments
}

function conversionFailure(error: unknown): DomainError {
  if (error instanceof DomainError) return error
  const message = error instanceof Error ? error.message : String(error)
  return new DomainError('DATASET_CONVERSION_FAILED', message)
}

export async function inspectDatasetFolderUseCase(files: readonly File[]): Promise<Result<FolderSummary>> {
  let folderName: string | null = null
  const sources: DatasetSource[] = []

  for (const file of files) {
    const segments = normalizeFolderPath(file.webkitRelativePath)
    if (!segments) return err(new DomainError('DATASET_PATH_UNAVAILABLE'))

    const currentFolderName = segments[0]!
    if (folderName !== null && folderName !== currentFolderName) {
      return err(new DomainError('DATASET_PATH_UNAVAILABLE'))
    }
    folderName = currentFolderName

    const originalName = file.name
    const relativeSegments = segments.slice(1)
    const isImage = await checkImageFile(file)
    const isJpeg = isImage && await checkJpegFile(file)
    sources.push({
      relativePath: relativeSegments.join('/'),
      originalName,
      nested: relativeSegments.length > 1,
      file,
      kind: !isImage ? 'non-image' : isJpeg ? 'jpeg' : 'non-jpeg',
    })
  }

  return ok({ folderName: folderName ?? '', sources })
}

export async function prepareDatasetUseCase(
  deps: { conversion: ImageConversionPort },
  input: {
    summary: FolderSummary
    rules: ProcessingRules
    onProgress?: (progress: DatasetPreparationProgress) => void
  },
): Promise<Result<PreparedDataset>> {
  const { summary, rules } = input
  const appliedRules = applyFolderRules(summary, rules)
  if (appliedRules.unresolvedCategories.length > 0) {
    return err(new DomainError('DATASET_RULES_REQUIRED'))
  }
  if (appliedRules.manualCategories.length > 0) {
    return err(new DomainError('DATASET_MANUAL_REQUIRED'))
  }

  const preparedBySource = new Map<DatasetSource, PreparedImage>()
  const skippedBySource = new Map<DatasetSource, SkippedFile>()

  for (const source of appliedRules.excludedSources) {
    skippedBySource.set(source, { source, reason: 'directory-excluded', error: null })
  }
  for (const source of appliedRules.jpegSources) {
    preparedBySource.set(source, { source, file: source.file, action: 'kept' })
  }
  for (const source of appliedRules.nonImageSources) {
    skippedBySource.set(source, { source, reason: 'non-image-ignored', error: null })
  }
  if (rules.nonJpeg === 'exclude') {
    for (const source of appliedRules.nonJpegSources) {
      skippedBySource.set(source, { source, reason: 'not-converted', error: null })
    }
  }

  const conversionSources = rules.nonJpeg === 'convert'
    ? [...appliedRules.nonJpegSources].sort((left, right) => comparePaths(left.relativePath, right.relativePath))
    : []
  let completedConversions = 0
  if (conversionSources.length > 0) {
    input.onProgress?.({ current: completedConversions, total: conversionSources.length })
  }
  for (const source of conversionSources) {
    try {
      let error: DomainError | null = null
      let output: File | null = null
      try {
        ;[error, output] = await deps.conversion.convertToJpeg(source.file)
      } catch (cause) {
        error = conversionFailure(cause)
      }

      if (error || !output) {
        skippedBySource.set(source, {
          source,
          reason: 'conversion-failed',
          error: error ?? new DomainError('DATASET_CONVERSION_FAILED'),
        })
        continue
      }

      if (!await checkJpegFile(output)) {
        skippedBySource.set(source, {
          source,
          reason: 'conversion-failed',
          error: new DomainError('DATASET_CONVERSION_OUTPUT_NOT_JPEG'),
        })
        continue
      }

      preparedBySource.set(source, { source, file: output, action: 'converted' })
    } finally {
      completedConversions += 1
      input.onProgress?.({ current: completedConversions, total: conversionSources.length })
    }
  }

  const images: PreparedImage[] = []
  const skipped: SkippedFile[] = []
  for (const source of summary.sources) {
    const prepared = preparedBySource.get(source)
    const skippedFile = skippedBySource.get(source)
    if (prepared) images.push(prepared)
    if (skippedFile) skipped.push(skippedFile)
  }

  return ok({ folderName: summary.folderName, images, skipped })
}
