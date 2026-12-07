import type { Converter, ImageInfo, RepresentationInfo } from '@heif-convert/core'
import { err, ok } from '@/shared/result'
import { DomainError } from '@/shared/domain-error'
import type { ImageConversionPort } from '../../domain/repositories/image-conversion.port'

type HeifRuntime = typeof import('@heif-convert/core')
type JpegFrame = { width: number; height: number; sampling: number[] }

const supportedKinds = new Set<RepresentationInfo['kind']>(['sdr', 'pq', 'hlg', 'gain-map'])
const metadataFailureCodes = new Set(['METADATA_INVALID', 'METADATA_PRESERVATION_FAILED'])
const unsupportedCodes = new Set([
  'UNSUPPORTED_CODEC',
  'UNSUPPORTED_BIT_DEPTH',
  'UNSUPPORTED_CONTAINER',
  'UNSUPPORTED_DERIVED_IMAGE',
  'UNSUPPORTED_ESSENTIAL_PROPERTY',
  'COLOR_PROFILE_REQUIRED',
  'COLOR_PROFILE_UNSUPPORTED',
  'COLOR_METADATA_CONFLICT',
  'GAIN_MAP_UNSUPPORTED',
  'LOG_UNSUPPORTED',
])

function errorCode(error: unknown): string | undefined {
  if (typeof error !== 'object' || error === null || !('code' in error)) return undefined
  return typeof error.code === 'string' ? error.code : undefined
}

function conversionError(error: unknown): DomainError {
  const code = errorCode(error)
  if (metadataFailureCodes.has(code ?? '')) return new DomainError('DATASET_CONVERSION_METADATA_FAILED')
  if (code === 'INPUT_TOO_LARGE' || code === 'IMAGE_TOO_LARGE' || code === 'MEMORY_BUDGET_EXCEEDED') {
    return new DomainError('DATASET_CONVERSION_RESOURCE_LIMIT')
  }
  if (unsupportedCodes.has(code ?? '')) return new DomainError('DATASET_CONVERSION_UNSUPPORTED')
  if (code === 'DECODE_FAILED' || code === 'CORRUPT_CONTAINER' || code === 'INVALID_INPUT') {
    return new DomainError('DATASET_CONVERSION_DECODE_FAILED')
  }
  if (code === 'ENCODE_FAILED') return new DomainError('DATASET_CONVERSION_ENCODE_FAILED')
  if (code === 'ASSET_LOAD_FAILED' || code === 'WASM_INIT_FAILED' || code === 'WORKER_UNAVAILABLE') {
    return new DomainError('DATASET_CONVERSION_UNAVAILABLE')
  }
  return new DomainError('DATASET_CONVERSION_FAILED')
}

function selectRepresentation(image: ImageInfo): RepresentationInfo | null {
  const representation = image.representations[0]
  if (!representation || representation.support !== 'supported' || !supportedKinds.has(representation.kind)) return null
  return representation
}

function readJpegFrame(bytes: Uint8Array): JpegFrame | null {
  if (bytes[0] !== 0xff || bytes[1] !== 0xd8) return null
  let offset = 2

  while (offset + 4 <= bytes.length) {
    if (bytes[offset] !== 0xff) return null
    while (bytes[offset] === 0xff) offset += 1
    const marker = bytes[offset++]!
    if (marker === 0xda || marker === 0xd9) return null
    if (marker === 0x01 || (marker >= 0xd0 && marker <= 0xd7)) continue

    const length = (bytes[offset]! << 8) | bytes[offset + 1]!
    if (length < 2 || offset + length > bytes.length) return null
    if (marker >= 0xc0 && marker <= 0xcf && marker !== 0xc4 && marker !== 0xc8 && marker !== 0xcc) {
      const data = offset + 2
      const componentCount = bytes[data + 5]!
      if (componentCount !== 3 || length < 8 + componentCount * 3) return null
      return {
        width: (bytes[data + 3]! << 8) | bytes[data + 4]!,
        height: (bytes[data + 1]! << 8) | bytes[data + 2]!,
        sampling: Array.from({ length: componentCount }, (_, index) => bytes[data + 7 + index * 3]!),
      }
    }
    offset += length
  }
  return null
}

function outputName(file: File): string {
  const basename = file.name.replace(/\.[^.]*$/, '')
  return `${basename || file.name}.jpg`
}

function hasRequiredMetadata(result: Awaited<ReturnType<Converter['toJpeg']>>, sourceGps: ImageInfo['gps']): boolean {
  const report = result.metadataReport
  if (!report || !Array.isArray(report.fields) || !Array.isArray(report.missingRequired) || report.missingRequired.length > 0) {
    return false
  }
  if (sourceGps === 'present' && report.gps !== 'preserved') return false
  if (sourceGps === 'absent' && report.gps !== 'absent') return false
  return !result.warnings.some(({ code }) => ['GPS_INVALID', 'GPS_CONFLICT', 'METADATA_PRESERVATION_FAILED'].includes(code))
}

function runtimeAssetUrls(): { workerUrl: URL; wasmUrl: URL; manifestUrl: URL } {
  const baseUrl = import.meta.env.BASE_URL
  const origin = typeof location === 'undefined' ? 'http://localhost/' : location.origin
  const heifBase = new URL(`${baseUrl}heif/`, origin)
  return {
    workerUrl: new URL('worker.js', heifBase),
    wasmUrl: new URL('codec.wasm', heifBase),
    manifestUrl: new URL('manifest.json', heifBase),
  }
}

export function createHeifImageConversion(): ImageConversionPort {
  let converterPromise: Promise<Converter> | null = null

  function getConverter(): Promise<Converter> {
    if (!converterPromise) {
      const loading = import('@heif-convert/core').then((runtime: HeifRuntime) =>
        runtime.createConverter({ assets: runtimeAssetUrls() }),
      )
      converterPromise = loading
      void loading.catch(() => {
        if (converterPromise === loading) converterPromise = null
      })
    }
    return converterPromise
  }

  return {
    async convertToJpeg(file) {
      let converter: Converter
      try {
        converter = await getConverter()
      } catch {
        return err(new DomainError('DATASET_CONVERSION_UNAVAILABLE'))
      }

      try {
        const inspected = await converter.inspect(file, { metadataDetails: true })
        if (inspected.brands.includes('msf1')) return err(new DomainError('DATASET_CONVERSION_UNSUPPORTED'))
        const primaryImages = inspected.images.filter(({ isPrimary }) => isPrimary)
        if (primaryImages.length !== 1) return err(new DomainError('DATASET_CONVERSION_UNSUPPORTED'))

        const primary = primaryImages[0]!
        if (primary.gps === 'invalid' || primary.gps === 'not-read') {
          return err(new DomainError('DATASET_CONVERSION_METADATA_FAILED'))
        }
        const representation = selectRepresentation(primary)
        if (!representation) return err(new DomainError('DATASET_CONVERSION_UNSUPPORTED'))

        const result = await converter.toJpeg(file, {
          imageId: primary.id,
          quality: 100,
          background: [255, 255, 255],
          subsampling: '444',
          metadata: { mode: 'preserve-compatible', gps: 'preserve', failureMode: 'required' },
        })
        if (!hasRequiredMetadata(result, primary.gps)) {
          return err(new DomainError('DATASET_CONVERSION_METADATA_FAILED'))
        }
        if (result.colorReport?.outputSpace !== 'srgb'
          || !primary.representations.some(({ kind, support }) => kind === result.colorReport.sourceKind && support === 'supported')
          || result.mimeType !== 'image/jpeg'
          || result.blob?.type !== 'image/jpeg' || !Number.isInteger(primary.displayWidth)
          || !Number.isInteger(primary.displayHeight) || result.width !== primary.displayWidth
          || result.height !== primary.displayHeight) {
          return err(new DomainError('DATASET_CONVERSION_ENCODE_FAILED'))
        }

        const bytes = new Uint8Array(await result.blob.slice(0, 16 * 1024 * 1024).arrayBuffer())
        const frame = readJpegFrame(bytes)
        if (!frame || frame.width !== primary.displayWidth || frame.height !== primary.displayHeight
          || frame.sampling.some((sampling) => sampling !== 0x11)) {
          return err(new DomainError('DATASET_CONVERSION_OUTPUT_NOT_JPEG'))
        }

        return ok(new File([result.blob], outputName(file), { type: 'image/jpeg', lastModified: file.lastModified }))
      } catch (error) {
        return err(conversionError(error))
      }
    },
  }
}
