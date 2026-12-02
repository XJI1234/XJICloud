import { createApp } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { describe, expect, it, vi } from 'vitest'
import { createWeb2Container } from '@/app/create-container'
import i18n from '@/app/i18n'
import { CONTAINER_KEY } from '@/shared/di'
import UploadView from './UploadView.vue'

// Mount the actual upload page with an isolated HTTP boundary.
async function mountDatasetPage(status: 'UPLOADING' | 'READY' | 'EMPTY', options: { trainingRejection?: string } = {}) {
  const requests: Array<{ path: string; method: string }> = []
  const bodies: Array<{ path: string; body: string | null }> = []
  const jsonResponse = (data: unknown, status = 200, message: string | null = null) =>
    new Response(JSON.stringify({ success: status < 400, message, data }), { status, headers: { 'Content-Type': 'application/json' } })
  let state = status
  let releaseUpload!: () => void
  const uploadBlocked = new Promise<void>(resolve => { releaseUpload = resolve })
  const fetchImpl = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const path = new URL(String(input), 'http://local.test').pathname
    const method = init?.method ?? 'GET'
    requests.push({ path, method })
    bodies.push({ path, body: typeof init?.body === 'string' ? init.body : null })
    let data: unknown = null
    if (path === '/api/v1/projects') {
      data = [{ id: 'project-1', name: 'Project', createdAt: '2026-01-01T00:00:00Z' }]
    } else if (path === '/api/v1/projects/project-1/datasets' && method === 'GET') {
      data = state === 'EMPTY' ? [] : [{ id: 'dataset-1', projectId: 'project-1', name: 'My photos', status: state,
        imageCount: 1, sizeBytes: 1024, createdAt: '2026-01-01T00:00:00Z', job: null }]
    } else if (path === '/api/v1/projects/project-1/datasets' && method === 'POST') {
      state = 'UPLOADING'
      data = { datasetId: 'dataset-1', manifestUploadUrl: 'http://oss.test/manifest', uploads: [
        { archivedName: '0001.jpg', uploadUrl: 'http://oss.test/image', ossKey: 'image', contentType: 'image/jpeg' },
      ] }
    } else if (path === '/api/v1/datasets/dataset-1/complete' && method === 'POST') {
      state = 'READY'
      data = { id: 'dataset-1', status: 'READY' }
    } else if (path === '/api/v1/datasets/dataset-1/training' && method === 'POST') {
      if (options.trainingRejection) {
        return jsonResponse(null, 409, options.trainingRejection)
      }
      state = 'READY'
      data = { id: 'job-1', projectId: 'project-1', datasetId: 'dataset-1', status: 'QUEUED' }
    } else {
      return new Response(JSON.stringify({ success: false, message: 'Unexpected request' }), { status: 404 })
    }
    return new Response(JSON.stringify({ success: true, data }), { status: 200, headers: { 'Content-Type': 'application/json' } })
  })
  const container = createWeb2Container({ baseUrl: 'http://local.test', fetchImpl: fetchImpl as typeof fetch })
  container.objectStorage = { put: async () => { await uploadBlocked } }
  container.workspace = {
    ...container.workspace,
    getActiveProjectId: () => 'project-1',
    subscribe: () => () => undefined,
  }
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: UploadView }] })
  const root = document.createElement('div')
  const app = createApp(UploadView)
  app.provide(CONTAINER_KEY, container)
  app.use(i18n)
  app.use(router)
  await router.push('/')
  await router.isReady()
  app.mount(root)
  return { app, root, requests, bodies, releaseUpload }
}

// Locate a visible button by the user-facing Chinese action.
function button(root: HTMLElement, label: string) {
  return [...root.querySelectorAll('button')].find(item => item.textContent?.includes(label))
}

describe('dataset and training page', () => {
  it('shows the row while an upload is in progress and makes it ready without training', async () => {
    const { app, root, requests, releaseUpload } = await mountDatasetPage('EMPTY')
    try {
      const input = root.querySelector<HTMLInputElement>('input[type="file"]')!
      const image = new File([new Uint8Array(1024)], 'photo.jpg', { type: 'image/jpeg' })
      Object.defineProperty(image, 'webkitRelativePath', { value: 'set/photo.jpg' })
      Object.defineProperty(input, 'files', { configurable: true, value: [image] })
      input.dispatchEvent(new Event('change', { bubbles: true }))
      await vi.waitFor(() => expect(button(root, '上传 1 张成功图片')?.disabled).toBe(false))
      button(root, '上传 1 张成功图片')!.click()
      await vi.waitFor(() => expect(requests).toContainEqual({ path: '/api/v1/projects/project-1/datasets', method: 'POST' }))
      await vi.waitFor(() => expect(root.textContent).toContain('My photos'))
      expect(root.textContent).toContain('上传中')
      expect(requests.some(request => request.path.endsWith('/training'))).toBe(false)
      releaseUpload()
      await vi.waitFor(() => expect(root.textContent).toContain('未训练'))
      expect(root.textContent).toContain('就绪')
      expect(requests.some(request => request.path.endsWith('/training'))).toBe(false)
    } finally {
      releaseUpload()
      app.unmount()
    }
  })

  it('shows an uploading dataset with its image count and selected size', async () => {
    const { app, root, requests } = await mountDatasetPage('UPLOADING')
    try {
      await vi.waitFor(() => expect(root.textContent).toContain('My photos'))
      expect(root.textContent).toContain('上传中')
      expect(root.textContent).toContain('1')
      expect(root.textContent).toMatch(/1(?:\.0+)?\s*KB/i)
      expect(button(root, '开始训练')).toBeFalsy()
      expect(requests.some(request => request.path.includes('/events'))).toBe(false)
    } finally {
      app.unmount()
    }
  })

  it('shows an untrained dataset and starts training only when the user clicks', async () => {
    const { app, root, requests } = await mountDatasetPage('READY')
    try {
      await vi.waitFor(() => expect(root.textContent).toContain('My photos'))
      expect(root.textContent).toContain('就绪')
      expect(root.textContent).toContain('未训练')
      expect(requests.some(request => request.path.endsWith('/training'))).toBe(false)
      const start = button(root, '开始训练')
      expect(start).toBeTruthy()
      start!.click()
      await vi.waitFor(() => expect(requests).toContainEqual({ path: '/api/v1/datasets/dataset-1/training', method: 'POST' }))
    } finally {
      app.unmount()
    }
  })
})

describe('dataset training entry cloud selection', () => {
  it('submits Aliyun by default from the existing start action', async () => {
    const { app, root, bodies } = await mountDatasetPage('READY')
    try {
      await vi.waitFor(() => expect(root.textContent).toContain('My photos'))
      button(root, '开始训练')!.click()
      await vi.waitFor(() => expect(bodies).toContainEqual({
        path: '/api/v1/datasets/dataset-1/training',
        body: JSON.stringify({ provider: 'ALIYUN' }),
      }))
    } finally {
      app.unmount()
    }
  })

  it('submits the AutoDL selection made for this execution', async () => {
    const { app, root, bodies } = await mountDatasetPage('READY')
    try {
      await vi.waitFor(() => expect(root.textContent).toContain('My photos'))
      const select = root.querySelector('select') as HTMLSelectElement
      select.value = 'AUTODL'
      select.dispatchEvent(new Event('change'))
      await vi.waitFor(() => expect(select.value).toBe('AUTODL'))
      button(root, '开始训练')!.click()
      await vi.waitFor(() => expect(bodies).toContainEqual({
        path: '/api/v1/datasets/dataset-1/training',
        body: JSON.stringify({ provider: 'AUTODL' }),
      }))
    } finally {
      app.unmount()
    }
  })

  it('shows a rejected AutoDL submission without reporting a queued execution', async () => {
    const rejection = 'AutoDL 私有云不可用：未配置访问凭据'
    const { app, root, requests, bodies } = await mountDatasetPage('READY', { trainingRejection: rejection })
    try {
      await vi.waitFor(() => expect(root.textContent).toContain('My photos'))
      const select = root.querySelector('select') as HTMLSelectElement
      select.value = 'AUTODL'
      select.dispatchEvent(new Event('change'))
      button(root, '开始训练')!.click()
      await vi.waitFor(() => expect(root.textContent).toContain(rejection))
      expect(root.textContent).not.toContain('排队中')
      expect(root.textContent).toContain('未训练')
      expect(bodies).toContainEqual({
        path: '/api/v1/datasets/dataset-1/training',
        body: JSON.stringify({ provider: 'AUTODL' }),
      })
      expect(requests.filter(request => request.path === '/api/v1/projects/project-1/datasets')).toHaveLength(1)
    } finally {
      app.unmount()
    }
  })
})
