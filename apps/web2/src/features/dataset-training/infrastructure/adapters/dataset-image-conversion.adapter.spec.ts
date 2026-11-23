// @vitest-environment node
import { File } from 'node:buffer'
import { createRequire } from 'node:module'
import { readFile } from 'node:fs/promises'
import { afterAll, beforeAll, describe, expect, it, vi } from 'vitest'
import { createDatasetImageConversion } from './dataset-image-conversion.adapter'
import { installNodeHeifRuntime } from './fixtures/node-heif-runtime'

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
    throw new Error(`Unexpected fetch in dataset image conversion spec: ${url.href}`)
  })
})

afterAll(() => vi.unstubAllGlobals())

async function fixture(name: string): Promise<File> {
  const type = name.endsWith('.webp') ? 'image/webp' : 'image/png'
  return new File([await readFile(fixtureUrl(name))], name, { type })
}

describe('dataset image conversion routing', () => {
  it.each([
    ['rgb-gray.png', 'image/png'],
    ['metadata.webp', 'image/webp'],
  ])('converts existing %s inputs through the browser image conversion path', async (name, mimeType) => {
    const source = await fixture(name)
    expect(source.type).toBe(mimeType)

    const [error, output] = await createDatasetImageConversion().convertToJpeg(source)

    expect(error).toBeNull()
    expect(output).toBeInstanceOf(File)
    expect(output?.type).toBe('image/jpeg')
    expect(output?.name.endsWith('.jpg')).toBe(true)
    expect(new Uint8Array(await output!.arrayBuffer()).subarray(0, 2)).toEqual(new Uint8Array([0xff, 0xd8]))
  })

  it('routes a real supported HEIF file through the HEIF converter', async () => {
    const source = new File(
      [await readFile(fixtureUrl('libheif-rainbow-no-gps.heic'))],
      'rainbow.heic',
      { type: 'image/heic' },
    )
    const restoreRuntime = installNodeHeifRuntime()

    try {
      const [error, output] = await createDatasetImageConversion().convertToJpeg(source)

      expect(error).toBeNull()
      expect(output).toBeInstanceOf(File)
      expect(output?.type).toBe('image/jpeg')
      expect(output?.name).toBe('rainbow.jpg')
      expect(new Uint8Array(await output!.arrayBuffer()).subarray(0, 2)).toEqual(new Uint8Array([0xff, 0xd8]))
    } finally {
      restoreRuntime()
    }
  })
})
