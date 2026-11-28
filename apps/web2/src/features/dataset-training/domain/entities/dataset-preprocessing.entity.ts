import type { DomainError } from '@/shared/domain-error'

export type DatasetSource = {
  relativePath: string
  originalName: string
  nested: boolean
  file: File
  kind: 'jpeg' | 'non-jpeg' | 'non-image'
}

export type FolderSummary = {
  folderName: string
  sources: readonly DatasetSource[]
}

export type ProcessingRules = {
  directories: 'root-only' | 'recursive' | null
  nonImages: 'manual' | 'ignore' | null
  nonJpeg: 'manual' | 'convert' | 'exclude' | null
}

export type PreparedImage = {
  source: DatasetSource
  file: File
  action: 'kept' | 'converted'
}

export type SkippedFile = {
  source: DatasetSource
  reason: 'directory-excluded' | 'non-image-ignored' | 'not-converted' | 'conversion-failed'
  error: DomainError | null
}

export type PreparedDataset = {
  folderName: string
  images: readonly PreparedImage[]
  skipped: readonly SkippedFile[]
}

export type DatasetPreparationProgress = {
  current: number
  total: number
}

export type ProcessingRuleCategory = keyof ProcessingRules

export type FolderRuleApplication = {
  scopedSources: readonly DatasetSource[]
  excludedSources: readonly DatasetSource[]
  jpegSources: readonly DatasetSource[]
  nonJpegSources: readonly DatasetSource[]
  nonImageSources: readonly DatasetSource[]
  unresolvedCategories: readonly ProcessingRuleCategory[]
  manualCategories: readonly ProcessingRuleCategory[]
}
