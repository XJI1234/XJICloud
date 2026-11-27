// @ts-nocheck

import { Worker as NodeWorker } from 'node:worker_threads'
import { createRequire } from 'node:module'
import { readFile } from 'node:fs/promises'
import { fileURLToPath, pathToFileURL } from 'node:url'

type Listener = EventListenerOrEventListenerObject

class BrowserWorkerBridge {
  private readonly worker: NodeWorker
  private readonly listeners = new Map<string, Map<Listener, (...args: unknown[]) => void>>()

  constructor(url: URL | string) {
    const workerUrl = resolveCoreAssetUrl(url)
    this.worker = new NodeWorker(new URL('./node-heif-worker-bridge.mjs', import.meta.url), {
      workerData: { workerUrl: String(workerUrl) },
    })
  }

  addEventListener(type: string, listener: Listener): void {
    const wrapped = (...args: unknown[]) => {
      const event = type === 'message' ? { data: args[0] } : args[0]
      if (typeof listener === 'function') listener(event as Event)
      else listener.handleEvent(event as Event)
    }
    const listeners = this.listeners.get(type) ?? new Map<Listener, (...args: unknown[]) => void>()
    listeners.set(listener, wrapped)
    this.listeners.set(type, listeners)
    this.worker.on(type, wrapped)
  }

  removeEventListener(type: string, listener: Listener): void {
    const wrapped = this.listeners.get(type)?.get(listener)
    if (!wrapped) return
    this.worker.off(type, wrapped)
    this.listeners.get(type)?.delete(listener)
  }

  postMessage(message: unknown, transfer: Transferable[] = []): void {
    this.worker.postMessage(message, transfer as never)
  }

  terminate(): void {
    void this.worker.terminate()
  }
}

export function installNodeHeifRuntime(): () => void {
  const originalWorker = globalThis.Worker
  const originalFetch = globalThis.fetch
  const originalLocation = Object.getOwnPropertyDescriptor(globalThis, 'location')
  globalThis.Worker = BrowserWorkerBridge as unknown as typeof Worker
  Object.defineProperty(globalThis, 'location', {
    configurable: true,
    value: new URL('http://localhost/'),
  })
  globalThis.fetch = async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = input instanceof Request ? new URL(input.url) : new URL(input instanceof URL ? input.href : input)
    const assetUrl = resolveCoreAssetUrl(url)
    const bytes = await readFile(fileURLToPath(assetUrl))
    const contentType = assetUrl.pathname.endsWith('.wasm') ? 'application/wasm' : 'application/json'
    return new Response(bytes, { headers: { 'Content-Type': contentType }, ...init })
  }
  return () => {
    globalThis.Worker = originalWorker
    globalThis.fetch = originalFetch
    if (originalLocation) Object.defineProperty(globalThis, 'location', originalLocation)
    else Reflect.deleteProperty(globalThis, 'location')
  }
}

export function heifCoreAssetUrls(): { workerUrl: URL; wasmUrl: URL; manifestUrl: URL } {
  const require = createRequire(import.meta.url)
  return {
    workerUrl: pathToFileURL(require.resolve('@heif-convert/core/worker')),
    wasmUrl: pathToFileURL(require.resolve('@heif-convert/core/codec.wasm')),
    manifestUrl: pathToFileURL(require.resolve('@heif-convert/core/manifest.json')),
  }
}

function resolveCoreAssetUrl(url: URL | string): URL {
  const parsed = url instanceof URL ? url : new URL(url)
  if (parsed.protocol === 'file:') return parsed
  if (parsed.origin !== 'http://localhost') {
    throw new Error(`Unexpected network request in HEIF adapter spec: ${parsed.href}`)
  }

  const assets = heifCoreAssetUrls()
  if (parsed.pathname.endsWith('/worker.js')) return assets.workerUrl
  if (parsed.pathname.endsWith('/codec.wasm')) return assets.wasmUrl
  if (parsed.pathname.endsWith('/manifest.json')) return assets.manifestUrl
  throw new Error(`Unexpected network request in HEIF adapter spec: ${parsed.href}`)
}
