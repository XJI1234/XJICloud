// @vitest-environment node
import { File } from 'node:buffer'
import { createRequire } from 'node:module'
import { readFile } from 'node:fs/promises'
import { ImageMagick, initializeImageMagick } from '@imagemagick/magick-wasm'
import { beforeAll, describe, expect, it, vi } from 'vitest'
import { ok } from '@/shared/result'
import type { DatasetArchive, DatasetUploadTicket, TrainingJobRepository } from '../../domain/entities/training-job.entity'
import type { ObjectStoragePort } from '../../domain/repositories/object-storage.port'
import { buildPreparedDatasetArchive } from '../../domain/services/dataset-archive.service'
import { inspectDatasetFolderUseCase, prepareDatasetUseCase } from '../../application/use-cases/prepare-dataset.usecase'
import { submitDatasetUseCase } from '../../application/use-cases/submit-dataset.usecase'
import { createDatasetImageConversion } from './dataset-image-conversion.adapter'
import { installNodeHeifRuntime } from './fixtures/node-heif-runtime'
import { parseGpsIfd, syntheticGps } from './fixtures/gps-fixtures'

globalThis.File = File
vi.setConfig({ testTimeout: 30_000 })

const fixtureUrl = (name: string) => new URL(`./fixtures/${name}`, import.meta.url)
const magickWasmPath = createRequire(import.meta.url).resolve('@imagemagick/magick-wasm/magick.wasm')

beforeAll(async () => {
  await initializeImageMagick(new Uint8Array(await readFile(magickWasmPath)))
}, 30000)

/** Loads a committed HEIF fixture under the user-visible filename under test. */
async function fixture(sourceName: string, fileName: string, type = 'image/heic'): Promise<File> {
  return new File([await readFile(fixtureUrl(sourceName))], fileName, { type })
}

/** Lists JPEG marker segments before pixel data. */
function jpegSegments(bytes: Uint8Array): { marker: number; data: Uint8Array }[] {
  if (bytes[0] !== 0xff || bytes[1] !== 0xd8) throw new Error('Invalid JPEG signature')
  const segments: { marker: number; data: Uint8Array }[] = []
  let offset = 2
  while (offset + 4 <= bytes.length) {
    if (bytes[offset] !== 0xff) throw new Error('Invalid JPEG marker')
    while (bytes[offset] === 0xff) offset += 1
    const marker = bytes[offset++]!
    if (marker === 0xda || marker === 0xd9) break
    if (marker === 0x01 || (marker >= 0xd0 && marker <= 0xd7)) continue
    const length = (bytes[offset]! << 8) | bytes[offset + 1]!
    if (length < 2 || offset + length > bytes.length) throw new Error('Invalid JPEG segment length')
    segments.push({ marker, data: bytes.subarray(offset + 2, offset + length) })
    offset += length
  }
  return segments
}

/** Reads the JPEG frame dimensions and chroma sampling factors. */
function jpegFrame(bytes: Uint8Array): { width: number; height: number; sampling: number[] } {
  const frame = jpegSegments(bytes).find(({ marker }) => marker >= 0xc0 && marker <= 0xcf && marker !== 0xc4 && marker !== 0xc8 && marker !== 0xcc)
  if (!frame) throw new Error('JPEG frame header not found')
  const data = frame.data
  const componentCount = data[5]!
  return {
    width: (data[3]! << 8) | data[4]!,
    height: (data[1]! << 8) | data[2]!,
    sampling: Array.from({ length: componentCount }, (_, index) => data[7 + index * 3]!),
  }
}

/** Reads EXIF Orientation from the first JPEG APP1 segment. */
function jpegOrientation(bytes: Uint8Array): number | null {
  const exif = jpegSegments(bytes).find(({ marker, data }) =>
    marker === 0xe1 && new TextDecoder().decode(data.subarray(0, 6)) === 'Exif\0\0',
  )
  if (!exif) return null
  const tiff = exif.data.subarray(6)
  if (tiff.length < 8) return null
  const marker = new TextDecoder().decode(tiff.subarray(0, 2))
  if (marker !== 'II' && marker !== 'MM') return null
  const littleEndian = marker === 'II'
  const view = new DataView(tiff.buffer, tiff.byteOffset, tiff.byteLength)
  if (view.getUint16(2, littleEndian) !== 42) return null
  const ifd0 = view.getUint32(4, littleEndian)
  if (ifd0 + 2 > tiff.length) return null
  const count = view.getUint16(ifd0, littleEndian)
  for (let index = 0; index < count; index += 1) {
    const entry = ifd0 + 2 + index * 12
    if (entry + 12 > tiff.length) return null
    if (view.getUint16(entry, littleEndian) !== 0x0112) continue
    if (view.getUint16(entry + 2, littleEndian) !== 3 || view.getUint32(entry + 4, littleEndian) !== 1) return null
    return view.getUint16(entry + 8, littleEndian)
  }
  return null
}

/** Reads semantic GPS fields from the first JPEG APP1 segment. */
function jpegGps(bytes: Uint8Array): Record<string, unknown> | null {
  const exif = jpegSegments(bytes).find(({ marker, data }) =>
    marker === 0xe1 && new TextDecoder().decode(data.subarray(0, 6)) === 'Exif\0\0',
  )
  return exif ? parseGpsIfd(exif.data) : null
}

/** Decodes JPEG pixels independently with ImageMagick. */
function decodeRgb(bytes: Uint8Array): { width: number; height: number; pixel: (x: number, y: number) => number[] } {
  return ImageMagick.read(bytes, image => {
    const rgb = image.getPixels(pixels => pixels.toByteArray(0, 0, image.width, image.height, 'RGB'))
    if (!rgb) throw new Error('ImageMagick could not export RGB pixels')
    const width = image.width
    const height = image.height
    return {
      width,
      height,
      pixel: (x, y) => Array.from(rgb.subarray((y * width + x) * 3, (y * width + x) * 3 + 3)),
    }
  })
}

/** Converts one HEIF through the public dataset image conversion adapter. */
async function convert(sourceName: string, fileName: string, type = 'image/heic') {
  const source = await fixture(sourceName, fileName, type)
  const restoreRuntime = installNodeHeifRuntime()
  try {
    const [error, output] = await createDatasetImageConversion().convertToJpeg(source)
    return { source, error, output }
  } finally {
    restoreRuntime()
  }
}

describe('HEIF image conversion upload output', () => {
  it.each([
    ['libheif-rainbow-no-gps.heic', 'camera.heic', 'image/heic', 'camera.jpg'],
    ['libheif-rainbow-no-gps.heic', 'camera.heif', 'image/heif', 'camera.jpg'],
    ['libheif-rainbow-no-gps.heic', 'camera.hif', 'image/hif', 'camera.jpg'],
  ])('routes %s selected as %s to a JPEG', async (sourceName, fileName, type, outputName) => {
    const { error, output } = await convert(sourceName, fileName, type)
    expect(error).toBeNull()
    expect(output).toBeInstanceOf(File)
    expect(output?.type).toBe('image/jpeg')
    expect(output?.name).toBe(outputName)
    const bytes = new Uint8Array(await output!.arrayBuffer())
    expect(bytes.subarray(0, 2)).toEqual(new Uint8Array([0xff, 0xd8]))
    expect(jpegFrame(bytes)).toEqual({ width: 451, height: 461, sampling: [0x11, 0x11, 0x11] })
    expect(jpegOrientation(bytes)).toBe(1)
    expect(jpegGps(bytes)).toBeNull()
  })

  it('composites transparent HEIF onto white and writes an upright 512x512 JPEG', async () => {
    const { error, output } = await convert('libheif-alpha-512x512.heic', 'transparent.heic', 'image/heic')
    expect(error).toBeNull()
    expect(output).toBeInstanceOf(File)
    const bytes = new Uint8Array(await output!.arrayBuffer())
    const frame = jpegFrame(bytes)
    const decoded = decodeRgb(bytes)

    expect(output?.name).toBe('transparent.jpg')
    expect(output?.type).toBe('image/jpeg')
    expect(frame).toEqual({ width: 512, height: 512, sampling: [0x11, 0x11, 0x11] })
    expect(decoded).toMatchObject({ width: 512, height: 512 })
    expect(jpegOrientation(bytes)).toBe(1)
    for (const [x, y] of [[0, 0], [511, 0], [0, 511], [511, 511]] as const) {
      const rgb = decoded.pixel(x, y)
      expect(rgb).toHaveLength(3)
      expect(rgb.every(channel => Math.abs(channel - 255) <= 8)).toBe(true)
    }
  })

  it('rejects truncated HEIF bytes without an uploadable output', async () => {
    const bytes = await readFile(fixtureUrl('libheif-rainbow-no-gps.heic'))
    const source = new File([bytes.subarray(0, Math.floor(bytes.length / 2))], 'truncated.heic', { type: 'image/heic' })
    const restoreRuntime = installNodeHeifRuntime()
    try {
      const [error, output] = await createDatasetImageConversion().convertToJpeg(source)
      expect(error).not.toBeNull()
      expect(output).toBeNull()
    } finally {
      restoreRuntime()
    }
  })

  it('rejects a real HEIF sequence without an uploadable output', async () => {
    const { error, output } = await convert('libheif-sequence.heif', 'burst.heif', 'image/heif')
    expect(error).not.toBeNull()
    expect(output).toBeNull()
  })
})

describe('HEIF Dataset Upload path', () => {
  it('uploads the converted JPEG under the original HEIF filename and reaches READY without a TrainingJob', async () => {
    const source = await fixture('libheif-rainbow-synthetic-gps.heic', 'holiday.heif', 'image/heif')
    Object.defineProperty(source, 'webkitRelativePath', { value: 'trip/holiday.heif' })
    const restoreRuntime = installNodeHeifRuntime()
    let archive: DatasetArchive | undefined
    try {
      const [inspectError, summary] = await inspectDatasetFolderUseCase([source])
      expect(inspectError).toBeNull()
      expect(summary?.sources[0]?.kind).toBe('non-jpeg')

      const [prepareError, prepared] = await prepareDatasetUseCase(
        { conversion: createDatasetImageConversion() },
        { summary: summary!, rules: { directories: 'recursive', nonImages: 'ignore', nonJpeg: 'convert' } },
      )
      expect(prepareError).toBeNull()
      expect(prepared?.skipped).toEqual([])
      expect(prepared?.images).toHaveLength(1)

      const [archiveError, built] = buildPreparedDatasetArchive(prepared!.images)
      expect(archiveError).toBeNull()
      archive = built!
    } finally {
      restoreRuntime()
    }

    expect(archive?.manifest.files).toEqual([
      expect.objectContaining({
        archivedName: '0001.jpg',
        originalName: 'holiday.heif',
        contentType: 'image/jpeg',
      }),
    ])
    expect(archive?.files[0]).toEqual(expect.objectContaining({
      archivedName: '0001.jpg',
      originalName: 'holiday.heif',
      contentType: 'image/jpeg',
    }))

    const uploaded = new Map<string, { blob: Blob; contentType: string }>()
    const jobs = {
      createDataset: vi.fn(async (_projectId: string, currentArchive: DatasetArchive, _name: string) => {
        const ticket: DatasetUploadTicket = {
          datasetId: 'dataset-heif',
          manifestUploadUrl: 'https://oss.example/manifest',
          uploads: [
            ...currentArchive.files.map(({ archivedName }) => ({
              archivedName,
              ossKey: archivedName,
              uploadUrl: `https://oss.example/${archivedName}`,
              contentType: 'image/jpeg',
            })),
            {
              archivedName: 'manifest.json',
              ossKey: 'manifest.json',
              uploadUrl: 'https://oss.example/manifest.json',
              contentType: 'application/json',
            },
          ],
        }
        return ok(ticket)
      }),
      completeUpload: vi.fn(async () => ok({
        id: 'dataset-heif',
        projectId: 'project-1',
        name: 'trip',
        status: 'READY' as const,
        imageCount: 1,
        sizeBytes: archive!.files[0]!.sizeBytes,
        createdAt: '',
        updatedAt: '',
        job: null,
      })),
      deleteDataset: vi.fn(async () => ok(undefined)),
    } as unknown as TrainingJobRepository
    const objectStorage: ObjectStoragePort = {
      async put(url, blob, contentType) {
        uploaded.set(url, { blob, contentType })
      },
    }

    const [submitError, dataset] = await submitDatasetUseCase(
      { jobs, objectStorage },
      { projectId: 'project-1', name: 'trip', archive: archive! },
    )

    expect(submitError).toBeNull()
    expect(dataset).toMatchObject({ status: 'READY', imageCount: 1, job: null })
    expect(jobs.createDataset).toHaveBeenCalledOnce()
    expect(jobs.completeUpload).toHaveBeenCalledWith('dataset-heif')
    expect(jobs.deleteDataset).not.toHaveBeenCalled()
    expect(uploaded.get('https://oss.example/0001.jpg')?.contentType).toBe('image/jpeg')
    expect(uploaded.get('https://oss.example/manifest.json')?.contentType).toBe('application/json')
    const uploadedJpeg = new Uint8Array(await uploaded.get('https://oss.example/0001.jpg')!.blob.arrayBuffer())
    expect(uploadedJpeg.subarray(0, 2)).toEqual(new Uint8Array([0xff, 0xd8]))
    expect(jpegGps(uploadedJpeg)).toEqual(syntheticGps)
  })

  it('produces no archive when every selected HEIF is rejected', async () => {
    const truncated = await readFile(fixtureUrl('libheif-rainbow-no-gps.heic'))
    const corrupt = new File([truncated.subarray(0, 128)], 'corrupt.heic', { type: 'image/heic' })
    const sequence = await fixture('libheif-sequence.heif', 'burst.heif', 'image/heif')
    for (const [file, path] of [[corrupt, 'trip/corrupt.heic'], [sequence, 'trip/burst.heif']] as const) {
      Object.defineProperty(file, 'webkitRelativePath', { value: path })
    }
    const restoreRuntime = installNodeHeifRuntime()
    try {
      const [, summary] = await inspectDatasetFolderUseCase([corrupt, sequence])
      const [prepareError, prepared] = await prepareDatasetUseCase(
        { conversion: createDatasetImageConversion() },
        { summary: summary!, rules: { directories: 'recursive', nonImages: 'ignore', nonJpeg: 'convert' } },
      )
      expect(prepareError).toBeNull()
      expect(prepared?.images).toEqual([])
      expect(prepared?.skipped.map(({ source }) => source.originalName)).toEqual(['corrupt.heic', 'burst.heif'])

      const [archiveError, archive] = buildPreparedDatasetArchive(prepared!.images)
      expect(archiveError?.code).toBe('DATASET_NO_IMAGES')
      expect(archive).toBeNull()

    } finally {
      restoreRuntime()
    }
  })

  it('deletes the created Dataset when HEIF upload is cancelled', async () => {
    const { source, error: conversionError, output } = await convert('libheif-rainbow-no-gps.heic', 'cancel.heic', 'image/heic')
    expect(conversionError).toBeNull()
    expect(output).toBeInstanceOf(File)
    const [archiveError, archive] = buildPreparedDatasetArchive([{
      source: {
        relativePath: 'cancel.heic',
        originalName: source.name,
        nested: false,
        file: source,
        kind: 'non-jpeg',
      },
      file: output!,
      action: 'converted',
    }])
    expect(archiveError).toBeNull()

    const owner = new AbortController()
    const jobs = {
      createDataset: vi.fn(async () => ok({
        datasetId: 'dataset-cancelled',
        manifestUploadUrl: 'https://oss.example/manifest.json',
        uploads: [{ archivedName: '0001.jpg', ossKey: '0001.jpg', uploadUrl: 'https://oss.example/0001.jpg', contentType: 'image/jpeg' }],
      })),
      completeUpload: vi.fn(),
      deleteDataset: vi.fn(async () => ok(undefined)),
    } as unknown as TrainingJobRepository
    const objectStorage: ObjectStoragePort = {
      async put() {
        owner.abort()
      },
    }

    const [error] = await submitDatasetUseCase(
      { jobs, objectStorage },
      { projectId: 'p', name: 'trip', archive: archive!, signal: owner.signal },
    )

    expect(error?.code).toBe('OPERATION_CANCELLED')
    expect(jobs.completeUpload).not.toHaveBeenCalled()
    expect(jobs.deleteDataset).toHaveBeenCalledWith('dataset-cancelled')
  })
})
