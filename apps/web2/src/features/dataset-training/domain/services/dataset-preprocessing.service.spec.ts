import { describe, expect, it } from 'vitest'
import type { DatasetSource, FolderSummary, ProcessingRules } from '../entities/dataset-preprocessing.entity'
import { applyFolderRules } from './dataset-preprocessing.service'

function source(relativePath: string, kind: DatasetSource['kind']): DatasetSource {
  const originalName = relativePath.split('/').at(-1)!
  return { relativePath, originalName, nested: relativePath.includes('/'), kind, file: new File([], originalName) }
}

const rules: ProcessingRules = { directories: 'root-only', nonImages: 'ignore', nonJpeg: 'convert' }

describe('dataset folder rules', () => {
  it('requires scope selection before classifying nested folders', () => {
    const summary: FolderSummary = { folderName: 'set', sources: [source('a.jpg', 'jpeg'), source('child/b.png', 'non-jpeg')] }
    const result = applyFolderRules(summary, { directories: null, nonImages: null, nonJpeg: null })
    expect(result.unresolvedCategories).toEqual(['directories'])
    expect(result.manualCategories).toEqual([])
    expect(result.scopedSources).toEqual([])
    expect(result.excludedSources).toEqual([])
  })

  it('excludes nested files before requiring non-image and non-JPEG choices', () => {
    const jpeg = source('a.jpg', 'jpeg')
    const nestedText = source('child/notes.txt', 'non-image')
    const nestedPng = source('child/b.png', 'non-jpeg')
    const result = applyFolderRules({ folderName: 'set', sources: [nestedText, jpeg, nestedPng] }, { ...rules, nonImages: null, nonJpeg: null })
    expect(result.scopedSources).toEqual([jpeg])
    expect(result.excludedSources).toEqual([nestedText, nestedPng])
    expect(result.jpegSources).toEqual([jpeg])
    expect(result.nonImageSources).toEqual([])
    expect(result.nonJpegSources).toEqual([])
    expect(result.unresolvedCategories).toEqual([])
    expect(result.manualCategories).toEqual([])
  })

  it('includes all recursive categories and preserves same-basename sources', () => {
    const sources = [source('child/a.jpg', 'jpeg'), source('a.jpg', 'jpeg'), source('child/b.png', 'non-jpeg'), source('notes.txt', 'non-image')]
    const result = applyFolderRules({ folderName: 'set', sources }, { ...rules, directories: 'recursive' })
    expect(result.scopedSources).toEqual(sources)
    expect(result.excludedSources).toEqual([])
    expect(result.jpegSources).toEqual(sources.slice(0, 2))
    expect(result.nonJpegSources).toEqual([sources[2]])
    expect(result.nonImageSources).toEqual([sources[3]])
    expect(result.unresolvedCategories).toEqual([])
    expect(result.manualCategories).toEqual([])
  })

  it('requires only categories actually present within the selected scope', () => {
    const summary: FolderSummary = { folderName: 'set', sources: [source('a.png', 'non-jpeg'), source('notes.txt', 'non-image')] }
    const result = applyFolderRules(summary, { directories: null, nonImages: null, nonJpeg: null })
    expect(result.unresolvedCategories).toEqual(['nonImages', 'nonJpeg'])
    expect(result.manualCategories).toEqual([])
    expect(result.scopedSources).toEqual(summary.sources)
  })

  it('reports manual categories without dropping files or changing input', () => {
    const sources = Object.freeze([source('notes.txt', 'non-image'), source('a.png', 'non-jpeg')])
    const summary = Object.freeze({ folderName: 'set', sources })
    const choices = Object.freeze({ directories: 'recursive', nonImages: 'manual', nonJpeg: 'manual' } as const)
    const result = applyFolderRules(summary, choices)
    expect(result.manualCategories).toEqual(['nonImages', 'nonJpeg'])
    expect(result.unresolvedCategories).toEqual([])
    expect(result.scopedSources).toEqual(sources)
    expect(result.excludedSources).toEqual([])
    expect(summary.sources).toBe(sources)
  })

  it('does not require irrelevant manual or missing rules for an empty folder', () => {
    const result = applyFolderRules({ folderName: 'empty', sources: [] }, { directories: null, nonImages: 'manual', nonJpeg: 'manual' })
    expect(result.scopedSources).toEqual([])
    expect(result.unresolvedCategories).toEqual([])
    expect(result.manualCategories).toEqual([])
  })
})
