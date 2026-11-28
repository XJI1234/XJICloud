import { describe, expect, it, vi } from 'vitest'
import { DomainError } from '@/shared/domain-error'
import type { DatasetSource, PreparedDataset, PreparedImage, SkippedFile } from '../entities/dataset-preprocessing.entity'
import type { DatasetManifest } from '../entities/training-job.entity'
import { buildPreparedDatasetArchive, projectPreparedDataset, summarizeDatasetArchive, totalArchiveBytes } from './dataset-archive.service'

function prepared(relativePath: string, file = new File(['xx'], relativePath.split('/').at(-1)!)): PreparedImage {
  const originalName = relativePath.split('/').at(-1)!
  return {
    source: { relativePath, originalName, nested: relativePath.includes('/'), file, kind: 'jpeg' },
    file,
    action: 'kept',
  }
}

describe('dataset archive', () => {
  it('returns DATASET_NO_IMAGES when there are no prepared images', () => {
    const [error, archive] = buildPreparedDatasetArchive([])
    expect(error?.code).toBe('DATASET_NO_IMAGES')
    expect(archive).toBeNull()
  })

  it('sorts by source path using string comparison and keeps duplicate basenames', () => {
    const images = Object.freeze([prepared('z/a.jpg'), prepared('a/a.jpg'), prepared('Z/a.jpg')])
    const [error, archive] = buildPreparedDatasetArchive(images)
    expect(error).toBeNull()
    expect(archive?.files.map((file) => file.archivedName)).toEqual(['0001.jpg', '0002.jpg', '0003.jpg'])
    expect(archive?.manifest.files.map((file) => file.sourceRelativePath)).toEqual(['Z/a.jpg', 'a/a.jpg', 'z/a.jpg'])
    expect(archive?.files.map((file) => file.originalName)).toEqual(['a.jpg', 'a.jpg', 'a.jpg'])
    expect(archive?.files[0]?.file).toBe(images[2]?.file)
    expect(archive?.manifest.version).toBe(1)
    expect(archive?.manifest.imageCount).toBe(3)
    expect(images[0]?.source.relativePath).toBe('z/a.jpg')
  })

  it('archives the actual converted File bytes and original source name without copying or renaming', () => {
    const original = new File(['original png bytes'], 'input.png', { type: 'image/png' })
    const converted = new File(['JPEG!'], 'converted.JPEG', { type: 'text/plain' })
    const image: PreparedImage = {
      source: { relativePath: 'child/input.png', originalName: 'input.png', nested: true, file: original, kind: 'non-jpeg' },
      file: converted,
      action: 'converted',
    }
    const [error, archive] = buildPreparedDatasetArchive([image])
    expect(error).toBeNull()
    expect(archive?.files[0]).toEqual({ archivedName: '0001.jpg', originalName: 'input.png', contentType: 'image/jpeg', sizeBytes: 5, file: converted })
    expect(archive?.manifest.files).toEqual([{ archivedName: '0001.jpg', originalName: 'input.png', contentType: 'image/jpeg', sizeBytes: 5, sourceRelativePath: 'child/input.png' }])
    expect(converted.name).toBe('converted.JPEG')
    expect(archive?.files[0]?.file).toBe(converted)
    expect(archive?.manifestBlob.type).toBe('application/json')
    expect(archive?.manifestBlob.size).toBe(new Blob([JSON.stringify(archive?.manifest, null, 2)]).size)
    expect(totalArchiveBytes(archive!)).toBe(5 + archive!.manifestBlob.size)
  })

  it('summarizes actual converted bytes with archive manifest byte size without creating a Blob', () => {
    const original = new File(['original png bytes'], '输入 图.png', { type: 'image/png' })
    const converted = new File([new Uint8Array([0, 1, 2, 3, 4, 5, 6])], '已转换.jpg', { type: 'image/jpeg' })
    const images: PreparedImage[] = [
      {
        source: {
          relativePath: '公寓/房间一/输入 图.png',
          originalName: '输入 图.png',
          nested: true,
          file: original,
          kind: 'non-jpeg',
        },
        file: converted,
        action: 'converted',
      },
      prepared('公寓/厅/é.jpeg', new File(['jpeg'], 'é.jpeg', { type: 'text/plain' })),
    ]
    const [archiveError, archive] = buildPreparedDatasetArchive(images)
    expect(archiveError).toBeNull()
    const blobSpy = vi.spyOn(globalThis, 'Blob')

    try {
      const [error, summary] = summarizeDatasetArchive(images)
      expect(error).toBeNull()
      expect(summary).toEqual({
        imageCount: 2,
        totalBytes: totalArchiveBytes(archive!),
      })
      expect(blobSpy).not.toHaveBeenCalled()
    } finally {
      blobSpy.mockRestore()
    }
  })

  it('rejects empty and over-limit prepared image sets when summarizing', () => {
    const [emptyError, emptySummary] = summarizeDatasetArchive([])
    expect(emptyError?.code).toBe('DATASET_NO_IMAGES')
    expect(emptySummary).toBeNull()

    const image = prepared('a.jpg')
    const [tooManyError, tooManySummary] = summarizeDatasetArchive(Array.from({ length: 10000 }, () => image))
    expect(tooManyError?.code).toBe('DATASET_TOO_MANY_IMAGES')
    expect(tooManySummary).toBeNull()
  })

  it('keeps an existing JPEG File regardless of MIME and byte validity', () => {
    const file = new File(['not decoded'], 'a.JPEG', { type: 'text/plain' })
    const [error, archive] = buildPreparedDatasetArchive([prepared('a.JPEG', file)])
    expect(error).toBeNull()
    expect(archive?.files[0]?.file).toBe(file)
    expect(archive?.files[0]?.contentType).toBe('image/jpeg')
    expect(archive?.files[0]?.archivedName).toBe('0001.jpg')
  })

  it('allows sourceRelativePath to remain absent in version 1 manifests', () => {
    const manifest: DatasetManifest = { version: 1, imageCount: 1, files: [{ archivedName: '0001.jpg', originalName: 'a.jpg', contentType: 'image/jpeg', sizeBytes: 2 }] }
    expect(JSON.parse(JSON.stringify(manifest)).files[0].sourceRelativePath).toBeUndefined()
  })

  it('accepts 9999 successful images with exactly four-digit numbering', () => {
    const images = Array.from({ length: 9999 }, (_, index) => prepared(`${String(index).padStart(5, '0')}.jpg`))
    const [error, archive] = buildPreparedDatasetArchive(images)
    expect(error).toBeNull()
    expect(archive?.manifest.imageCount).toBe(9999)
    expect(archive?.files.at(-1)?.archivedName).toBe('9999.jpg')
  })

  it('rejects 10000 successful images rather than generating five-digit names', () => {
    const image = prepared('a.jpg')
    const [error, archive] = buildPreparedDatasetArchive(Array.from({ length: 10000 }, () => image))
    expect(error?.code).toBe('DATASET_TOO_MANY_IMAGES')
    expect(archive).toBeNull()
  })

  it('projects exact actions, skipped reasons, bytes, and canonical archive names', () => {
    const kept = prepared('a/kept.jpg', new File([new Uint8Array([1, 2, 3])], 'kept.jpg'))
    const convertedSource: DatasetSource = {
      relativePath: 'b/converted.png',
      originalName: 'converted.png',
      nested: true,
      file: new File(['original'], 'converted.png'),
      kind: 'non-jpeg',
    }
    const converted: PreparedImage = {
      source: convertedSource,
      file: new File([new Uint8Array([4, 5, 6, 7, 8])], 'converted.jpg'),
      action: 'converted',
    }
    const skippedSource = (relativePath: string, kind: DatasetSource['kind']): DatasetSource => ({
      relativePath,
      originalName: relativePath.split('/').at(-1)!,
      nested: relativePath.includes('/'),
      file: new File(['source'], relativePath.split('/').at(-1)!),
      kind,
    })
    const failure = new DomainError('DATASET_CONVERSION_FAILED')
    const preparedDataset: PreparedDataset = {
      folderName: 'photos',
      images: [converted, kept],
      skipped: [
        { source: skippedSource('c/excluded.jpg', 'jpeg'), reason: 'directory-excluded', error: null },
        { source: skippedSource('d/ignored.txt', 'non-image'), reason: 'non-image-ignored', error: null },
        { source: skippedSource('e/failed.webp', 'non-jpeg'), reason: 'conversion-failed', error: failure },
      ],
    }
    const manifest: DatasetManifest = {
      version: 1,
      imageCount: 2,
      files: [
        { archivedName: '0001.jpg', originalName: 'kept.jpg', contentType: 'image/jpeg', sizeBytes: 3, sourceRelativePath: 'a/kept.jpg' },
        { archivedName: '0002.jpg', originalName: 'converted.png', contentType: 'image/jpeg', sizeBytes: 5, sourceRelativePath: 'b/converted.png' },
      ],
    }

    expect(projectPreparedDataset(preparedDataset)).toEqual({
      canArchive: true,
      archiveError: null,
      imageCount: 2,
      actions: { kept: 1, converted: 1 },
      skipped: { directoryExcluded: 1, nonImageIgnored: 1, notConverted: 0, conversionFailed: 1 },
      imageBytes: 8,
      totalBytes: 8 + new TextEncoder().encode(JSON.stringify(manifest, null, 2)).byteLength,
      entries: [
        { sourceRelativePath: 'a/kept.jpg', archivedName: '0001.jpg', action: 'kept', reason: null, error: null },
        { sourceRelativePath: 'b/converted.png', archivedName: '0002.jpg', action: 'converted', reason: null, error: null },
        { sourceRelativePath: 'c/excluded.jpg', archivedName: null, action: null, reason: 'directory-excluded', error: null },
        { sourceRelativePath: 'd/ignored.txt', archivedName: null, action: null, reason: 'non-image-ignored', error: null },
        { sourceRelativePath: 'e/failed.webp', archivedName: null, action: null, reason: 'conversion-failed', error: failure },
      ],
    })
  })

  it('retains skipped paths and counts when no prepared images can be archived', () => {
    const failure = new DomainError('DATASET_CONVERSION_FAILED')
    const source: DatasetSource = {
      relativePath: 'z/failed.png',
      originalName: 'failed.png',
      nested: true,
      file: new File(['png'], 'failed.png'),
      kind: 'non-jpeg',
    }
    const preparedDataset: PreparedDataset = {
      folderName: 'photos',
      images: [],
      skipped: [{ source, reason: 'conversion-failed', error: failure } satisfies SkippedFile],
    }

    expect(projectPreparedDataset(preparedDataset)).toEqual({
      canArchive: false,
      archiveError: 'DATASET_NO_IMAGES',
      imageCount: 0,
      actions: { kept: 0, converted: 0 },
      skipped: { directoryExcluded: 0, nonImageIgnored: 0, notConverted: 0, conversionFailed: 1 },
      imageBytes: 0,
      totalBytes: null,
      entries: [
        { sourceRelativePath: 'z/failed.png', archivedName: null, action: null, reason: 'conversion-failed', error: failure },
      ],
    })
  })

  it('retains all 10000 entries and statistics without assigning archive names', () => {
    const images = Array.from({ length: 10000 }, (_, index) => prepared(`${String(index).padStart(5, '0')}.jpg`))
    const projection = projectPreparedDataset({ folderName: 'photos', images, skipped: [] })

    expect(projection.canArchive).toBe(false)
    expect(projection.archiveError).toBe('DATASET_TOO_MANY_IMAGES')
    expect(projection.imageCount).toBe(10000)
    expect(projection.actions).toEqual({ kept: 10000, converted: 0 })
    expect(projection.skipped).toEqual({ directoryExcluded: 0, nonImageIgnored: 0, notConverted: 0, conversionFailed: 0 })
    expect(projection.imageBytes).toBe(20000)
    expect(projection.totalBytes).toBeNull()
    expect(projection.entries).toHaveLength(10000)
    expect(projection.entries[0]).toEqual({
      sourceRelativePath: '00000.jpg',
      archivedName: null,
      action: 'kept',
      reason: null,
      error: null,
    })
    expect(projection.entries.every(({ archivedName }) => archivedName === null)).toBe(true)
  })
})
