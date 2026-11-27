import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import { describe, expect, it, vi } from 'vitest'
import i18n from '@/app/i18n'
import type { Web2Container } from '@/app/container.types'
import { createJobWatchHub } from '@/features/dataset-training/application/job-watch-hub'
import type { DatasetRow } from '@/features/dataset-training/domain/entities/training-job.entity'
import type { TrainingJobRepository } from '@/features/dataset-training/domain/repositories/training-job.repository'
import { ok, type Result } from '@/shared/result'
import { CONTAINER_KEY } from '@/shared/di'
import DatasetUploadPanel from './DatasetUploadPanel.vue'

// Control the server response independently of the component lifecycle.
function deferred<T>() {
  let resolve!: (value: T) => void
  const promise = new Promise<T>(done => { resolve = done })
  return { promise, resolve }
}

// Let promises and Vue rendering settle.
async function flushPromises() {
  await Promise.resolve()
  await Promise.resolve()
  await nextTick()
}

// Supply the dataset returned by a completed upload.
function readyDataset(): DatasetRow {
  return { id: 'dataset-old', projectId: 'project-old', name: 'dataset', status: 'READY',
    imageCount: 1, sizeBytes: 5, createdAt: '2026-10-18T09:00:00Z',
    updatedAt: '2026-10-18T09:00:00Z', job: null }
}

// Start a real component upload with an isolated storage and repository boundary.
async function startUpload(blockPut = false, sourceName = 'photo.jpg') {
  const existingDialogs = new Set(document.querySelectorAll('[role=dialog]'))
  const completion = deferred<Result<DatasetRow>>()
  const projectId = ref('project-old')
  const changed = vi.fn()
  const jobs = {
    createDataset: vi.fn(async () => ok({
      datasetId: 'dataset-old', manifestUploadUrl: 'https://oss.example/manifest',
      uploads: [{ archivedName: '0001.jpg', ossKey: 'images/0001.jpg', uploadUrl: 'https://oss.example/image', contentType: 'image/jpeg' }],
    })),
    completeUpload: vi.fn(() => completion.promise),
    deleteDataset: vi.fn(async () => ok(undefined)),
    getById: vi.fn(),
  } as unknown as TrainingJobRepository
  const put = vi.fn(async (_url: string, _blob: Blob, _type: string, _progress?: (loaded: number) => void, signal?: AbortSignal) => {
    if (blockPut) await new Promise<void>((_resolve, reject) => {
      if (signal?.aborted) reject(new Error('aborted'))
      else signal?.addEventListener('abort', () => reject(new Error('aborted')), { once: true })
    })
  })
  const subscribe = vi.fn(() => () => undefined)
  const jobWatch = createJobWatchHub({ jobs, events: { subscribe } })
  const converted = new File(['converted JPEG'], 'photo.jpg', { type: 'image/jpeg' })
  const convertToJpeg = vi.fn(async (_file: File) => ok(converted))
  const container = { jobs, objectStorage: { put }, jobWatch, imageConversion: { convertToJpeg },
    workspace: { getActiveProjectId: () => projectId.value, subscribe: () => () => undefined } } as unknown as Web2Container
  const root = document.createElement('div')
  const app = createApp(defineComponent(() => () => h(DatasetUploadPanel, { projectId: projectId.value, onChanged: changed })))
  app.provide(CONTAINER_KEY, container)
  app.use(i18n)
  app.mount(root)
  let mounted = true
  const unmount = () => { if (mounted) { app.unmount(); mounted = false } }
  const input = root.querySelector<HTMLInputElement>('input[type="file"]')!
  const image = new File(['image'], sourceName)
  Object.defineProperty(image, 'webkitRelativePath', { value: `set/${sourceName}` })
  Object.defineProperty(input, 'files', { configurable: true, value: [image] })
  input.dispatchEvent(new Event('change', { bubbles: true }))
  const start = [...root.querySelectorAll('button')].find(button => button.textContent?.trim() === String(i18n.global.t('dataset.startUpload')))
  if (!start) throw new Error('Dataset upload button was not rendered')
  if (sourceName.endsWith('.png')) {
    await vi.waitFor(() => expect(root.querySelector('[name="dataset-mode"]')).not.toBeNull())
    expect(start.disabled).toBe(true)
    expect(jobs.createDataset).not.toHaveBeenCalled()
    root.querySelectorAll<HTMLInputElement>('[name="dataset-mode"]')[1]!.dispatchEvent(new Event('change', { bubbles: true }))
    await nextTick()
    root.querySelectorAll<HTMLInputElement>('[name="dataset-non-jpeg"]')[1]!.dispatchEvent(new Event('change', { bubbles: true }))
    await nextTick()
    const process = [...root.querySelectorAll('button')].find(button => button.textContent?.trim() === i18n.global.t('dataset.processFolder'))!
    expect(process.disabled).toBe(false)
    process.click()
    await vi.waitFor(() => expect(convertToJpeg).toHaveBeenCalledWith(image))
    expect(jobs.createDataset).not.toHaveBeenCalled()
  }
  await vi.waitFor(() => expect(start.disabled).toBe(false))
  start.click()
  await vi.waitFor(() => expect(blockPut ? put : jobs.completeUpload).toHaveBeenCalled())
  return { root, projectId, jobs, completion, changed, jobWatch, subscribe, put, unmount, existingDialogs, converted }
}

describe('DatasetUploadPanel upload scope', () => {
  it('uploads only the confirmed converted file and keeps its original source name in the manifest', async () => {
    const h = await startUpload(false, 'photo.png')
    try {
      expect(h.jobs.createDataset).toHaveBeenCalledWith('project-old', expect.objectContaining({
        manifest: expect.objectContaining({ files: [expect.objectContaining({ archivedName: '0001.jpg', originalName: 'photo.png', sourceRelativePath: 'photo.png', contentType: 'image/jpeg', sizeBytes: h.converted.size })] }),
      }), expect.any(String))
      expect(h.put.mock.calls[0]?.slice(0, 3)).toEqual(['https://oss.example/image', h.converted, 'image/jpeg'])
      expect(h.jobs.completeUpload).toHaveBeenCalledWith('dataset-old')
    } finally { h.unmount() }
  })

  it.each(['watch hub clear', 'component unmount', 'project switch'] as const)(
    'does not publish an old completion after %s', async invalidation => {
      const harness = await startUpload()
      try {
        expect(harness.changed).toHaveBeenCalledTimes(1)
        if (invalidation === 'watch hub clear') harness.jobWatch.clear()
        else if (invalidation === 'component unmount') harness.unmount()
        else { harness.projectId.value = 'project-new'; await nextTick() }
        harness.completion.resolve(ok(readyDataset()))
        await flushPromises()
        expect(harness.changed).toHaveBeenCalledTimes(1)
        expect(harness.jobWatch.jobs()).toEqual([])
        expect(harness.subscribe).not.toHaveBeenCalled()
        expect(harness.jobs.deleteDataset).not.toHaveBeenCalled()
      } finally { harness.unmount(); harness.root.remove() }
    },
  )

  it.each(['component unmount', 'project switch'] as const)(
    'stops a pending PUT on %s but keeps the uploading dataset', async invalidation => {
      const harness = await startUpload(true)
      try {
        const signal = harness.put.mock.calls[0][4]
        if (invalidation === 'component unmount') harness.unmount()
        else { harness.projectId.value = 'project-new'; await nextTick() }
        await flushPromises()
        expect(signal?.aborted).toBe(true)
        expect(harness.jobs.deleteDataset).not.toHaveBeenCalled()
        expect(harness.jobs.completeUpload).not.toHaveBeenCalled()
      } finally { harness.unmount(); harness.root.remove() }
    },
  )

  it('deletes the dataset only after the user cancels the pending PUT', async () => {
    const harness = await startUpload(true)
    try {
      const signal = harness.put.mock.calls[0][4]
      const dialogs = [...document.querySelectorAll<HTMLElement>('[role=dialog]')]
        .filter(dialog => !harness.existingDialogs.has(dialog) && dialog.getAttribute('aria-busy') === 'true')
      expect(dialogs).toHaveLength(1)
      const dialog = dialogs[0]
      const titleId = dialog.getAttribute('aria-labelledby')
      expect(titleId).toBeTruthy()
      expect(document.getElementById(titleId!)?.textContent).toBe(String(i18n.global.t('wait.uploading')))
      const buttons = [...dialog.querySelectorAll('button')]
        .filter(button => button.textContent?.trim() === String(i18n.global.t('common.cancel')))
      expect(buttons).toHaveLength(1)
      expect(buttons[0].disabled).toBe(false)
      buttons[0].click()
      await vi.waitFor(() => expect(harness.jobs.deleteDataset).toHaveBeenCalledWith('dataset-old'))
      expect(signal?.aborted).toBe(true)
      expect(harness.jobs.completeUpload).not.toHaveBeenCalled()
    } finally { harness.unmount(); harness.root.remove() }
  })
})
