// @vitest-environment node
import { File } from 'node:buffer'
import { createRequire } from 'node:module'
import { readFile } from 'node:fs/promises'
import { inflateSync } from 'node:zlib'
import { ImageMagick } from '@imagemagick/magick-wasm'
import { afterAll, beforeAll, describe, expect, it, vi } from 'vitest'
import { DomainError } from '@/shared/domain-error'
import { createBrowserImageConversion } from './browser-image-conversion.adapter'
import {
  exifFromPng,
  exifFromWebp,
  parseGpsIfd,
  syntheticGps,
  withPngGpsExif,
  withWebpGpsExif,
} from './fixtures/gps-fixtures'

globalThis.File = File

const fixtureUrl = (name: string) => new URL(`./fixtures/${name}`, import.meta.url)
const magickWasmPath = createRequire(import.meta.url).resolve('@imagemagick/magick-wasm/magick.wasm')

beforeAll(async () => {
  const wasmBytes = await readFile(magickWasmPath)
  vi.stubGlobal('fetch', async (input: RequestInfo | URL) => {
    const url = input instanceof Request ? new URL(input.url) : new URL(input instanceof URL ? input.href : input)
    if (url.protocol === 'file:' && decodeURIComponent(url.pathname).endsWith('/dist/x86/magick.wasm')) {
      return new Response(wasmBytes, { headers: { 'Content-Type': 'application/wasm' } })
    }
    throw new Error(`Unexpected fetch in browser image conversion spec: ${url.href}`)
  })
})

afterAll(() => vi.unstubAllGlobals())

async function fixture(name: string, fileName = name, type = fileName.endsWith('.webp') ? 'image/webp' : 'image/png'): Promise<File> {
  return new File([await readFile(fixtureUrl(name))], fileName, { type })
}

async function bytesOf(file: File): Promise<Uint8Array> {
  return new Uint8Array(await file.arrayBuffer())
}

type PngChunk = { type: string; data: Uint8Array }
type PngChunkLocation = { type: string; start: number; dataStart: number; dataEnd: number; crcOffset: number; end: number }

function pngChunkLocations(bytes: Uint8Array): PngChunkLocation[] {
  const locations: PngChunkLocation[] = []
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  let offset = 8
  while (offset + 12 <= bytes.length) {
    const length = view.getUint32(offset)
    const dataStart = offset + 8
    const dataEnd = dataStart + length
    const crcOffset = dataEnd
    const end = crcOffset + 4
    if (end > bytes.length) throw new Error('Invalid PNG chunk bounds')
    const type = new TextDecoder().decode(bytes.subarray(offset + 4, offset + 8))
    locations.push({ type, start: offset, dataStart, dataEnd, crcOffset, end })
    offset = end
    if (type === 'IEND') break
  }
  return locations
}

function pngCrc32(bytes: Uint8Array): number {
  let crc = 0xffffffff
  for (const byte of bytes) {
    crc ^= byte
    for (let bit = 0; bit < 8; bit += 1) crc = (crc >>> 1) ^ ((crc & 1) ? 0xedb88320 : 0)
  }
  return (crc ^ 0xffffffff) >>> 0
}

function pngChunkCrcIsValid(bytes: Uint8Array, location: PngChunkLocation): boolean {
  const expected = pngCrc32(bytes.subarray(location.start + 4, location.dataEnd))
  return new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength).getUint32(location.crcOffset) === expected
}

function flipPngChunkCrc(bytes: Uint8Array, type: string): { bytes: Uint8Array; flippedOffset: number } {
  const location = pngChunkLocations(bytes).find((chunk) => chunk.type === type)
  if (!location) throw new Error(`Missing PNG chunk: ${type}`)
  const corrupted = new Uint8Array(bytes)
  corrupted[location.crcOffset] = corrupted[location.crcOffset]! ^ 1
  return { bytes: corrupted, flippedOffset: location.crcOffset }
}

function replacePngChunkData(bytes: Uint8Array, type: string, data: Uint8Array): Uint8Array {
  const location = pngChunkLocations(bytes).find((chunk) => chunk.type === type)
  if (!location) throw new Error(`Missing PNG chunk: ${type}`)

  const replacement = new Uint8Array(12 + data.length)
  const view = new DataView(replacement.buffer)
  view.setUint32(0, data.length)
  replacement.set(bytes.subarray(location.start + 4, location.start + 8), 4)
  replacement.set(data, 8)
  view.setUint32(8 + data.length, pngCrc32(replacement.subarray(4, 8 + data.length)))

  const output = new Uint8Array(bytes.length - (location.end - location.start) + replacement.length)
  output.set(bytes.subarray(0, location.start))
  output.set(replacement, location.start)
  output.set(bytes.subarray(location.end), location.start + replacement.length)
  return output
}

function pngChunks(bytes: Uint8Array): PngChunk[] {
  const chunks: PngChunk[] = []
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  let offset = 8
  while (offset + 12 <= bytes.length) {
    const length = view.getUint32(offset)
    const type = new TextDecoder().decode(bytes.subarray(offset + 4, offset + 8))
    const end = offset + 12 + length
    if (end > bytes.length) throw new Error(`Invalid PNG chunk: ${type}`)
    chunks.push({ type, data: bytes.subarray(offset + 8, offset + 8 + length) })
    offset = end
    if (type === 'IEND') break
  }
  return chunks
}

function webpChunks(bytes: Uint8Array): PngChunk[] {
  const chunks: PngChunk[] = []
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  let offset = 12
  while (offset + 8 <= bytes.length) {
    const type = new TextDecoder().decode(bytes.subarray(offset, offset + 4))
    const length = view.getUint32(offset + 4, true)
    const end = offset + 8 + length
    if (end > bytes.length) throw new Error(`Invalid WebP chunk: ${type}`)
    chunks.push({ type, data: bytes.subarray(offset + 8, end) })
    offset = end + (length % 2)
  }
  return chunks
}

function pngIcc(bytes: Uint8Array): Uint8Array | null {
  const profileChunk = pngChunks(bytes).find((chunk) => chunk.type === 'iCCP')
  if (!profileChunk) return null
  const separator = profileChunk.data.indexOf(0)
  if (separator < 0 || profileChunk.data[separator + 1] !== 0) throw new Error('Invalid PNG ICC profile')
  return inflateSync(profileChunk.data.subarray(separator + 2))
}

function webpIcc(bytes: Uint8Array): Uint8Array | null {
  return webpChunks(bytes).find((chunk) => chunk.type === 'ICCP')?.data ?? null
}

type ExifValues = Map<number, string | number | readonly number[]>

function parseExif(tiffOrExif: Uint8Array): ExifValues {
  const offset = tiffOrExif.length >= 6 && new TextDecoder().decode(tiffOrExif.subarray(0, 6)) === 'Exif\0\0' ? 6 : 0
  const bytes = tiffOrExif.subarray(offset)
  const marker = new TextDecoder().decode(bytes.subarray(0, 2))
  if (marker !== 'II' && marker !== 'MM') throw new Error('Invalid EXIF byte order')
  const littleEndian = marker === 'II'
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  const u16 = (at: number) => view.getUint16(at, littleEndian)
  const u32 = (at: number) => view.getUint32(at, littleEndian)
  if (u16(2) !== 42) throw new Error('Invalid TIFF signature')

  const readIfd = (ifdOffset: number): Map<number, { type: number; count: number; valueOffset: number; inlineOffset: number }> => {
    const result = new Map<number, { type: number; count: number; valueOffset: number; inlineOffset: number }>()
    const count = u16(ifdOffset)
    for (let index = 0; index < count; index += 1) {
      const entry = ifdOffset + 2 + index * 12
      result.set(u16(entry), { type: u16(entry + 2), count: u32(entry + 4), valueOffset: u32(entry + 8), inlineOffset: entry + 8 })
    }
    return result
  }

  const typeSize: Record<number, number> = { 1: 1, 2: 1, 3: 2, 4: 4, 5: 8, 7: 1 }
  const readValue = (entry: { type: number; count: number; valueOffset: number; inlineOffset: number }): string | number | readonly number[] => {
    const size = typeSize[entry.type]
    if (size === undefined) throw new Error(`Unsupported EXIF field type: ${entry.type}`)
    const length = size * entry.count
    const at = length <= 4 ? entry.inlineOffset : entry.valueOffset
    if (entry.type === 2) return new TextDecoder().decode(bytes.subarray(at, at + entry.count)).replace(/\0+$/, '')
    if (entry.type === 3) return entry.count === 1 ? u16(at) : Array.from({ length: entry.count }, (_, index) => u16(at + index * 2))
    if (entry.type === 4) return u32(at)
    if (entry.type === 5) {
      const values = Array.from({ length: entry.count }, (_, index) => {
        const numerator = u32(at + index * 8)
        const denominator = u32(at + index * 8 + 4)
        return denominator === 0 ? Number.NaN : numerator / denominator
      })
      return entry.count === 1 ? values[0]! : values
    }
    return Number.NaN
  }

  const primary = readIfd(u32(4))
  const nestedOffset = primary.get(0x8769)
  const nested = nestedOffset ? readIfd(readValue(nestedOffset) as number) : new Map()
  const values: ExifValues = new Map()
  for (const tag of [0x010f, 0x0110, 0x0112]) {
    const entry = primary.get(tag)
    if (entry) values.set(tag, readValue(entry) as string | number | readonly number[])
  }
  for (const tag of [0x920a, 0xa002, 0xa003, 0xa405, 0xa432, 0xa434]) {
    const entry = nested.get(tag)
    if (entry) values.set(tag, readValue(entry) as string | number | readonly number[])
  }
  return values
}

function pngExif(bytes: Uint8Array): ExifValues | null {
  const chunk = pngChunks(bytes).find((item) => item.type === 'eXIf')
  return chunk ? parseExif(chunk.data) : null
}

function webpExif(bytes: Uint8Array): ExifValues | null {
  const chunk = webpChunks(bytes).find((item) => item.type === 'EXIF')
  return chunk ? parseExif(chunk.data) : null
}

function jpegSegments(bytes: Uint8Array): PngChunk[] {
  if (bytes[0] !== 0xff || bytes[1] !== 0xd8) throw new Error('Invalid JPEG signature')
  const segments: PngChunk[] = []
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  let offset = 2
  while (offset + 4 <= bytes.length) {
    if (bytes[offset] !== 0xff) throw new Error('Invalid JPEG marker')
    while (bytes[offset] === 0xff) offset += 1
    const marker = bytes[offset++]!
    if (marker === 0xd9 || marker === 0xda) break
    if (marker === 0x01 || (marker >= 0xd0 && marker <= 0xd8)) continue
    const length = view.getUint16(offset)
    if (length < 2 || offset + length > bytes.length) throw new Error('Invalid JPEG segment length')
    segments.push({ type: marker.toString(16), data: bytes.subarray(offset + 2, offset + length) })
    offset += length
  }
  return segments
}

function jpegFrame(bytes: Uint8Array): { width: number; height: number; sampling: readonly number[] } {
  const frame = jpegSegments(bytes).find((segment) => [0xc0, 0xc1, 0xc2, 0xc3, 0xc5, 0xc6, 0xc7, 0xc9, 0xca, 0xcb, 0xcd, 0xce, 0xcf].includes(Number.parseInt(segment.type, 16)))
  if (!frame) throw new Error('JPEG frame header missing')
  const view = new DataView(frame.data.buffer, frame.data.byteOffset, frame.data.byteLength)
  const count = frame.data[5]!
  const sampling = Array.from({ length: count }, (_, index) => frame.data[7 + index * 3]!)
  return { height: view.getUint16(1), width: view.getUint16(3), sampling }
}

function jpegIcc(bytes: Uint8Array): Uint8Array | null {
  const parts = jpegSegments(bytes)
    .filter((segment) => Number.parseInt(segment.type, 16) === 0xe2 && new TextDecoder().decode(segment.data.subarray(0, 12)) === 'ICC_PROFILE\0')
    .map((segment) => ({ sequence: segment.data[12]!, count: segment.data[13]!, data: segment.data.subarray(14) }))
    .sort((left, right) => left.sequence - right.sequence)
  if (parts.length === 0) return null
  if (parts.some((part, index) => part.sequence !== index + 1 || part.count !== parts.length)) throw new Error('Invalid JPEG ICC sequence')
  return Buffer.concat(parts.map((part) => Buffer.from(part.data)))
}

function jpegExif(bytes: Uint8Array): ExifValues | null {
  const segment = jpegSegments(bytes).find((item) => Number.parseInt(item.type, 16) === 0xe1 && new TextDecoder().decode(item.data.subarray(0, 6)) === 'Exif\0\0')
  return segment ? parseExif(segment.data) : null
}

function jpegGps(bytes: Uint8Array): Record<string, unknown> | null {
  const segment = jpegSegments(bytes).find((item) => Number.parseInt(item.type, 16) === 0xe1 && new TextDecoder().decode(item.data.subarray(0, 6)) === 'Exif\0\0')
  return segment ? parseGpsIfd(segment.data) : null
}

function expectExifMatches(actual: ExifValues | null, expected: ExifValues | null): void {
  expect(actual).not.toBeNull()
  expect(expected).not.toBeNull()
  for (const tag of [0x010f, 0x0110, 0x0112, 0x920a, 0xa002, 0xa003, 0xa405, 0xa432, 0xa434]) {
    expect(actual?.get(tag)).toEqual(expected?.get(tag))
  }
}

function expectJpeg444(bytes: Uint8Array, width: number, height: number): void {
  const frame = jpegFrame(bytes)
  expect(frame.width).toBe(width)
  expect(frame.height).toBe(height)
  expect(frame.sampling).toEqual([0x11, 0x11, 0x11])
}

async function converted(file: File): Promise<File> {
  const [error, output] = await createBrowserImageConversion().convertToJpeg(file)
  expect(error).toBeNull()
  expect(output).toBeInstanceOf(File)
  expect(output?.type).toBe('image/jpeg')
  expect(output?.name.toLowerCase().endsWith('.jpg')).toBe(true)
  return output!
}

function decodeRgbPixels(bytes: Uint8Array): { width: number; height: number; rgb: Uint8Array } {
  return ImageMagick.read(bytes, (image) => {
    const rgb = image.getPixels((pixels) => pixels.toByteArray(0, 0, image.width, image.height, 'RGB'))
    if (!rgb) throw new Error('ImageMagick could not export RGB pixels')
    return { width: image.width, height: image.height, rgb }
  })
}

function expectColorSamplingUnchanged(sourceBytes: Uint8Array, outputBytes: Uint8Array): void {
  const source = decodeRgbPixels(sourceBytes)
  const output = decodeRgbPixels(outputBytes)
  expect([output.width, output.height]).toEqual([source.width, source.height])
  expect([output.width, output.height]).toEqual([12, 8])

  for (const [x, y, color] of [
    [2, 2, [220, 24, 32]],
    [9, 2, [20, 190, 48]],
    [2, 6, [24, 48, 220]],
    [9, 6, [128, 128, 128]],
  ] as const) {
    const index = (y * source.width + x) * 3
    for (let channel = 0; channel < 3; channel += 1) {
      expect(Math.abs(source.rgb[index + channel]! - color[channel]!)).toBeLessThanOrEqual(2)
      expect(Math.abs(output.rgb[index + channel]! - source.rgb[index + channel]!)).toBeLessThanOrEqual(24)
    }
  }
}

async function rejected(file: File): Promise<void> {
  const [error, output] = await createBrowserImageConversion().convertToJpeg(file)
  expect(error).toBeInstanceOf(DomainError)
  expect(output).toBeNull()
}

describe('browser image conversion', () => {
  it('converts a real RGB PNG to 4:4:4 JPEG without rotating Orientation 6 pixels', async () => {
    const source = await fixture('metadata.png')
    const output = await converted(source)
    const sourceBytes = await bytesOf(source)
    const outputBytes = await bytesOf(output)

    expectJpeg444(outputBytes, 12, 8)
    expectExifMatches(jpegExif(outputBytes), pngExif(sourceBytes))
    expect(jpegExif(outputBytes)?.get(0x010f)).toBe('Fixture Camera Co.')
    expect(jpegExif(outputBytes)?.get(0x0110)).toBe('Model X7')
    expect(jpegExif(outputBytes)?.get(0x0112)).toBe(6)
    expect(jpegExif(outputBytes)?.get(0xa434)).toBe('Fixture 24-70mm Lens')
    expect(jpegExif(outputBytes)?.get(0xa432)).toEqual([24, 70, 2.8, 4])
    expect(jpegExif(outputBytes)?.get(0x920a)).toBe(50)
    expect(jpegExif(outputBytes)?.get(0xa405)).toBe(75)
    expect(jpegExif(outputBytes)?.get(0xa002)).toBe(12)
    expect(jpegExif(outputBytes)?.get(0xa003)).toBe(8)
    expect(jpegIcc(outputBytes)).toEqual(pngIcc(sourceBytes))
    expect(pngIcc(sourceBytes)?.byteLength).toBe(588)
    expectColorSamplingUnchanged(sourceBytes, outputBytes)
  })

  it('converts a real lossless RGB WebP and keeps its camera metadata and ICC profile', async () => {
    const source = await fixture('metadata.webp')
    const output = await converted(source)
    const sourceBytes = await bytesOf(source)
    const outputBytes = await bytesOf(output)

    expectJpeg444(outputBytes, 12, 8)
    expectExifMatches(jpegExif(outputBytes), webpExif(sourceBytes))
    expect(jpegExif(outputBytes)?.get(0x0112)).toBe(6)
    expect(Array.from(jpegIcc(outputBytes)!)).toEqual(Array.from(webpIcc(sourceBytes)!))
    expectColorSamplingUnchanged(sourceBytes, outputBytes)
  })

  it('preserves non-personal GPS IFD values from PNG in the JPEG output', async () => {
    const input = withPngGpsExif(await bytesOf(await fixture('metadata.png')))
    const sourceGps = parseGpsIfd(exifFromPng(input)!)
    expect(sourceGps).toEqual(syntheticGps)

    const output = await converted(new File([input], 'synthetic-gps.png', { type: 'image/png' }))
    const outputGps = jpegGps(await bytesOf(output))
    expect(outputGps).toEqual(syntheticGps)
    expect(outputGps?.latitudeRef).toBe('N')
    expect(outputGps?.latitude).toEqual([[12, 1], [34, 1], [56, 1]])
    expect(outputGps?.longitudeRef).toBe('W')
    expect(outputGps?.longitude).toEqual([[98, 1], [7, 1], [5, 1]])
    expect(outputGps?.altitude).toEqual([123, 2])
    expect(outputGps?.timestamp).toEqual([[14, 1], [25, 1], [30, 1]])
    expect(outputGps?.datum).toBe('WGS-84')
  })

  it('preserves non-personal GPS IFD values from WebP in the JPEG output', async () => {
    const input = withWebpGpsExif(await bytesOf(await fixture('metadata.webp')))
    const sourceGps = parseGpsIfd(exifFromWebp(input)!)
    expect(sourceGps).toEqual(syntheticGps)

    const output = await converted(new File([input], 'synthetic-gps.webp', { type: 'image/webp' }))
    const outputGps = jpegGps(await bytesOf(output))
    expect(outputGps).toEqual(syntheticGps)
    expect(outputGps?.latitudeRef).toBe('N')
    expect(outputGps?.longitudeRef).toBe('W')
    expect(outputGps?.altitude).toEqual([123, 2])
    expect(outputGps?.timestamp).toEqual([[14, 1], [25, 1], [30, 1]])
    expect(outputGps?.datum).toBe('WGS-84')
  })

  it.each([
    ['metadata.png', 'gps-absent.png'],
    ['metadata.webp', 'gps-absent.webp'],
  ])('does not add GPS to a source without GPS (%s)', async (fixtureName, fileName) => {
    const source = await fixture(fixtureName, fileName)
    const sourceBytes = await bytesOf(source)
    const sourceExif = fixtureName.endsWith('.webp') ? exifFromWebp(sourceBytes) : exifFromPng(sourceBytes)
    expect(parseGpsIfd(sourceExif!)).toBeNull()

    const output = await converted(source)
    expect(jpegGps(await bytesOf(output))).toBeNull()
  })

  it('converts an RGB PNG with only gray-valued pixels to 4:4:4 JPEG', async () => {
    const source = await fixture('rgb-gray.png')
    const sourceBytes = await bytesOf(source)
    expect(sourceBytes[25]).toBe(2)

    const sourcePixels = decodeRgbPixels(sourceBytes)
    expect([sourcePixels.width, sourcePixels.height]).toEqual([4, 2])
    for (let index = 0; index < sourcePixels.rgb.length; index += 3) {
      expect(sourcePixels.rgb[index]).toBe(sourcePixels.rgb[index + 1])
      expect(sourcePixels.rgb[index + 1]).toBe(sourcePixels.rgb[index + 2])
    }

    const output = await converted(source)
    const outputBytes = await bytesOf(output)
    expectJpeg444(outputBytes, 4, 2)
    const outputPixels = decodeRgbPixels(outputBytes)
    expect([outputPixels.width, outputPixels.height]).toEqual([4, 2])
  })

  it('accepts an alpha channel when every source pixel is opaque', async () => {
    const output = await converted(await fixture('opaque-alpha.png'))
    expectJpeg444(await bytesOf(output), 12, 8)
  })

  it.each([
    ['partial-alpha.png', 'partial-alpha.png'],
    ['animated.png', 'animated.png'],
    ['animated.webp', 'animated.webp'],
    ['high-depth-rgb.png', 'high-depth-rgb.png'],
    ['gamma-chromaticity.png', 'gamma-chromaticity.png'],
    ['truncated.png', 'truncated.png'],
    ['empty.png', 'empty.png'],
    ['metadata.png', 'fake.webp'],
  ])('rejects unsupported or invalid input %s', async (sourceName, suppliedName) => {
    await rejected(await fixture(sourceName, suppliedName))
  })

  it.each(['iCCP', 'eXIf'])('rejects a PNG with a corrupted %s CRC instead of dropping the metadata', async (type) => {
    const original = await bytesOf(await fixture('metadata.png'))
    const target = pngChunkLocations(original).find((chunk) => chunk.type === type)
    expect(target).toBeDefined()
    expect(pngChunkCrcIsValid(original, target!)).toBe(true)

    const mutation = flipPngChunkCrc(original, type)
    const changedOffsets = Array.from(mutation.bytes, (value, index) => value === original[index] ? -1 : index).filter((index) => index >= 0)
    expect(changedOffsets).toEqual([mutation.flippedOffset])
    await rejected(new File([mutation.bytes], `corrupt-${type}.png`, { type: 'image/png' }))
  })

  it('rejects an empty EXIF payload even when the PNG chunk CRC is valid', async () => {
    const original = await bytesOf(await fixture('metadata.png'))
    const malformed = replacePngChunkData(original, 'eXIf', new Uint8Array())
    const exif = pngChunkLocations(malformed).find((chunk) => chunk.type === 'eXIf')
    expect(exif).toBeDefined()
    expect(malformed.subarray(exif!.dataStart, exif!.dataEnd)).toHaveLength(0)
    expect(pngChunkCrcIsValid(malformed, exif!)).toBe(true)
    await rejected(new File([malformed], 'empty-exif.png', { type: 'image/png' }))
  })

  it('recovers after a failed conversion and preserves separate metadata across concurrent calls', async () => {
    await rejected(await fixture('truncated.png'))

    const sources = await Promise.all([fixture('metadata.png'), fixture('alternate-metadata.webp')])
    const settled = await Promise.allSettled(sources.map((source) => converted(source)))
    const rejectedResult = settled.find((result) => result.status === 'rejected')
    if (rejectedResult?.status === 'rejected') throw rejectedResult.reason
    const [firstResult, secondResult] = settled
    if (firstResult.status !== 'fulfilled' || secondResult.status !== 'fulfilled') throw new Error('Concurrent conversions did not complete')
    const first = firstResult.value
    const second = secondResult.value
    const firstBytes = await bytesOf(first)
    const secondBytes = await bytesOf(second)
    const firstExif = jpegExif(firstBytes)
    const secondExif = jpegExif(secondBytes)

    expectJpeg444(firstBytes, 12, 8)
    expectJpeg444(secondBytes, 10, 6)
    expect(firstExif?.get(0x010f)).toBe('Fixture Camera Co.')
    expect(firstExif?.get(0x0110)).toBe('Model X7')
    expect(firstExif?.get(0x0112)).toBe(6)
    expect(secondExif?.get(0x010f)).toBe('Parallel Camera Co.')
    expect(secondExif?.get(0x0110)).toBe('Parallel Model W9')
    expect(secondExif?.get(0x0112)).toBe(1)
    expect(secondExif?.get(0x920a)).toBe(35)
  })
})
