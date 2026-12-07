import { err, ok, type Result } from '@/shared/result'
import { DomainError } from '@/shared/domain-error'
import type { ImageConversionPort } from '../../domain/repositories/image-conversion.port'

type SourceFormat = 'png' | 'webp'
type PngDensity = { x: number; y: number; unit: 0 | 1 }
type ImageProfile = { name: string; data: Uint8Array }
type SourceContainer = {
  format: SourceFormat
  width?: number
  height?: number
  density?: PngDensity
  expectedProfiles: ImageProfile[]
}
type MagickRuntime = typeof import('@imagemagick/magick-wasm')
type JpegFrame = { width: number; height: number; sampling: readonly number[] }
type EncodedJpeg = {
  width: number
  height: number
  profiles: ImageProfile[]
  bytes: Uint8Array<ArrayBuffer>
}

const textDecoder = new TextDecoder()
const pngSignature = [137, 80, 78, 71, 13, 10, 26, 10]
const pngSingletonChunks = new Set(['iCCP', 'sRGB', 'gAMA', 'cHRM', 'pHYs', 'eXIf'])
const defaultChromaticity = [31270, 32900, 64000, 33000, 30000, 60000, 15000, 6000]
const webpMetadataFlags = { ICCP: 0x20, EXIF: 0x08, 'XMP ': 0x04 } as const
const jpegFrameMarkers = new Set([0xc0, 0xc1, 0xc2, 0xc3, 0xc5, 0xc6, 0xc7, 0xc9, 0xca, 0xcb, 0xcd, 0xce, 0xcf])

const unsupported = () => new DomainError('DATASET_CONVERSION_UNSUPPORTED')
const decodeFailed = () => new DomainError('DATASET_CONVERSION_DECODE_FAILED')
const encodeFailed = () => new DomainError('DATASET_CONVERSION_ENCODE_FAILED')

let runtimePromise: Promise<MagickRuntime> | null = null
let conversionQueue: Promise<void> = Promise.resolve()

function enqueue<T>(operation: () => Promise<T>): Promise<T> {
  const result = conversionQueue.then(operation)
  conversionQueue = result.then(() => undefined, () => undefined)
  return result
}

function loadRuntime(): Promise<MagickRuntime> {
  if (!runtimePromise) {
    const loading = Promise.all([
      import('@imagemagick/magick-wasm'),
      import('@imagemagick/magick-wasm/magick.wasm?url'),
    ]).then(async ([magick, wasmAsset]) => {
      const wasmUrl = new URL(wasmAsset.default, import.meta.url)
      const response = await fetch(wasmUrl)
      if (!response.ok) throw new Error('Could not load ImageMagick WASM')
      await magick.initializeImageMagick(new Uint8Array(await response.arrayBuffer()))
      return magick
    })
    runtimePromise = loading
    void loading.catch(() => {
      if (runtimePromise === loading) runtimePromise = null
    })
  }
  return runtimePromise
}

function text(bytes: Uint8Array, start: number, length: number): string {
  return textDecoder.decode(bytes.subarray(start, start + length))
}

function viewOf(bytes: Uint8Array): DataView {
  return new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
}

const pngCrcTable = Uint32Array.from({ length: 256 }, (_, index) => {
  let value = index
  for (let bit = 0; bit < 8; bit += 1) value = (value & 1) === 1 ? (value >>> 1) ^ 0xedb88320 : value >>> 1
  return value >>> 0
})

const exifPrefix = new Uint8Array([69, 120, 105, 102, 0, 0])
const maxInflatedProfileSize = 16 * 1024 * 1024

function crc32(bytes: Uint8Array, start: number, end: number): number {
  let crc = 0xffffffff
  for (let offset = start; offset < end; offset += 1) crc = pngCrcTable[(crc ^ bytes[offset]!) & 0xff]! ^ (crc >>> 8)
  return (crc ^ 0xffffffff) >>> 0
}

async function inflateProfile(bytes: Uint8Array): Promise<Uint8Array> {
  if (typeof DecompressionStream === 'undefined') throw unsupported()

  const compressed = new Uint8Array(bytes.length)
  compressed.set(bytes)
  const reader = new Blob([compressed.buffer]).stream().pipeThrough(new DecompressionStream('deflate')).getReader()
  const chunks: Uint8Array[] = []
  let length = 0
  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      length += value.byteLength
      if (length > maxInflatedProfileSize) {
        await reader.cancel()
        throw unsupported()
      }
      chunks.push(value)
    }
  } finally {
    reader.releaseLock()
  }

  const output = new Uint8Array(length)
  let offset = 0
  for (const chunk of chunks) {
    output.set(chunk, offset)
    offset += chunk.length
  }
  return output
}

function validateIccProfile(data: Uint8Array): void {
  if (data.length < 128 || viewOf(data).getUint32(0) !== data.length || text(data, 36, 4) !== 'acsp') throw unsupported()
}

function exifProfile(data: Uint8Array): ImageProfile {
  const tiff = text(data, 0, 6) === 'Exif\0\0' ? data.subarray(6) : data
  if (tiff.length < 14) throw decodeFailed()
  const marker = text(tiff, 0, 2)
  if (marker !== 'II' && marker !== 'MM') throw decodeFailed()
  const view = viewOf(tiff)
  const littleEndian = marker === 'II'
  if (view.getUint16(2, littleEndian) !== 42) throw decodeFailed()
  const ifdOffset = view.getUint32(4, littleEndian)
  if (ifdOffset < 8 || ifdOffset + 2 > tiff.length) throw decodeFailed()
  const entryCount = view.getUint16(ifdOffset, littleEndian)
  if (ifdOffset + 2 + entryCount * 12 + 4 > tiff.length) throw decodeFailed()

  const normalized = new Uint8Array(exifPrefix.length + tiff.length)
  normalized.set(exifPrefix)
  normalized.set(tiff, exifPrefix.length)
  return { name: 'exif', data: normalized }
}

async function pngIccProfile(data: Uint8Array): Promise<ImageProfile> {
  const keywordEnd = data.indexOf(0)
  if (keywordEnd < 1 || keywordEnd > 79 || keywordEnd + 2 >= data.length || data[keywordEnd + 1] !== 0) throw decodeFailed()
  const profile = await inflateProfile(data.subarray(keywordEnd + 2))
  validateIccProfile(profile)
  return { name: 'icc', data: profile }
}

function pngXmp(data: Uint8Array): { recognized: boolean; data?: Uint8Array; compressed?: Uint8Array } {
  const keywordEnd = data.indexOf(0)
  if (keywordEnd < 0) return { recognized: false }
  if (text(data, 0, keywordEnd) !== 'XML:com.adobe.xmp') return { recognized: false }
  let offset = keywordEnd + 1
  if (offset + 2 > data.length) throw decodeFailed()
  const compressionFlag = data[offset++]!
  const compressionMethod = data[offset++]!
  if (compressionFlag > 1 || compressionMethod !== 0) throw decodeFailed()
  const languageEnd = data.indexOf(0, offset)
  if (languageEnd < 0) throw decodeFailed()
  const translatedEnd = data.indexOf(0, languageEnd + 1)
  if (translatedEnd < 0) throw decodeFailed()
  const content = data.subarray(translatedEnd + 1)
  if (content.length === 0) throw decodeFailed()
  return compressionFlag === 1 ? { recognized: true, compressed: content } : { recognized: true, data: new Uint8Array(content) }
}

async function readPngContainer(bytes: Uint8Array): Promise<SourceContainer> {
  if (bytes.length < pngSignature.length || pngSignature.some((value, index) => bytes[index] !== value)) {
    throw decodeFailed()
  }

  const view = viewOf(bytes)
  let offset = 8
  let chunkIndex = 0
  let width = 0
  let height = 0
  let bitDepth = 0
  let colorType = 0
  let gamma: number | null = null
  let chromaticity: readonly number[] | null = null
  let density: PngDensity | undefined
  let foundEnd = false
  const seen = new Set<string>()
  const expectedProfiles: ImageProfile[] = []

  while (offset < bytes.length) {
    if (offset + 12 > bytes.length) throw decodeFailed()
    const length = view.getUint32(offset)
    if (length > bytes.length - offset - 12) throw decodeFailed()
    const type = text(bytes, offset + 4, 4)
    const dataStart = offset + 8
    const dataEnd = dataStart + length
    const chunkEnd = dataEnd + 4
    if (crc32(bytes, offset + 4, dataEnd) !== view.getUint32(dataEnd)) throw decodeFailed()
    if (chunkIndex === 0 && (type !== 'IHDR' || length !== 13)) throw decodeFailed()
    if (type === 'IHDR') {
      if (chunkIndex !== 0) throw decodeFailed()
      width = view.getUint32(dataStart)
      height = view.getUint32(dataStart + 4)
      bitDepth = bytes[dataStart + 8]!
      colorType = bytes[dataStart + 9]!
      if (width === 0 || height === 0) throw decodeFailed()
    }

    if (pngSingletonChunks.has(type)) {
      if (seen.has(type)) throw decodeFailed()
      seen.add(type)
    }
    if (type === 'iCCP') {
      expectedProfiles.push(await pngIccProfile(bytes.subarray(dataStart, dataEnd)))
    }
    if (type === 'eXIf') expectedProfiles.push(exifProfile(bytes.subarray(dataStart, dataEnd)))
    if (type === 'iTXt') {
      const xmp = pngXmp(bytes.subarray(dataStart, dataEnd))
      if (xmp.recognized) {
        const data = xmp.data ?? await inflateProfile(xmp.compressed!)
        expectedProfiles.push({ name: 'xmp', data })
      }
    }
    if (type === 'sRGB') {
      if (length !== 1) throw decodeFailed()
    }
    if (type === 'gAMA') {
      if (length !== 4) throw decodeFailed()
      gamma = view.getUint32(dataStart)
    }
    if (type === 'cHRM') {
      if (length !== 32) throw decodeFailed()
      chromaticity = Array.from({ length: 8 }, (_, index) => view.getUint32(dataStart + index * 4))
    }
    if (type === 'pHYs') {
      if (length !== 9 || bytes[dataStart + 8]! > 1) throw decodeFailed()
      density = {
        x: view.getUint32(dataStart),
        y: view.getUint32(dataStart + 4),
        unit: bytes[dataStart + 8] as 0 | 1,
      }
      if (density.x === 0 || density.y === 0) throw decodeFailed()
    }

    if (type === 'acTL' || type === 'fcTL' || type === 'fdAT') throw unsupported()
    if (type === 'IEND') {
      if (length !== 0 || chunkEnd !== bytes.length) throw decodeFailed()
      foundEnd = true
      break
    }

    offset = chunkEnd
    chunkIndex += 1
  }

  if (!foundEnd) throw decodeFailed()
  if (bitDepth !== 8 || (colorType !== 2 && colorType !== 6)) throw unsupported()

  const hasNonDefaultColorMetadata = (gamma !== null && gamma !== 45455)
    || (chromaticity !== null && chromaticity.some((value, index) => value !== defaultChromaticity[index]))
  if (hasNonDefaultColorMetadata && !seen.has('iCCP') && !seen.has('sRGB')) throw unsupported()

  return { format: 'png', width, height, density, expectedProfiles }
}

function readWebpContainer(bytes: Uint8Array): SourceContainer {
  if (bytes.length < 12 || text(bytes, 0, 4) !== 'RIFF' || text(bytes, 8, 4) !== 'WEBP') throw decodeFailed()
  const view = viewOf(bytes)
  if (view.getUint32(4, true) !== bytes.length - 8) throw decodeFailed()

  let offset = 12
  let foundImageData = false
  let foundVp8x = false
  let vp8xFlags = 0
  const seenMetadata = new Set<string>()
  const expectedProfiles: ImageProfile[] = []
  while (offset < bytes.length) {
    if (offset + 8 > bytes.length) throw decodeFailed()
    const type = text(bytes, offset, 4)
    const length = view.getUint32(offset + 4, true)
    const dataStart = offset + 8
    const dataEnd = dataStart + length
    const next = dataEnd + (length % 2)
    if (dataEnd < dataStart || next > bytes.length) throw decodeFailed()

    if (type === 'VP8X') {
      if (foundVp8x || length !== 10) throw decodeFailed()
      foundVp8x = true
      vp8xFlags = bytes[dataStart]!
      if ((vp8xFlags & 0x02) !== 0) throw unsupported()
    }
    if (type === 'ANIM' || type === 'ANMF') throw unsupported()
    if (type === 'VP8 ' || type === 'VP8L') foundImageData = true
    if (type === 'ICCP' || type === 'EXIF' || type === 'XMP ') {
      if (seenMetadata.has(type) || !foundVp8x) throw decodeFailed()
      seenMetadata.add(type)
      const flag = webpMetadataFlags[type]
      if ((vp8xFlags & flag) === 0) throw decodeFailed()

      const data = bytes.subarray(dataStart, dataEnd)
      if (type === 'ICCP') {
        validateIccProfile(data)
        expectedProfiles.push({ name: 'icc', data: new Uint8Array(data) })
      } else if (type === 'EXIF') {
        expectedProfiles.push(exifProfile(data))
      } else {
        if (data.length === 0) throw decodeFailed()
        expectedProfiles.push({ name: 'xmp', data: new Uint8Array(data) })
      }
    }
    offset = next
  }
  if (offset !== bytes.length || !foundImageData) throw decodeFailed()
  for (const [type, flag] of Object.entries(webpMetadataFlags)) {
    const declared = (vp8xFlags & flag) !== 0
    if (declared !== seenMetadata.has(type)) throw decodeFailed()
  }
  return { format: 'webp', expectedProfiles }
}

async function inspectContainer(fileName: string, bytes: Uint8Array): Promise<SourceContainer> {
  const lowerName = fileName.toLowerCase()
  if (lowerName.endsWith('.png')) return readPngContainer(bytes)
  if (lowerName.endsWith('.webp')) {
    if (bytes.length >= 8 && text(bytes, 0, 4) === '\x89PNG') throw unsupported()
    return readWebpContainer(bytes)
  }
  throw unsupported()
}

function copyProfiles(image: { profileNames: readonly string[]; getProfile: (name: string) => { data: Uint8Array } | null }): ImageProfile[] {
  return image.profileNames.map((name) => {
    const profile = image.getProfile(name)
    if (!profile) throw unsupported()
    return { name, data: new Uint8Array(profile.data) }
  })
}

function equalBytes(left: Uint8Array, right: Uint8Array): boolean {
  return left.length === right.length && left.every((value, index) => value === right[index])
}

function assertProfilesMatch(expected: readonly ImageProfile[], actual: readonly ImageProfile[]): void {
  for (const expectedProfile of expected) {
    const actualProfile = actual.find((profile) => profile.name.toLowerCase() === expectedProfile.name.toLowerCase())
    if (!actualProfile || !equalBytes(actualProfile.data, expectedProfile.data)) throw unsupported()
  }
}

function validateXmp(profile: ImageProfile, width: number, height: number, format: SourceFormat): void {
  if (profile.name.toLowerCase() !== 'xmp') return
  const xmp = textDecoder.decode(profile.data)
  if (/\bimage\/(?:png|webp)\b/i.test(xmp)) throw unsupported()

  const dimensions = /(?:ImageWidth|PixelXDimension)\s*[=>]\s*["']?(\d+)|(?:ImageLength|PixelYDimension)\s*[=>]\s*["']?(\d+)/gi
  for (const match of xmp.matchAll(dimensions)) {
    const value = Number(match[1] ?? match[2])
    const expected = match[1] ? width : height
    if (value !== expected) throw unsupported()
  }

  const sourceFormat = format === 'png' ? /\bPNG\b/i : /\bWEBP\b/i
  if (/<(?:[\w.-]+:)?(?:format|MimeType)\b[^>]*>\s*(?:image\/)?(?:png|webp)\s*</i.test(xmp) || sourceFormat.test(xmp) && /<(?:[\w.-]+:)?(?:format|MimeType)\b/i.test(xmp)) {
    throw unsupported()
  }
}

function setDensity(
  image: { density: unknown },
  density: PngDensity | undefined,
  runtime: MagickRuntime,
): void {
  if (!density) return
  const unit = density.unit === 1 ? runtime.DensityUnit.PixelsPerInch : runtime.DensityUnit.Undefined
  const x = density.unit === 1 ? density.x * 0.0254 : density.x
  const y = density.unit === 1 ? density.y * 0.0254 : density.y
  image.density = new runtime.Density(x, y, unit)
}

function parseJpegFrame(bytes: Uint8Array): JpegFrame | null {
  if (bytes.length < 4 || bytes[0] !== 0xff || bytes[1] !== 0xd8 || bytes.at(-2) !== 0xff || bytes.at(-1) !== 0xd9) return null
  const view = viewOf(bytes)
  let offset = 2

  while (offset + 4 <= bytes.length) {
    if (bytes[offset] !== 0xff) return null
    while (bytes[offset] === 0xff) offset += 1
    const marker = bytes[offset++]!
    if (marker === 0xd9 || marker === 0xda) return null
    if (marker === 0x01 || (marker >= 0xd0 && marker <= 0xd8)) continue
    if (offset + 2 > bytes.length) return null
    const length = view.getUint16(offset)
    if (length < 2 || offset + length > bytes.length) return null
    if (jpegFrameMarkers.has(marker)) {
      const dataStart = offset + 2
      if (length < 8) return null
      const width = view.getUint16(dataStart + 3)
      const height = view.getUint16(dataStart + 1)
      const componentCount = bytes[dataStart + 5]!
      if (componentCount !== 3 || length < 8 + componentCount * 3) return null
      const sampling = Array.from({ length: componentCount }, (_, index) => bytes[dataStart + 7 + index * 3]!)
      return { width, height, sampling }
    }
    offset += length
  }
  return null
}

function createFileName(fileName: string): string {
  return fileName.replace(/\.(?:png|webp)$/i, '.jpg')
}

function encodeJpeg(bytes: Uint8Array, source: SourceContainer, runtime: MagickRuntime): EncodedJpeg {
  const settings = new runtime.MagickReadSettings({ syncImageWithExifProfile: true })
  return runtime.ImageMagick.read(bytes, settings, (image) => {
    const expectedFormat = source.format === 'png' ? runtime.MagickFormat.Png : runtime.MagickFormat.WebP
    if (image.format !== expectedFormat || image.depth !== 8 || (image.colorSpace !== runtime.ColorSpace.RGB && image.colorSpace !== runtime.ColorSpace.sRGB)) {
      throw unsupported()
    }
    if ((source.width !== undefined && image.width !== source.width) || (source.height !== undefined && image.height !== source.height)) {
      throw decodeFailed()
    }
    if (!image.isOpaque) throw unsupported()

    const profiles = copyProfiles(image)
    assertProfilesMatch(source.expectedProfiles, profiles)
    const icc = image.getColorProfile()
    if (icc && icc.colorSpace !== runtime.ColorSpace.RGB && icc.colorSpace !== runtime.ColorSpace.sRGB) throw unsupported()
    for (const profile of profiles) validateXmp(profile, image.width, image.height, source.format)
    for (const profile of profiles) image.setProfile(profile.name, profile.data)
    setDensity(image, source.density, runtime)

    const width = image.width
    const height = image.height
    image.quality = 100
    image.settings.colorType = runtime.ColorType.TrueColor
    image.settings.setDefine(runtime.MagickFormat.Jpeg, 'sampling-factor', '1x1,1x1,1x1')
    try {
      // Copy the WASM-backed output before ImageMagick disposes the image.
      const output = image.write(runtime.MagickFormat.Jpeg, (encoded) => new Uint8Array(encoded))
      return { width, height, profiles, bytes: output }
    } catch {
      throw encodeFailed()
    }
  })
}

function validateJpeg(encoded: EncodedJpeg, source: SourceContainer, runtime: MagickRuntime): void {
  const frame = parseJpegFrame(encoded.bytes)
  if (!frame || frame.width !== encoded.width || frame.height !== encoded.height || frame.sampling.some((sampling) => sampling !== 0x11)) {
    throw encodeFailed()
  }

  const settings = new runtime.MagickReadSettings({ syncImageWithExifProfile: false })
  runtime.ImageMagick.read(encoded.bytes, settings, (image) => {
    if (image.format !== runtime.MagickFormat.Jpeg || image.width !== encoded.width || image.height !== encoded.height) {
      throw encodeFailed()
    }
    const outputProfiles = copyProfiles(image)
    assertProfilesMatch(source.expectedProfiles, outputProfiles)
    for (const inputProfile of encoded.profiles) {
      const outputProfile = outputProfiles.find((profile) => profile.name === inputProfile.name)
      if (!outputProfile || !equalBytes(outputProfile.data, inputProfile.data)) throw unsupported()
    }
  })
}

async function convert(file: File): Promise<Result<File>> {
  let bytes: Uint8Array
  let source: SourceContainer
  try {
    bytes = new Uint8Array(await file.arrayBuffer())
    source = await inspectContainer(file.name, bytes)
  } catch (error) {
    return err(error instanceof DomainError ? error : decodeFailed())
  }

  return enqueue<Result<File>>(async () => {
    let runtime: MagickRuntime
    try {
      runtime = await loadRuntime()
    } catch {
      return err(new DomainError('DATASET_CONVERSION_FAILED'))
    }

    let encoded: EncodedJpeg
    try {
      encoded = encodeJpeg(bytes, source, runtime)
    } catch (error) {
      return err(error instanceof DomainError ? error : decodeFailed())
    }

    try {
      validateJpeg(encoded, source, runtime)
    } catch (error) {
      return err(error instanceof DomainError ? error : encodeFailed())
    }

    return ok(new File([encoded.bytes.buffer], createFileName(file.name), {
      type: 'image/jpeg',
      lastModified: file.lastModified,
    }))
  }).catch(() => err(new DomainError('DATASET_CONVERSION_FAILED')))
}

export function createBrowserImageConversion(): ImageConversionPort {
  return { convertToJpeg: convert }
}
