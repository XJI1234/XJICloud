import type { DatasetSource, FolderRuleApplication, FolderSummary, ProcessingRuleCategory, ProcessingRules } from '../entities/dataset-preprocessing.entity'

/** Classify by final filename extension, without reading file contents or MIME. */
export function datasetImageFormat(name: string): 'jpeg' | 'png-webp' | 'heif' | null {
  if (/\.(jpg|jpeg)$/i.test(name)) return 'jpeg'
  if (/\.(png|webp)$/i.test(name)) return 'png-webp'
  if (/\.(heic|heif|hif)$/i.test(name)) return 'heif'
  return null
}

// With nested files, categories cannot be resolved until the directory scope is chosen.
export function applyFolderRules(summary: FolderSummary, rules: ProcessingRules): FolderRuleApplication {
  if (rules.directories === null && summary.sources.some((source) => source.nested)) {
    return {
      scopedSources: [], excludedSources: [], jpegSources: [], nonJpegSources: [], nonImageSources: [],
      unresolvedCategories: ['directories'], manualCategories: [],
    }
  }

  const scopedSources: DatasetSource[] = []
  const excludedSources: DatasetSource[] = []
  for (const source of summary.sources) {
    if (rules.directories === 'root-only' && source.nested) {
      excludedSources.push(source)
    } else {
      scopedSources.push(source)
    }
  }

  const jpegSources = scopedSources.filter((source) => source.kind === 'jpeg')
  const nonJpegSources = scopedSources.filter((source) => source.kind === 'non-jpeg')
  const nonImageSources = scopedSources.filter((source) => source.kind === 'non-image')
  const unresolvedCategories: ProcessingRuleCategory[] = []
  const manualCategories: ProcessingRuleCategory[] = []
  for (const [category, sources] of [['nonImages', nonImageSources], ['nonJpeg', nonJpegSources]] as const) {
    if (sources.length === 0) continue
    if (rules[category] === null) unresolvedCategories.push(category)
    if (rules[category] === 'manual') manualCategories.push(category)
  }

  return {
    scopedSources, excludedSources, jpegSources, nonJpegSources, nonImageSources, unresolvedCategories, manualCategories,
  }
}
