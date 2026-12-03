import { describe, expect, it, vi } from 'vitest'
import { DomainError } from '@/shared/domain-error'
import { ok } from '@/shared/result'
import type { DatasetSource, FolderSummary, ProcessingRules } from '../../domain/entities/dataset-preprocessing.entity'
import type { ImageConversionPort } from '../../domain/repositories/image-conversion.port'
import { buildPreparedDatasetArchive } from '../../domain/services/dataset-archive.service'
import { applyFolderRules } from '../../domain/services/dataset-preprocessing.service'
import { inspectDatasetFolderUseCase, prepareDatasetUseCase } from './prepare-dataset.usecase'

function source(relativePath: string, kind: DatasetSource['kind']): DatasetSource {
  const originalName = relativePath.split('/').at(-1)!
  return {
    relativePath,
    originalName,
    nested: relativePath.includes('/'),
    file: new File(['source bytes'], originalName),
    kind,
  }
}

function withRelativePath(file: File, relativePath: string): File {
  Object.defineProperty(file, 'webkitRelativePath', { value: relativePath })
  return file
}

function convertRules(overrides: Partial<ProcessingRules> = {}): ProcessingRules {
  return { directories: 'recursive', nonImages: 'ignore', nonJpeg: 'convert', ...overrides }
}

function conversionPort(convertToJpeg: ImageConversionPort['convertToJpeg']): ImageConversionPort {
  return { convertToJpeg }
}

describe('inspect dataset folder', () => {
  it('keeps root-relative paths and classifies by filename only', async () => {
    const rootJpeg = withRelativePath(new File(['not jpeg bytes'], 'same.JPEG', { type: 'text/plain' }), 'photos/same.JPEG')
    const nestedJpeg = withRelativePath(new File(['not jpeg bytes'], 'same.JPEG', { type: 'text/plain' }), 'photos/nested/same.JPEG')
    const png = withRelativePath(new File(['not png bytes'], 'image.png', { type: 'image/jpeg' }), 'photos/image.png')
    const text = withRelativePath(new File(['not an image'], 'notes.jpg.txt', { type: 'image/jpeg' }), 'photos/notes.jpg.txt')

    for (const property of ['type', 'arrayBuffer', 'text', 'stream', 'slice']) {
      Object.defineProperty(rootJpeg, property, { get: () => { throw new Error(`Read ${property} during folder inspection`) } })
    }

    const [error, summary] = await inspectDatasetFolderUseCase([rootJpeg, nestedJpeg, png, text])

    expect(error).toBeNull()
    expect(summary?.folderName).toBe('photos')
    expect(summary?.sources.map(({ relativePath, originalName, nested, kind }) => ({ relativePath, originalName, nested, kind }))).toEqual([
      { relativePath: 'same.JPEG', originalName: 'same.JPEG', nested: false, kind: 'jpeg' },
      { relativePath: 'nested/same.JPEG', originalName: 'same.JPEG', nested: true, kind: 'jpeg' },
      { relativePath: 'image.png', originalName: 'image.png', nested: false, kind: 'non-jpeg' },
      { relativePath: 'notes.jpg.txt', originalName: 'notes.jpg.txt', nested: false, kind: 'non-image' },
    ])
    expect(summary?.sources.map(({ file }) => file)).toEqual([rootJpeg, nestedJpeg, png, text])
    expect(summary?.sources[0].file).toBe(rootJpeg)
    expect(summary?.sources[1].file).toBe(nestedJpeg)
  })

  it.each([
    ['photo.png.jPg', 'jpeg'],
    ['photo.jpg.PNG', 'non-jpeg'],
    ['photo.WeBp', 'non-jpeg'],
    ['photo.HEIC', 'non-jpeg'],
    ['photo.HeIf', 'non-jpeg'],
    ['photo.HIF', 'non-jpeg'],
    ['photo.jpeg.', 'non-image'],
    ['photo.gif', 'non-image'],
  ])('classifies %s by its final suffix', async (name, kind) => {
    const file = withRelativePath(new File([], name), `photos/${name}`)
    const [error, summary] = await inspectDatasetFolderUseCase([file])

    expect(error).toBeNull()
    expect(summary?.sources[0]?.kind).toBe(kind)
  })

  it('preserves a POSIX backslash basename as a root file distinct from a nested path', async () => {
    const literalName = 'a\\b.jpg'
    const literalRootFile = withRelativePath(
      new File(['literal root bytes'], literalName, { type: 'image/jpeg' }),
      'photos/' + literalName,
    )
    const nestedFile = withRelativePath(
      new File(['nested bytes'], 'b.jpg', { type: 'image/jpeg' }),
      'photos/a/b.jpg',
    )

    const [error, summary] = await inspectDatasetFolderUseCase([literalRootFile, nestedFile])

    expect(error).toBeNull()
    const literalSource = summary!.sources[0]!
    const nestedSource = summary!.sources[1]!
    expect(literalRootFile.name).toBe(literalName)
    expect(literalSource.originalName).toBe(literalRootFile.name)
    expect(literalSource.relativePath).toBe(literalName)
    expect(literalSource.nested).toBe(false)
    expect(literalSource.file).toBe(literalRootFile)
    expect(nestedSource.originalName).toBe('b.jpg')
    expect(nestedSource.relativePath).toBe('a/b.jpg')
    expect(nestedSource.nested).toBe(true)
    expect(nestedSource.file).toBe(nestedFile)

    const rootOnly = applyFolderRules(summary!, {
      directories: 'root-only',
      nonImages: null,
      nonJpeg: null,
    })
    expect(rootOnly.jpegSources).toHaveLength(1)
    expect(rootOnly.jpegSources[0]).toBe(literalSource)
    expect(rootOnly.excludedSources).toHaveLength(1)
    expect(rootOnly.excludedSources[0]).toBe(nestedSource)

    const [archiveError, archive] = buildPreparedDatasetArchive(
      summary!.sources.map((source) => ({ source, file: source.file, action: 'kept' as const })),
    )
    expect(archiveError).toBeNull()
    expect(archive?.manifest.files.map(({ sourceRelativePath }) => sourceRelativePath)).toEqual([
      'a/b.jpg',
      literalName,
    ])
    expect(archive?.manifest.files.map(({ originalName }) => originalName)).toEqual(['b.jpg', literalName])
  })

  it('returns a path error when any selected file lacks a relative path', async () => {
    const file = new File(['image'], 'image.jpg', { type: 'image/jpeg' })

    const [error, summary] = await inspectDatasetFolderUseCase([file])

    expect(error?.code).toBe('DATASET_PATH_UNAVAILABLE')
    expect(summary).toBeNull()
  })
})

describe('prepare dataset', () => {
  it('converts non-JPEG files sequentially, keeps returned files, and continues after a file error', async () => {
    const jpeg = source('root.jpg', 'jpeg')
    const first = source('first.png', 'non-jpeg')
    const second = source('second.webp', 'non-jpeg')
    const third = source('third.png', 'non-jpeg')
    const firstOutput = new File(['converted first'], 'first.jpg', { type: 'image/jpeg' })
    const thirdOutput = new File(['converted third with extra bytes'], 'third.jpeg', { type: 'image/jpeg' })
    const calls: File[] = []
    let activeConversions = 0
    let maxActiveConversions = 0
    const conversion = conversionPort(async (file) => {
      calls.push(file)
      activeConversions += 1
      maxActiveConversions = Math.max(maxActiveConversions, activeConversions)
      await new Promise((resolve) => setTimeout(resolve, 0))
      activeConversions -= 1
      if (file === second.file) return [new DomainError('DATASET_CONVERSION_FAILED', 'second failed'), null]
      return ok(file === first.file ? firstOutput : thirdOutput)
    })

    const [error, prepared] = await prepareDatasetUseCase(
      { conversion },
      { summary: { folderName: 'set', sources: [jpeg, first, second, third] }, rules: convertRules() },
    )

    expect(error).toBeNull()
    expect(calls).toEqual([first.file, second.file, third.file])
    expect(maxActiveConversions).toBe(1)
    expect(prepared?.images.map(({ file }) => file)).toEqual([jpeg.file, firstOutput, thirdOutput])
    expect(prepared?.images.map(({ source: item, action }) => [item, action])).toEqual([
      [jpeg, 'kept'],
      [first, 'converted'],
      [third, 'converted'],
    ])
    expect(prepared?.images[1].file).toBe(firstOutput)
    expect(prepared?.images[2].file.size).toBe(thirdOutput.size)
    expect(prepared?.skipped).toHaveLength(1)
    expect(prepared?.skipped[0].source).toBe(second)
    expect(prepared?.skipped[0].reason).toBe('conversion-failed')
    expect(prepared?.skipped[0].error?.code).toBe('DATASET_CONVERSION_FAILED')
  })

  it('records a non-JPEG conversion output as a per-file failure', async () => {
    const image = source('photo.png', 'non-jpeg')
    const wrongOutput = new File(['still png'], 'converted.png', { type: 'image/png' })
    const conversion = conversionPort(async () => ok(wrongOutput))

    const [error, prepared] = await prepareDatasetUseCase(
      { conversion },
      { summary: { folderName: 'set', sources: [image] }, rules: convertRules() },
    )

    expect(error).toBeNull()
    expect(prepared?.images).toEqual([])
    expect(prepared?.skipped[0].source).toBe(image)
    expect(prepared?.skipped[0].reason).toBe('conversion-failed')
    expect(prepared?.skipped[0].error?.code).toBe('DATASET_CONVERSION_OUTPUT_NOT_JPEG')
  })

  it('records a thrown conversion error and continues with later files', async () => {
    const first = source('first.png', 'non-jpeg')
    const second = source('second.png', 'non-jpeg')
    const output = new File(['converted'], 'second.jpg', { type: 'image/jpeg' })
    const calls: File[] = []
    const conversion = conversionPort(async (file) => {
      calls.push(file)
      if (file === first.file) throw new Error('decoder failed')
      return ok(output)
    })

    const [error, prepared] = await prepareDatasetUseCase(
      { conversion },
      { summary: { folderName: 'set', sources: [first, second] }, rules: convertRules() },
    )

    expect(error).toBeNull()
    expect(calls).toEqual([first.file, second.file])
    expect(prepared?.images.map(({ file }) => file)).toEqual([output])
    expect(prepared?.skipped[0].source).toBe(first)
    expect(prepared?.skipped[0].error?.code).toBe('DATASET_CONVERSION_FAILED')
  })

  it('keeps every failure in the result when no image converts', async () => {
    const first = source('first.png', 'non-jpeg')
    const second = source('second.webp', 'non-jpeg')
    const conversion = conversionPort(async (file) => {
      if (file === first.file) return [new DomainError('DATASET_CONVERSION_FAILED'), null]
      throw new Error('decoder failed')
    })

    const [error, prepared] = await prepareDatasetUseCase(
      { conversion },
      { summary: { folderName: 'set', sources: [first, second] }, rules: convertRules() },
    )

    expect(error).toBeNull()
    expect(prepared?.images).toEqual([])
    expect(prepared?.skipped.map(({ source: item, reason }) => [item, reason])).toEqual([
      [first, 'conversion-failed'],
      [second, 'conversion-failed'],
    ])
    expect(prepared?.skipped[0].error?.code).toBe('DATASET_CONVERSION_FAILED')
    expect(prepared?.skipped[1].error?.code).toBe('DATASET_CONVERSION_FAILED')
  })

  it('does not convert files excluded by the selected directory scope', async () => {
    const rootImage = source('root.png', 'non-jpeg')
    const nestedImage = source('nested/child.png', 'non-jpeg')
    const output = new File(['converted'], 'root.jpg', { type: 'image/jpeg' })
    const convertToJpeg = vi.fn(async () => ok(output))

    const [error, prepared] = await prepareDatasetUseCase(
      { conversion: conversionPort(convertToJpeg) },
      {
        summary: { folderName: 'set', sources: [nestedImage, rootImage] },
        rules: convertRules({ directories: 'root-only' }),
      },
    )

    expect(error).toBeNull()
    expect(convertToJpeg).toHaveBeenCalledOnce()
    expect(convertToJpeg).toHaveBeenCalledWith(rootImage.file)
    expect(prepared?.images.map(({ source: item }) => item)).toEqual([rootImage])
    expect(prepared?.skipped).toEqual([
      { source: nestedImage, reason: 'directory-excluded', error: null },
    ])
  })

  it('requires an explicit non-JPEG rule for a folder containing only one PNG', async () => {
    const png = source('only.png', 'non-jpeg')
    const convertToJpeg = vi.fn(async () => ok(new File(['converted'], 'only.jpg')))

    const [error, prepared] = await prepareDatasetUseCase(
      { conversion: conversionPort(convertToJpeg) },
      {
        summary: { folderName: 'set', sources: [png] },
        rules: convertRules({ nonJpeg: null }),
      },
    )

    expect(error?.code).toBe('DATASET_RULES_REQUIRED')
    expect(prepared).toBeNull()
    expect(convertToJpeg).not.toHaveBeenCalled()
  })

  it('requires manual file cleanup when a present category uses the manual rule', async () => {
    const png = source('only.png', 'non-jpeg')
    const text = source('notes.txt', 'non-image')
    const convertToJpeg = vi.fn(async () => ok(new File(['converted'], 'only.jpg')))

    const [error, prepared] = await prepareDatasetUseCase(
      { conversion: conversionPort(convertToJpeg) },
      {
        summary: { folderName: 'set', sources: [png, text] },
        rules: convertRules({ nonImages: 'manual', nonJpeg: 'manual' }),
      },
    )

    expect(error?.code).toBe('DATASET_MANUAL_REQUIRED')
    expect(prepared).toBeNull()
    expect(convertToJpeg).not.toHaveBeenCalled()
  })
})
