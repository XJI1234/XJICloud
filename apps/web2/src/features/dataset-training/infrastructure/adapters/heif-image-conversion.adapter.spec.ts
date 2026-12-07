// @vitest-environment node
import { File } from 'node:buffer'
import { readFile } from 'node:fs/promises'
import { describe, expect, it } from 'vitest'
import { parseGpsIfd, syntheticGps } from './fixtures/gps-fixtures'
import { installNodeHeifRuntime } from './fixtures/node-heif-runtime'
import { createHeifImageConversion } from './heif-image-conversion.adapter'

globalThis.File = File

const fixtureUrl = (name: string) => new URL(`./fixtures/${name}`, import.meta.url)

async function fixture(name: string): Promise<File> {
  return new File([await readFile(fixtureUrl(name))], name, { type: 'image/heic' })
}

type JpegSegment = { marker: number; data: Uint8Array }

function jpegSegments(bytes: Uint8Array): JpegSegment[] {
  if (bytes[0] !== 0xff || bytes[1] !== 0xd8) throw new Error('Invalid JPEG signature')
  const segments: JpegSegment[] = []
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

function jpegFrame(bytes: Uint8Array): { width: number; height: number; sampling: number[] } {
  const frame = jpegSegments(bytes).find(({ marker }) => marker >= 0xc0 && marker <= 0xcf && marker !== 0xc4 && marker !== 0xc8 && marker !== 0xcc)
  if (!frame) throw new Error('JPEG frame header not found')
  const data = frame.data
  const height = (data[1]! << 8) | data[2]!
  const width = (data[3]! << 8) | data[4]!
  const componentCount = data[5]!
  return {
    width,
    height,
    sampling: Array.from({ length: componentCount }, (_, index) => data[7 + index * 3]!),
  }
}

function jpegGps(bytes: Uint8Array): Record<string, unknown> | null {
  const exif = jpegSegments(bytes).find(({ marker, data }) =>
    marker === 0xe1 && new TextDecoder().decode(data.subarray(0, 6)) === 'Exif\0\0',
  )
  return exif ? parseGpsIfd(exif.data) : null
}

describe('HEIF image conversion', () => {
  it('converts a real 8-bit SDR HEIF at full display resolution without adding GPS', async () => {
    const source = await fixture('libheif-rainbow-no-gps.heic')
    const restoreRuntime = installNodeHeifRuntime()

    try {
      const [error, output] = await createHeifImageConversion().convertToJpeg(source)

      expect(error).toBeNull()
      expect(output).toBeInstanceOf(File)
      expect(output?.type).toBe('image/jpeg')
      expect(output?.name).toBe('libheif-rainbow-no-gps.jpg')
      const bytes = new Uint8Array(await output!.arrayBuffer())
      expect(jpegFrame(bytes)).toEqual({ width: 451, height: 461, sampling: [0x11, 0x11, 0x11] })
      expect(jpegGps(bytes)).toBeNull()
    } finally {
      restoreRuntime()
    }
  })

  it('preserves semantic GPS fields from a real HEIF fixture', async () => {
    const source = await fixture('libheif-rainbow-synthetic-gps.heic')
    const restoreRuntime = installNodeHeifRuntime()

    try {
      const [error, output] = await createHeifImageConversion().convertToJpeg(source)

      expect(error).toBeNull()
      expect(output).toBeInstanceOf(File)
      expect(jpegGps(new Uint8Array(await output!.arrayBuffer()))).toEqual(syntheticGps)
    } finally {
      restoreRuntime()
    }
  })
})
