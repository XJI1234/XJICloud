import { createRequire } from 'node:module'
import { readFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { parentPort, workerData } from 'node:worker_threads'

const require = createRequire(import.meta.url)
const coreAssets = new Map([
  ['/worker.js', require.resolve('@heif-convert/core/worker')],
  ['/codec.wasm', require.resolve('@heif-convert/core/codec.wasm')],
  ['/manifest.json', require.resolve('@heif-convert/core/manifest.json')],
])

globalThis.postMessage = (value, transfer = []) => parentPort.postMessage(value, transfer)
Object.defineProperty(globalThis, 'onmessage', {
  configurable: true,
  set(handler) {
    if (handler) parentPort.on('message', (data) => handler({ data }))
  },
})

const nativeFetch = globalThis.fetch
globalThis.fetch = async (input, init) => {
  const url = input instanceof URL ? input : new URL(input instanceof Request ? input.url : input)
  let assetUrl = url
  if (url.protocol === 'file:') {
    assetUrl = url
  } else {
    if (url.origin !== 'http://localhost') throw new Error(`Unexpected network request in HEIF adapter spec: ${url.href}`)
    const assetPath = [...coreAssets.keys()].find((suffix) => url.pathname.endsWith(suffix))
    if (!assetPath) throw new Error(`Unexpected local request in HEIF adapter spec: ${url.href}`)
    assetUrl = new URL(`file://${coreAssets.get(assetPath)}`)
  }
  const bytes = await readFile(fileURLToPath(assetUrl))
  const contentType = assetUrl.pathname.endsWith('.wasm') ? 'application/wasm' : 'application/json'
  return new Response(bytes, { headers: { 'Content-Type': contentType } })
}

await import(workerData.workerUrl)
