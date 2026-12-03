import { createApp, nextTick } from 'vue'
import { describe, expect, it, vi } from 'vitest'
import i18n from '@/app/i18n'
import type { Web2Container } from '@/app/container.types'
import { createJobWatchHub } from '@/features/dataset-training/application/job-watch-hub'
import type { TrainingJobRepository } from '@/features/dataset-training/domain/repositories/training-job.repository'
import { ok } from '@/shared/result'
import { CONTAINER_KEY } from '@/shared/di'
import DatasetUploadPanel from './DatasetUploadPanel.vue'
import TrainingJobPanel from './TrainingJobPanel.vue'
import WaitOverlay from '@/presentation/components/WaitOverlay.vue'

// Resolve transfers explicitly so pause and resume ordering is observable.
function deferred() {
  let resolve!: () => void
  const promise = new Promise<void>(done => { resolve = done })
  return { promise, resolve }
}

// Let transfer continuations and Vue updates complete without wall-clock sleeps.
async function flush() {
  for (let i = 0; i < 12; i++) { await Promise.resolve(); await nextTick() }
}

// Find one action in the currently active upload dialog.
function dialogButton(label: string): HTMLButtonElement {
  const dialogs = [...document.querySelectorAll<HTMLElement>('[role="dialog"][aria-busy="true"]')]
  expect(dialogs).toHaveLength(1)
  const matches = [...dialogs[0].querySelectorAll('button')].filter(item => item.textContent?.trim() === label)
  expect(matches).toHaveLength(1)
  expect(matches[0].disabled).toBe(false)
  return matches[0]
}

// Mount the real upload component with a two-file controlled storage boundary.
async function uploadFixture() {
  const first = deferred(), second = deferred()
  const urls: string[] = []
  const signals: Array<AbortSignal | undefined> = []
  const ready = { id: 'dataset-1', projectId: 'project-1', name: 'Photos', status: 'READY' as const,
    imageCount: 2, sizeBytes: 2, createdAt: '', updatedAt: '', job: null }
  const jobs = {
    createDataset: vi.fn(async () => ok({ datasetId: 'dataset-1', manifestUploadUrl: 'https://oss.test/manifest',
      uploads: [
        { archivedName: '0001.jpg', ossKey: 'k1', uploadUrl: 'https://oss.test/1', contentType: 'image/jpeg' },
        { archivedName: '0002.jpg', ossKey: 'k2', uploadUrl: 'https://oss.test/2', contentType: 'image/jpeg' },
      ] })),
    completeUpload: vi.fn(async () => ok(ready)),
    deleteDataset: vi.fn(async () => ok(undefined)),
  } as unknown as TrainingJobRepository
  const put = vi.fn(async (url: string, _blob: Blob, _type: string, _progress?: (n: number) => void, signal?: AbortSignal) => {
    urls.push(url); signals.push(signal)
    if (url.endsWith('/1')) await first.promise
    if (url.endsWith('/2')) await second.promise
  })
  const jobWatch = createJobWatchHub({ jobs, events: { subscribe: () => () => undefined } })
  const container = { jobs, objectStorage: { put }, jobWatch,
    workspace: { getActiveProjectId: () => 'project-1', subscribe: () => () => undefined } } as unknown as Web2Container
  const root = document.createElement('div')
  const app = createApp(DatasetUploadPanel, { projectId: 'project-1' })
  app.provide(CONTAINER_KEY, container)
  app.use(i18n)
  app.mount(root)
  const input = root.querySelector<HTMLInputElement>('input[type="file"]')!
  const files = ['a.jpg', 'b.jpg'].map(name => {
    const file = new File(['x'], name, { type: 'image/jpeg' })
    Object.defineProperty(file, 'webkitRelativePath', { value: 'folder/' + name })
    return file
  })
  Object.defineProperty(input, 'files', { configurable: true, value: files })
  input.dispatchEvent(new Event('change', { bubbles: true }))
  const start = [...root.querySelectorAll('button')].find(item => item.textContent?.trim() === String(i18n.global.t('dataset.startUpload')))
  expect(start).toBeTruthy()
  await vi.waitFor(() => expect(start!.disabled).toBe(false))
  start!.click()
  await vi.waitFor(() => expect(urls).toEqual(['https://oss.test/1']))
  return { app, root, first, second, urls, signals, jobs, jobWatch }
}

describe('dataset upload pause and resume', () => {
  it('finishes the current image, pauses before the next, then resumes without repeating files', async () => {
    const h = await uploadFixture()
    try {
      dialogButton('暂停').click()
      await flush()
      expect(h.signals[0]?.aborted).toBe(false)
      expect(h.urls).toEqual(['https://oss.test/1'])
      expect(h.jobs.completeUpload).not.toHaveBeenCalled()
      expect(h.jobs.deleteDataset).not.toHaveBeenCalled()
      h.first.resolve()
      await flush()
      expect(h.urls).toEqual(['https://oss.test/1'])
      expect(h.jobs.completeUpload).not.toHaveBeenCalled()
      expect(h.jobs.createDataset).toHaveBeenCalledOnce()
      dialogButton('继续').click()
      await vi.waitFor(() => expect(h.urls).toEqual(['https://oss.test/1', 'https://oss.test/2']))
      h.second.resolve()
      await vi.waitFor(() => expect(h.jobs.completeUpload).toHaveBeenCalledWith('dataset-1'))
      expect(h.urls).toEqual(['https://oss.test/1', 'https://oss.test/2', 'https://oss.test/manifest'])
      expect(h.jobs.createDataset).toHaveBeenCalledOnce()
      expect(h.jobs.deleteDataset).not.toHaveBeenCalled()
    } finally { h.first.resolve(); h.second.resolve(); h.app.unmount(); h.jobWatch.clear(); h.root.remove() }
  })

  it('waits before uploading the manifest when paused during the last image', async () => {
    const h = await uploadFixture()
    try {
      h.first.resolve()
      await vi.waitFor(() => expect(h.urls).toEqual(['https://oss.test/1', 'https://oss.test/2']))
      dialogButton('暂停').click()
      expect(h.signals[1]?.aborted).toBe(false)
      h.second.resolve()
      await flush()
      expect(h.urls).toEqual(['https://oss.test/1', 'https://oss.test/2'])
      expect(h.jobs.completeUpload).not.toHaveBeenCalled()
      dialogButton('继续').click()
      await vi.waitFor(() => expect(h.jobs.completeUpload).toHaveBeenCalledWith('dataset-1'))
      expect(h.urls).toEqual(['https://oss.test/1', 'https://oss.test/2', 'https://oss.test/manifest'])
    } finally { h.first.resolve(); h.second.resolve(); h.app.unmount(); h.jobWatch.clear(); h.root.remove() }
  })

  it('cancels a paused upload without starting the next image or completing it', async () => {
    const h = await uploadFixture()
    try {
      dialogButton('暂停').click()
      h.first.resolve()
      await flush()
      expect(h.urls).toEqual(['https://oss.test/1'])
      dialogButton(String(i18n.global.t('common.cancel'))).click()
      await vi.waitFor(() => expect(h.jobs.deleteDataset).toHaveBeenCalledWith('dataset-1'))
      expect(h.urls).toEqual(['https://oss.test/1'])
      expect(h.jobs.completeUpload).not.toHaveBeenCalled()
    } finally { h.first.resolve(); h.second.resolve(); h.app.unmount(); h.jobWatch.clear(); h.root.remove() }
  })

  it('keeps a paused upload record when the page closes', async () => {
    const h = await uploadFixture()
    let mounted = true
    try {
      dialogButton('暂停').click()
      h.first.resolve()
      await flush()
      expect(h.urls).toEqual(['https://oss.test/1'])
      h.app.unmount(); mounted = false
      await flush()
      expect(h.jobs.deleteDataset).not.toHaveBeenCalled()
      expect(h.jobs.completeUpload).not.toHaveBeenCalled()
      expect(h.urls).toEqual(['https://oss.test/1'])
    } finally { h.first.resolve(); h.second.resolve(); if (mounted) h.app.unmount(); h.jobWatch.clear(); h.root.remove() }
  })

  it('keeps an interrupted upload visible and deletable after reopening the page', async () => {
    let exists = true
    const row = { id: 'dataset-1', projectId: 'project-1', name: 'Photos', status: 'UPLOADING' as const,
      imageCount: 2, sizeBytes: 2, createdAt: '', updatedAt: '', job: null }
    const jobs = {
      listDatasets: vi.fn(async () => ok(exists ? [row] : [])),
      deleteDataset: vi.fn(async () => { exists = false; return ok(undefined) }),
    } as unknown as TrainingJobRepository
    const jobWatch = createJobWatchHub({ jobs, events: { subscribe: () => () => undefined } })
    const container = { jobs, jobWatch } as unknown as Web2Container
    const root = document.createElement('div')
    const app = createApp(TrainingJobPanel, { projectId: 'project-1' })
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true)
    app.provide(CONTAINER_KEY, container); app.use(i18n); app.mount(root)
    try {
      await vi.waitFor(() => expect(root.textContent).toContain('Photos'))
      expect(root.textContent).toContain(String(i18n.global.t('training.status.uploading')))
      const remove = [...root.querySelectorAll('article button')]
        .find(item => item.textContent?.trim() === String(i18n.global.t('training.deleteRecord')))
      expect(remove).toBeTruthy()
      remove!.click()
      await vi.waitFor(() => expect(root.textContent).not.toContain('Photos'))
      expect(jobs.deleteDataset).toHaveBeenCalledWith('dataset-1')
    } finally { confirm.mockRestore(); app.unmount(); jobWatch.clear(); root.remove() }
  })

  it('does not show pause controls in a normal model upload wait', async () => {
    const root = document.createElement('div')
    const app = createApp(WaitOverlay, { visible: true, phase: 'busy', title: 'Model upload', cancellable: true })
    app.use(i18n); app.mount(root)
    try {
      await nextTick()
      const dialogs = [...document.querySelectorAll<HTMLElement>('[role="dialog"]')]
      const dialog = dialogs.find(item => item.textContent?.includes('Model upload'))
      expect(dialog).toBeTruthy()
      expect(dialog!.textContent).not.toContain('暂停')
      expect(dialog!.textContent).not.toContain('继续')
      expect(dialog!.textContent).toContain(String(i18n.global.t('common.cancel')))
    } finally { app.unmount(); root.remove() }
  })
})
