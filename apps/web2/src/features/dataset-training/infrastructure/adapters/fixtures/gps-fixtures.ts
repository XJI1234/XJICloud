const gpsValues = {
  latitudeRef: 'N',
  latitude: [[12, 1], [34, 1], [56, 1]],
  longitudeRef: 'W',
  longitude: [[98, 1], [7, 1], [5, 1]],
  altitudeRef: 0,
  altitude: [123, 2],
  timestamp: [[14, 1], [25, 1], [30, 1]],
  datum: 'WGS-84',
  dateStamp: '2026:10:13',
} as const

export type SyntheticGps = typeof gpsValues

export const syntheticGps: SyntheticGps = gpsValues

function write16(bytes: Uint8Array, offset: number, value: number): void {
  bytes[offset] = value & 0xff
  bytes[offset + 1] = (value >>> 8) & 0xff
}

function write32(bytes: Uint8Array, offset: number, value: number): void {
  bytes[offset] = value & 0xff
  bytes[offset + 1] = (value >>> 8) & 0xff
  bytes[offset + 2] = (value >>> 16) & 0xff
  bytes[offset + 3] = (value >>> 24) & 0xff
}

function writeAscii(bytes: Uint8Array, offset: number, value: string): void {
  bytes.set(new TextEncoder().encode(value), offset)
}

export function syntheticGpsTiff(): Uint8Array {
  const bytes = new Uint8Array(250)
  bytes.set([73, 73])
  write16(bytes, 2, 42)
  write32(bytes, 4, 8)
  write16(bytes, 8, 1)
  write16(bytes, 10, 0x8825)
  write16(bytes, 12, 4)
  write32(bytes, 14, 1)
  write32(bytes, 18, 26)
  write32(bytes, 22, 0)

  const gpsIfd = 26
  const dataStart = 152
  write16(bytes, gpsIfd, 10)
  const entries = [
    [0x0000, 1, 4, 0x00000302],
    [0x0001, 2, 2, 0x0000004e],
    [0x0002, 5, 3, dataStart],
    [0x0003, 2, 2, 0x00000057],
    [0x0004, 5, 3, dataStart + 24],
    [0x0005, 1, 1, 0],
    [0x0006, 5, 1, dataStart + 48],
    [0x0007, 5, 3, dataStart + 56],
    [0x0012, 2, 7, dataStart + 80],
    [0x001d, 2, 11, dataStart + 87],
  ] as const
  entries.forEach(([tag, type, count, value], index) => {
    const offset = gpsIfd + 2 + index * 12
    write16(bytes, offset, tag)
    write16(bytes, offset + 2, type)
    write32(bytes, offset + 4, count)
    write32(bytes, offset + 8, value)
  })
  write32(bytes, gpsIfd + 2 + entries.length * 12, 0)

  const rationals = [12, 1, 34, 1, 56, 1, 98, 1, 7, 1, 5, 1, 123, 2, 14, 1, 25, 1, 30, 1]
  rationals.forEach((value, index) => write32(bytes, dataStart + index * 4, value))
  writeAscii(bytes, dataStart + 80, 'WGS-84\0')
  writeAscii(bytes, dataStart + 87, '2026:10:13\0')
  return bytes
}

function crc32(bytes: Uint8Array): number {
  let crc = 0xffffffff
  for (const byte of bytes) {
    crc ^= byte
    for (let bit = 0; bit < 8; bit += 1) crc = (crc >>> 1) ^ ((crc & 1) ? 0xedb88320 : 0)
  }
  return (crc ^ 0xffffffff) >>> 0
}

function pngChunk(type: string, data: Uint8Array): Uint8Array {
  const chunk = new Uint8Array(data.length + 12)
  const view = new DataView(chunk.buffer)
  view.setUint32(0, data.length)
  chunk.set(new TextEncoder().encode(type), 4)
  chunk.set(data, 8)
  view.setUint32(8 + data.length, crc32(chunk.subarray(4, 8 + data.length)))
  return chunk
}

export function withPngGpsExif(bytes: Uint8Array): Uint8Array {
  const chunks: Uint8Array[] = [bytes.subarray(0, 8)]
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  let offset = 8
  let replaced = false
  while (offset + 12 <= bytes.length) {
    const length = view.getUint32(offset)
    const type = new TextDecoder().decode(bytes.subarray(offset + 4, offset + 8))
    const end = offset + length + 12
    if (type === 'eXIf') {
      chunks.push(pngChunk('eXIf', syntheticGpsTiff()))
      replaced = true
    } else if (type === 'IEND' && !replaced) {
      chunks.push(pngChunk('eXIf', syntheticGpsTiff()), bytes.subarray(offset, end))
      break
    } else {
      chunks.push(bytes.subarray(offset, end))
    }
    offset = end
    if (type === 'IEND') break
  }
  return concatenate(chunks)
}

function concatenate(chunks: readonly Uint8Array[]): Uint8Array {
  const bytes = new Uint8Array(chunks.reduce((total, chunk) => total + chunk.length, 0))
  let offset = 0
  for (const chunk of chunks) {
    bytes.set(chunk, offset)
    offset += chunk.length
  }
  return bytes
}

export function withWebpGpsExif(bytes: Uint8Array): Uint8Array {
  const chunks: Uint8Array[] = []
  let offset = 12
  let replaced = false
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  while (offset + 8 <= bytes.length) {
    const type = new TextDecoder().decode(bytes.subarray(offset, offset + 4))
    const length = view.getUint32(offset + 4, true)
    const end = offset + 8 + length + (length % 2)
    if (end > bytes.length) throw new Error(`Invalid WebP chunk: ${type}`)
    if (type === 'EXIF') {
      chunks.push(webpChunk('EXIF', syntheticGpsTiff()))
      replaced = true
    } else {
      chunks.push(bytes.subarray(offset, end))
    }
    offset = end
  }
  if (!replaced) chunks.push(webpChunk('EXIF', syntheticGpsTiff()))
  const body = concatenate(chunks)
  const output = new Uint8Array(body.length + 12)
  output.set(new TextEncoder().encode('RIFF'), 0)
  new DataView(output.buffer).setUint32(4, body.length + 4, true)
  output.set(new TextEncoder().encode('WEBP'), 8)
  output.set(body, 12)
  return output
}

function webpChunk(type: string, data: Uint8Array): Uint8Array {
  const chunk = new Uint8Array(8 + data.length + (data.length % 2))
  chunk.set(new TextEncoder().encode(type), 0)
  new DataView(chunk.buffer).setUint32(4, data.length, true)
  chunk.set(data, 8)
  return chunk
}

type TiffEntry = { type: number; count: number; value: number; inlineOffset: number }

function parseIfd(bytes: Uint8Array, offset: number, littleEndian: boolean): Map<number, TiffEntry> {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  const count = view.getUint16(offset, littleEndian)
  const entries = new Map<number, TiffEntry>()
  for (let index = 0; index < count; index += 1) {
    const entry = offset + 2 + index * 12
    entries.set(view.getUint16(entry, littleEndian), {
      type: view.getUint16(entry + 2, littleEndian),
      count: view.getUint32(entry + 4, littleEndian),
      value: view.getUint32(entry + 8, littleEndian),
      inlineOffset: entry + 8,
    })
  }
  return entries
}

export function parseGpsIfd(exif: Uint8Array): Record<string, unknown> | null {
  const prefix = new TextDecoder().decode(exif.subarray(0, 6))
  const bytes = prefix === 'Exif\0\0' ? exif.subarray(6) : exif
  if (bytes.length < 14) return null
  const marker = new TextDecoder().decode(bytes.subarray(0, 2))
  if (marker !== 'II' && marker !== 'MM') return null
  const littleEndian = marker === 'II'
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  if (view.getUint16(2, littleEndian) !== 42) return null
  const ifd0 = parseIfd(bytes, view.getUint32(4, littleEndian), littleEndian)
  const pointer = ifd0.get(0x8825)
  if (!pointer) return null
  const gps = parseIfd(bytes, pointer.value, littleEndian)
  const read = (tag: number): string | number | readonly [number, number] | readonly (readonly [number, number])[] | undefined => {
    const entry = gps.get(tag)
    if (!entry) return undefined
    const typeSize: Record<number, number> = { 1: 1, 2: 1, 3: 2, 4: 4, 5: 8 }
    const size = typeSize[entry.type]
    if (!size) return undefined
    const length = size * entry.count
    const at = length <= 4 ? entry.inlineOffset : entry.value
    if (at < 0 || at + length > bytes.length) return undefined
    if (entry.type === 2) return new TextDecoder().decode(bytes.subarray(at, at + entry.count)).replace(/\0+$/, '')
    if (entry.type === 1) return bytes[at]!
    if (entry.type === 5) {
      const rationals = Array.from({ length: entry.count }, (_, index) => [
        view.getUint32(at + index * 8, littleEndian),
        view.getUint32(at + index * 8 + 4, littleEndian),
      ] as const)
      return entry.count === 1 ? rationals[0] : rationals
    }
    return undefined
  }
  return {
    latitudeRef: read(0x0001),
    latitude: read(0x0002),
    longitudeRef: read(0x0003),
    longitude: read(0x0004),
    altitudeRef: read(0x0005),
    altitude: read(0x0006),
    timestamp: read(0x0007),
    datum: read(0x0012),
    dateStamp: read(0x001d),
  }
}

export function exifFromPng(bytes: Uint8Array): Uint8Array | null {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  let offset = 8
  while (offset + 12 <= bytes.length) {
    const length = view.getUint32(offset)
    const type = new TextDecoder().decode(bytes.subarray(offset + 4, offset + 8))
    if (type === 'eXIf') return bytes.subarray(offset + 8, offset + 8 + length)
    offset += 12 + length
  }
  return null
}

export function exifFromWebp(bytes: Uint8Array): Uint8Array | null {
  let offset = 12
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  while (offset + 8 <= bytes.length) {
    const type = new TextDecoder().decode(bytes.subarray(offset, offset + 4))
    const length = view.getUint32(offset + 4, true)
    if (offset + 8 + length > bytes.length) return null
    if (type === 'EXIF') return bytes.subarray(offset + 8, offset + 8 + length)
    offset += 8 + length + (length % 2)
  }
  return null
}
