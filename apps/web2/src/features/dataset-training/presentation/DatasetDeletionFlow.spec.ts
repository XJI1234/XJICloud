import { createApp } from 'vue'
import { describe, expect, it, vi } from 'vitest'
import { createWeb2Container } from '@/app/create-container'
import i18n from '@/app/i18n'
import { CONTAINER_KEY } from '@/shared/di'
import TrainingJobPanel from './TrainingJobPanel.vue'

// Exercise the user's delete and retry actions through the HTTP repository.
describe('dataset deletion', () => {
  it('keeps the dataset visible and shows the error until retry succeeds', async () => {
    let deleted = false
    let deleteCalls = 0
    const fetchImpl = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const path = new URL(String(input), 'http://local.test').pathname
      if (path === '/api/v1/projects/p1/datasets' && !init?.method) {
        const data = deleted ? [] : [{ id: 'd1', projectId: 'p1', name: 'Photos', status: 'READY',
          imageCount: 1, sizeBytes: 42, createdAt: '2026-01-01T00:00:00Z', job: null }]
        return new Response(JSON.stringify({ success: true, data }), { status: 200 })
      }
      if (path === '/api/v1/datasets/d1' && init?.method === 'DELETE') {
        deleteCalls++
        if (deleteCalls === 1) return new Response(JSON.stringify({ success: false, message: 'storage unavailable' }), { status: 500 })
        deleted = true
        return new Response(JSON.stringify({ success: true, data: null }), { status: 200 })
      }
      return new Response(JSON.stringify({ success: false, message: 'unexpected request' }), { status: 404 })
    })
    const container = createWeb2Container({ baseUrl: 'http://local.test', fetchImpl: fetchImpl as typeof fetch })
    const root = document.createElement('div')
    const app = createApp(TrainingJobPanel, { projectId: 'p1' })
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true)
    app.provide(CONTAINER_KEY, container)
    app.use(i18n)
    app.mount(root)
    try {
      await vi.waitFor(() => expect(root.textContent).toContain('Photos'))
      const deleteButton = () => [...root.querySelectorAll('article button')]
        .find(item => item.textContent?.trim() === String(i18n.global.t('training.deleteRecord')))
      expect(deleteButton()).toBeTruthy()
      deleteButton()!.click()
      await vi.waitFor(() => expect(root.querySelector('.upload-error')?.textContent).toBeTruthy())
      expect(root.textContent).toContain('Photos')
      expect(deleteCalls).toBe(1)
      expect(deleteButton()?.disabled).toBe(false)
      deleteButton()!.click()
      await vi.waitFor(() => expect(root.textContent).not.toContain('Photos'))
      expect(deleteCalls).toBe(2)
    } finally {
      confirm.mockRestore()
      app.unmount()
      root.remove()
    }
  })
})
