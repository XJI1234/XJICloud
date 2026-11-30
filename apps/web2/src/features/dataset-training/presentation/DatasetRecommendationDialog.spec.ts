import { createApp, nextTick } from 'vue'
import { describe, expect, it, vi } from 'vitest'
import i18n from '@/app/i18n'
import DatasetRecommendationDialog from './DatasetRecommendationDialog.vue'

const counts = { upload: 95, unchanged: 95, convert: 5, ignored: 1, excluded: 0 }

// Mount the dialog with isolated user actions and a stable result fixture.
async function mount(props: Record<string, unknown> = {}) {
  const root = document.createElement('div')
  document.body.append(root)
  const accept = vi.fn(), manual = vi.fn(), retry = vi.fn(), includeSubfolders = vi.fn(), convertNonJpeg = vi.fn()
  const app = createApp(DatasetRecommendationDialog, {
    visible: true,
    counts,
    onAccept: accept,
    onManual: manual,
    onRetry: retry,
    'onUpdate:includeSubfolders': includeSubfolders,
    'onUpdate:convertNonJpeg': convertNonJpeg,
    ...props,
  })
  app.use(i18n)
  app.mount(root)
  await nextTick()
  await nextTick()
  return {
    root,
    app,
    accept,
    manual,
    retry,
    includeSubfolders,
    convertNonJpeg,
    dialog: () => document.querySelector<HTMLElement>('[role="dialog"]')!,
    backdrop: () => document.querySelector<HTMLElement>('.app-sheet-backdrop')!,
  }
}

// Remove a mounted dialog and its Teleport target.
function cleanup(view: Awaited<ReturnType<typeof mount>>) {
  view.app.unmount()
  view.root.remove()
}

describe('dataset recommendation dialog shell', () => {
  it('shows an accessible hierarchy, emits rule updates, and accepts the plan', async () => {
    const view = await mount()
    try {
      const dialog = view.dialog()
      const labelId = dialog.getAttribute('aria-labelledby')!
      expect(dialog.getAttribute('aria-modal')).toBe('true')
      expect(document.getElementById(labelId)?.textContent).toContain('按推荐方案处理此文件夹')
      expect(dialog.textContent).toContain('预计上传')
      expect(dialog.textContent).toContain('95')
      expect(dialog.textContent).toContain('非图片文件固定忽略')

      const rules = dialog.querySelectorAll<HTMLInputElement>('.recommendation-rule input')
      rules[0]!.checked = false
      rules[0]!.dispatchEvent(new Event('change'))
      rules[1]!.checked = false
      rules[1]!.dispatchEvent(new Event('change'))
      expect(view.includeSubfolders).toHaveBeenCalledWith(false)
      expect(view.convertNonJpeg).toHaveBeenCalledWith(false)

      const primary = [...dialog.querySelectorAll('button')].find(button => button.textContent?.includes('按此方案处理'))!
      primary.click()
      expect(view.accept).toHaveBeenCalledOnce()
    } finally {
      cleanup(view)
    }
  })

  it('shows determinate progress, blocks dismissal while busy, and allows manual exit after an error', async () => {
    const progress = await mount({ state: 'progress', progress: { current: 9, total: 5 } })
    try {
      const meter = progress.dialog().querySelector('[role=progressbar]')!
      expect(meter.getAttribute('aria-valuenow')).toBe('100')
      expect(meter.getAttribute('aria-label')).toContain('正在转换 9 / 5')
      progress.backdrop().click()
      expect(progress.manual).not.toHaveBeenCalled()
    } finally {
      cleanup(progress)
    }

    const busy = await mount({ state: 'processing' })
    try {
      expect(busy.dialog().textContent).toContain('处理中')
      expect(busy.dialog().querySelector('[role=progressbar]')).toBeNull()
      busy.backdrop().click()
      expect(busy.manual).not.toHaveBeenCalled()
    } finally {
      cleanup(busy)
    }

    const error = await mount({ state: 'error', error: '网络错误' })
    try {
      expect(error.dialog().querySelector('[role=alert]')?.textContent).toContain('网络错误')
      expect(error.dialog().getAttribute('aria-busy')).not.toBe('true')
      ;[...error.dialog().querySelectorAll('button')].find(button => button.textContent?.includes('重试'))!.click()
      expect(error.retry).toHaveBeenCalledOnce()
      ;[...error.dialog().querySelectorAll('button')].find(button => button.textContent?.includes('我要自己整理'))!.click()
      expect(error.manual).toHaveBeenCalledOnce()
    } finally {
      cleanup(error)
    }
  })

  it('disables the primary action when no image can be uploaded', async () => {
    const view = await mount({ counts: { ...counts, upload: 0 } })
    try {
      const primary = [...view.dialog().querySelectorAll('button')].find(button => button.textContent?.includes('按此方案处理')) as HTMLButtonElement
      expect(primary.disabled).toBe(true)
    } finally {
      cleanup(view)
    }
  })
})
