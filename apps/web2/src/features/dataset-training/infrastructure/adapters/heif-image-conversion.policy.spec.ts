// @vitest-environment node
import { File } from 'node:buffer'
import { readFile } from 'node:fs/promises'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createHeifImageConversion } from './heif-image-conversion.adapter'

const core = vi.hoisted(() => ({
  createConverter: vi.fn(),
  inspect: vi.fn(),
  toJpeg: vi.fn(),
  dispose: vi.fn(),
}))

vi.mock('@heif-convert/core', async (importOriginal) => ({
  ...(await importOriginal()),
  createConverter: core.createConverter,
}))

globalThis.File = File

const fixtureUrl = (name: string) => new URL(`./fixtures/${name}`, import.meta.url)

beforeEach(() => {
  vi.clearAllMocks()
  core.inspect.mockResolvedValue({
    fileId: 'fixture',
    brands: ['heic'],
    images: [{
      id: 'primary',
      isPrimary: true,
      codedWidth: 452,
      codedHeight: 462,
      displayWidth: 451,
      displayHeight: 461,
      gps: 'absent',
      representations: [{
        id: 'sdr',
        kind: 'sdr',
        bitDepth: 8,
        support: 'supported',
        reasons: [],
      }],
    }],
    warnings: [],
  })
  core.toJpeg.mockRejectedValue(new Error('Policy call captured without codec output'))
  core.dispose.mockResolvedValue(undefined)
  core.createConverter.mockResolvedValue({
    inspect: core.inspect,
    toJpeg: core.toJpeg,
    dispose: core.dispose,
  })
})

describe('HEIF conversion metadata policy', () => {
  it.each(['INPUT_TOO_LARGE', 'IMAGE_TOO_LARGE', 'MEMORY_BUDGET_EXCEEDED'])(
    'reports %s without returning an upload file', async (code) => {
      core.inspect.mockRejectedValueOnce({ code })
      const [error, output] = await createHeifImageConversion().convertToJpeg(new File([], 'photo.heic'))
      expect(error?.code).toBe('DATASET_CONVERSION_RESOURCE_LIMIT')
      expect(output).toBeNull()
      expect(core.toJpeg).not.toHaveBeenCalled()
    },
  )

  it('requests full-size JPEG 100/444 on an explicit white background with required compatible GPS preservation', async () => {
    const source = new File(
      [await readFile(fixtureUrl('libheif-rainbow-no-gps.heic'))],
      'rainbow.heic',
      { type: 'image/heic' },
    )

    const [error, output] = await createHeifImageConversion().convertToJpeg(source)

    expect(core.createConverter).toHaveBeenCalledOnce()
    expect(core.toJpeg).toHaveBeenCalledOnce()
    expect(error).not.toBeNull()
    expect(output).toBeNull()
    const [input, options] = core.toJpeg.mock.calls[0]!
    expect(input).toBe(source)
    expect(options).toMatchObject({
      quality: 100,
      subsampling: '444',
      background: [255, 255, 255],
      metadata: {
        mode: 'preserve-compatible',
        gps: 'preserve',
        failureMode: 'required',
      },
    })
    expect(options).not.toHaveProperty('resize')
  })

  it('rejects a source with GPS when the converted JPEG cannot preserve it', async () => {
    core.inspect.mockResolvedValueOnce({
      fileId: 'fixture',
      brands: ['heic'],
      images: [{
        id: 'primary',
        isPrimary: true,
        codedWidth: 452,
        codedHeight: 462,
        displayWidth: 451,
        displayHeight: 461,
        gps: 'present',
        representations: [{
          id: 'sdr',
          kind: 'sdr',
          bitDepth: 8,
          support: 'supported',
          reasons: [],
        }],
      }],
      warnings: [],
    })
    core.toJpeg.mockResolvedValueOnce({
      blob: new Blob([new Uint8Array([0xff, 0xd8])], { type: 'image/jpeg' }),
      mimeType: 'image/jpeg',
      width: 451,
      height: 461,
      colorReport: {
        sourceKind: 'sdr',
        sourceRepresentation: 'sdr',
        outputSpace: 'srgb',
        path: [],
        toneMapped: false,
        gainMapApplied: false,
        assumptions: [],
      },
      metadataReport: {
        fields: [],
        gps: 'absent',
        missingRequired: ['GPSLatitude'],
        exifBytes: 0,
        xmpBytes: 0,
        iccBytes: 0,
      },
      warnings: [{
        code: 'METADATA_PRESERVATION_FAILED',
        stage: 'metadata',
        message: 'GPS could not be preserved',
      }],
      timingsMs: {},
    })

    const [error, output] = await createHeifImageConversion().convertToJpeg(new File([], 'photo.heic', { type: 'image/heic' }))

    expect(error?.code).toBe('DATASET_CONVERSION_METADATA_FAILED')
    expect(output).toBeNull()
  })
})
