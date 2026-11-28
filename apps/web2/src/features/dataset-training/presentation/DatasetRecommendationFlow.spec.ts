import { createApp, defineComponent, h, nextTick } from 'vue'
import { describe, expect, it, vi } from 'vitest'
import i18n from '@/app/i18n'
import type { Web2Container } from '@/app/container.types'
import { createJobWatchHub } from '@/features/dataset-training/application/job-watch-hub'
import type { TrainingJobRepository } from '@/features/dataset-training/domain/repositories/training-job.repository'
import { err, ok, type Result } from '@/shared/result'
import { CONTAINER_KEY } from '@/shared/di'
import { DomainError } from '@/shared/domain-error'
import DatasetUploadPanel from './DatasetUploadPanel.vue'

// Build a browser File with the folder metadata supplied by webkitdirectory.
function folderFile(path: string, type = '') {
  const name = path.split('/').at(-1)!
  const file = new File([name], name, { type })
  Object.defineProperty(file, 'webkitRelativePath', { value: path })
  return file
}

// Produce a File-compatible value that makes output validation throw.
function crashingFile(message: string) {
  return new Proxy(new File(['bad output'], 'converted.jpg', { type: 'image/jpeg' }), {
    get(target, property, receiver) {
      if (property === 'name') throw new Error(message)
      return Reflect.get(target, property, receiver)
    },
  })
}

// Resolve conversion results explicitly so the dialog progress is observable.
function deferred<T>() {
  let resolve!: (value: T) => void
  const promise = new Promise<T>(done => { resolve = done })
  return { promise, resolve }
}

// Mount the real panel with fake external ports and select a folder.
async function mountPanel(
  files: File[],
  options: { convertToJpeg?: (file: File) => Promise<Result<File>> } = {},
) {
  const jobs = {
    createDataset: vi.fn(async () => err(new DomainError('UNKNOWN'))),
    completeUpload: vi.fn(),
    deleteDataset: vi.fn(),
    getById: vi.fn(),
  } as unknown as TrainingJobRepository
  const put = vi.fn()
  const convertToJpeg = vi.fn(options.convertToJpeg ?? (async () =>
    ok(new File(['jpeg'], 'converted.jpg', { type: 'image/jpeg' }))))
  const jobWatch = createJobWatchHub({ jobs, events: { subscribe: vi.fn(() => () => undefined) } })
  const container = {
    jobs,
    objectStorage: { put },
    jobWatch,
    imageConversion: { convertToJpeg },
    workspace: { getActiveProjectId: () => 'project-1', subscribe: () => () => undefined },
  } as unknown as Web2Container
  const root = document.createElement('div')
  document.body.append(root)
  const app = createApp(defineComponent(() => () => h(DatasetUploadPanel, { projectId: 'project-1' })))
  app.provide(CONTAINER_KEY, container)
  app.use(i18n)
  app.mount(root)
  const input = root.querySelector<HTMLInputElement>('input[type="file"]')!
  Object.defineProperty(input, 'files', { configurable: true, value: files })
  input.dispatchEvent(new Event('change', { bubbles: true }))
  await nextTick()
  return {
    root,
    jobs,
    put,
    convertToJpeg,
    async cleanup() {
      app.unmount()
      root.remove()
      document.querySelectorAll('.app-sheet-backdrop').forEach((element) => element.remove())
      await nextTick()
    },
  }
}

// Read the visible recommendation preview as label-to-count pairs.
function previewCounts(dialog: HTMLElement) {
  return Object.fromEntries([...dialog.querySelectorAll('.recommendation-preview dl > div')].map((row) =>
    [row.querySelector('dt')?.textContent?.trim(), row.querySelector('dd')?.textContent?.trim()],
  ))
}

describe('dataset recommendation flow', () => {
  it('updates the preview immediately when subfolders are excluded', async () => {
    const view = await mountPanel([
      folderFile('set/root.jpg', 'image/jpeg'),
      folderFile('set/nested/child.jpg', 'image/jpeg'),
      folderFile('set/nested/photo.png', 'image/png'),
      folderFile('set/.DS_Store'),
    ])
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const dialog = document.querySelector('.recommendation-content')!.closest('[role="dialog"]') as HTMLElement
      expect(previewCounts(dialog)).toEqual({
        [i18n.global.t('dataset.recommendationUpload')]: '3',
        [i18n.global.t('dataset.recommendationUnchanged')]: '2',
        [i18n.global.t('dataset.recommendationConvert')]: '1',
        [i18n.global.t('dataset.recommendationIgnored')]: '1',
        [i18n.global.t('dataset.recommendationExcluded')]: '0',
      })

      const subfolders = [...dialog.querySelectorAll<HTMLInputElement>('.recommendation-rule input')]
        .find((input) => input.closest('label')?.textContent?.includes(i18n.global.t('dataset.includeSubfolders')))!
      subfolders.checked = false
      subfolders.dispatchEvent(new Event('change', { bubbles: true }))
      await nextTick()

      expect(subfolders.checked).toBe(false)
      expect(previewCounts(dialog)).toEqual({
        [i18n.global.t('dataset.recommendationUpload')]: '1',
        [i18n.global.t('dataset.recommendationUnchanged')]: '1',
        [i18n.global.t('dataset.recommendationConvert')]: '0',
        [i18n.global.t('dataset.recommendationIgnored')]: '1',
        [i18n.global.t('dataset.recommendationExcluded')]: '2',
      })
    } finally {
      await view.cleanup()
    }
  })

  it('shows only rules that affect a flat folder with a non-JPG image', async () => {
    const view = await mountPanel([folderFile('set/photo.png', 'image/png')])
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const dialog = document.querySelector('.recommendation-content')!.closest('[role="dialog"]') as HTMLElement
      const ruleLabels = [...dialog.querySelectorAll('.recommendation-rule')].map((label) => label.textContent?.trim())
      expect(ruleLabels).toEqual([i18n.global.t('dataset.convertNonJpeg')])
      expect(dialog.querySelector('.recommendation-note')).toBeNull()
    } finally {
      await view.cleanup()
    }
  })

  it('keeps non-image handling fixed and disables processing when no image can be uploaded', async () => {
    const view = await mountPanel([folderFile('set/.DS_Store')])
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const dialog = document.querySelector('.recommendation-content')!.closest('[role="dialog"]') as HTMLElement
      expect(dialog.querySelectorAll('.recommendation-rule')).toHaveLength(0)
      expect(dialog.querySelector('.recommendation-note')?.textContent).toContain(i18n.global.t('dataset.recommendationIgnore'))
      const primary = [...dialog.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.includes(i18n.global.t('dataset.recommendationAccept')))!
      const manual = [...dialog.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.includes(i18n.global.t('dataset.recommendationManual')))!
      expect(primary.disabled).toBe(true)
      expect(manual.disabled).toBe(false)
    } finally {
      await view.cleanup()
    }
  })

  it('shows non-JPG images as not converted and not uploaded when conversion is off', async () => {
    const view = await mountPanel([
      folderFile('set/root.jpg', 'image/jpeg'),
      folderFile('set/photo.png', 'image/png'),
    ])
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const dialog = document.querySelector('.recommendation-content')!.closest('[role="dialog"]') as HTMLElement
      const conversion = [...dialog.querySelectorAll<HTMLInputElement>('.recommendation-rule input')]
        .find((input) => input.closest('label')?.textContent?.includes(i18n.global.t('dataset.convertNonJpeg')))!
      conversion.checked = false
      conversion.dispatchEvent(new Event('change', { bubbles: true }))
      await nextTick()

      expect(previewCounts(dialog)).toEqual({
        [i18n.global.t('dataset.recommendationUpload')]: '1',
        [i18n.global.t('dataset.recommendationUnchanged')]: '1',
        [i18n.global.t('dataset.recommendationConvert')]: '0',
        [i18n.global.t('dataset.recommendationIgnored')]: '0',
        [i18n.global.t('dataset.recommendationExcluded')]: '1',
        [i18n.global.t('dataset.recommendationNotConverted')]: '1',
      })
      expect(view.convertToJpeg).not.toHaveBeenCalled()
    } finally {
      await view.cleanup()
    }
  })

  it('excludes non-JPG images without calling conversion when conversion is off', async () => {
    const view = await mountPanel([
      folderFile('set/root.jpg', 'image/jpeg'),
      folderFile('set/photo.png', 'image/png'),
    ])
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const dialog = document.querySelector('.recommendation-content')!.closest('[role="dialog"]') as HTMLElement
      const conversion = [...dialog.querySelectorAll<HTMLInputElement>('.recommendation-rule input')]
        .find((input) => input.closest('label')?.textContent?.includes(i18n.global.t('dataset.convertNonJpeg')))!
      conversion.checked = false
      conversion.dispatchEvent(new Event('change', { bubbles: true }))
      await nextTick()
      const accept = [...dialog.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.includes(i18n.global.t('dataset.recommendationAccept')))!
      accept.click()

      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).toBeNull())
      const startUpload = [...view.root.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === i18n.global.t('dataset.uploadSuccessfulImages', { count: 1 }))!
      await vi.waitFor(() => expect(startUpload.disabled).toBe(false))
      expect(view.convertToJpeg).not.toHaveBeenCalled()
      expect(view.root.querySelector('.dataset-archive-summary')?.textContent)
        .toContain('未转换，不上传 1 张图片')
      const photoRow = [...view.root.querySelectorAll('.dataset-detail-row')]
        .find((row) => row.textContent?.includes('photo.png'))!
      expect(photoRow.textContent).toContain(i18n.global.t('dataset.recommendationNotConverted'))
      expect(photoRow.textContent).not.toContain(i18n.global.t('dataset.conversionFailed'))
    } finally {
      await view.cleanup()
    }
  })

  it('enters the manual branch without processing or opening the folder picker', async () => {
    const view = await mountPanel([
      folderFile('set/root.jpg', 'image/jpeg'),
      folderFile('set/photo.png', 'image/png'),
    ])
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const input = view.root.querySelector<HTMLInputElement>('input[type="file"]')!
      const inputClick = vi.spyOn(input, 'click')
      const manual = [...document.querySelectorAll<HTMLButtonElement>('[role="dialog"] button')]
        .find((button) => button.textContent?.includes(i18n.global.t('dataset.recommendationManual')))!
      expect(manual.disabled).toBe(false)
      manual.click()
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).toBeNull())
      expect(view.root.textContent).toContain(i18n.global.t('dataset.folderSelected', { name: 'set' }))
      expect(view.root.textContent).toContain('请整理后重新选择文件夹')
      const reselect = [...view.root.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === i18n.global.t('dataset.reselectFolder'))!
      expect(reselect).toBeDefined()
      expect(inputClick).not.toHaveBeenCalled()
      expect(view.convertToJpeg).not.toHaveBeenCalled()
      expect(view.jobs.createDataset).not.toHaveBeenCalled()
      expect(view.put).not.toHaveBeenCalled()

      reselect.click()
      expect(inputClick).toHaveBeenCalledOnce()
      expect(view.convertToJpeg).not.toHaveBeenCalled()
      expect(view.jobs.createDataset).not.toHaveBeenCalled()
      expect(view.put).not.toHaveBeenCalled()
    } finally {
      await view.cleanup()
    }
  })

  it.each(['close button', 'Escape', 'backdrop'])('enters the manual branch when %s dismisses the dialog', async (dismissal) => {
    const view = await mountPanel([
      folderFile('set/root.jpg', 'image/jpeg'),
      folderFile('set/photo.png', 'image/png'),
    ])
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const input = view.root.querySelector<HTMLInputElement>('input[type="file"]')!
      const inputClick = vi.spyOn(input, 'click')
      if (dismissal === 'close button') {
        document.querySelector<HTMLButtonElement>(`[role="dialog"] button[aria-label="${i18n.global.t('common.close')}"]`)!.click()
      } else if (dismissal === 'Escape') {
        document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
      } else {
        document.querySelector<HTMLElement>('.app-sheet-backdrop')!.click()
      }

      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).toBeNull())
      expect(view.root.textContent).toContain('请整理后重新选择文件夹')
      expect([...view.root.querySelectorAll('button')]
        .some((button) => button.textContent?.trim() === i18n.global.t('dataset.reselectFolder'))).toBe(true)
      expect(inputClick).not.toHaveBeenCalled()
      expect(view.convertToJpeg).not.toHaveBeenCalled()
      expect(view.jobs.createDataset).not.toHaveBeenCalled()
      expect(view.put).not.toHaveBeenCalled()
    } finally {
      await view.cleanup()
    }
  })

  it('keeps the dialog open with determinate progress, then shows the successful upload result', async () => {
    const firstConversion = deferred<Result<File>>()
    const secondConversion = deferred<Result<File>>()
    const convertToJpeg = vi.fn()
      .mockImplementationOnce(() => firstConversion.promise)
      .mockImplementationOnce(() => secondConversion.promise)
    const view = await mountPanel([
      folderFile('set/root.jpg', 'image/jpeg'),
      folderFile('set/first.png', 'image/png'),
      folderFile('set/second.webp', 'image/webp'),
      folderFile('set/nested/third.png', 'image/png'),
    ], { convertToJpeg })
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const dialog = document.querySelector<HTMLElement>('[role="dialog"]')!
      const subfolders = [...dialog.querySelectorAll<HTMLInputElement>('.recommendation-rule input')]
        .find((input) => input.closest('label')?.textContent?.includes(i18n.global.t('dataset.includeSubfolders')))!
      subfolders.checked = false
      subfolders.dispatchEvent(new Event('change', { bubbles: true }))
      await nextTick()
      const accept = [...dialog.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.includes(i18n.global.t('dataset.recommendationAccept')))!
      accept.click()

      await vi.waitFor(() => expect(dialog.textContent).toContain(i18n.global.t('dataset.recommendationProgress', { current: 0, total: 2 })))
      expect(dialog.querySelector('[role="progressbar"]')?.getAttribute('aria-valuenow')).toBe('0')
      expect(dialog.querySelector('fieldset')?.disabled).toBe(true)
      expect([...dialog.querySelectorAll<HTMLButtonElement>('button')].every((button) => button.disabled)).toBe(true)
      document.querySelector<HTMLElement>('.app-sheet-backdrop')!.click()
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
      expect(document.querySelector('.recommendation-content')).not.toBeNull()

      firstConversion.resolve(ok(new File(['first'], 'first.jpg', { type: 'image/jpeg' })))
      await vi.waitFor(() => expect(dialog.textContent).toContain(i18n.global.t('dataset.recommendationProgress', { current: 1, total: 2 })))
      expect(dialog.querySelector('[role="progressbar"]')?.getAttribute('aria-valuenow')).toBe('50')

      secondConversion.resolve(ok(new File(['second'], 'second.jpg', { type: 'image/jpeg' })))
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).toBeNull())
      expect(view.root.querySelector('.dataset-archive-summary')?.textContent).toContain('保留原文件 1 张，转换成功 2 张')
      expect(view.root.querySelectorAll('.dataset-detail-row')).toHaveLength(4)
      const upload = [...view.root.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === i18n.global.t('dataset.uploadSuccessfulImages', { count: 3 }))!
      await vi.waitFor(() => expect(upload.disabled).toBe(false))
      expect(convertToJpeg).toHaveBeenCalledTimes(2)
      expect(view.jobs.createDataset).not.toHaveBeenCalled()
    } finally {
      await view.cleanup()
    }
  })

  it('shows only the processing state when the selected plan needs no conversion', async () => {
    const view = await mountPanel([
      folderFile('set/root.jpg', 'image/jpeg'),
      folderFile('set/nested/child.jpg', 'image/jpeg'),
    ])
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const accept = [...document.querySelectorAll<HTMLButtonElement>('[role="dialog"] button')]
        .find((button) => button.textContent?.includes(i18n.global.t('dataset.recommendationAccept')))!
      accept.click()
      await nextTick()

      const dialog = document.querySelector<HTMLElement>('[role="dialog"]')!
      expect(dialog.textContent).toContain(i18n.global.t('common.processing'))
      expect(dialog.querySelector('[role="progressbar"]')).toBeNull()

      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).toBeNull())
      expect(view.convertToJpeg).not.toHaveBeenCalled()
      expect(view.root.querySelector('.dataset-archive-summary')?.textContent).toContain('保留原文件 2 张，转换成功 0 张')
      expect(view.root.querySelectorAll('.dataset-detail-row')).toHaveLength(2)
      const upload = [...view.root.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === i18n.global.t('dataset.uploadSuccessfulImages', { count: 2 }))!
      await vi.waitFor(() => expect(upload.disabled).toBe(false))
    } finally {
      await view.cleanup()
    }
  })

  it('keeps the manual branch unchanged when reselection is cancelled', async () => {
    const view = await mountPanel([
      folderFile('set/root.jpg', 'image/jpeg'),
      folderFile('set/photo.png', 'image/png'),
    ])
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const manual = [...document.querySelectorAll<HTMLButtonElement>('[role="dialog"] button')]
        .find((button) => button.textContent?.includes(i18n.global.t('dataset.recommendationManual')))!
      manual.click()
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).toBeNull())

      const input = view.root.querySelector<HTMLInputElement>('input[type="file"]')!
      Object.defineProperty(input, 'files', { configurable: true, value: [] })
      input.dispatchEvent(new Event('change', { bubbles: true }))
      await nextTick()

      expect(view.root.textContent).toContain(i18n.global.t('dataset.folderSelected', { name: 'set' }))
      expect(view.root.textContent).toContain('请整理后重新选择文件夹')
      expect([...view.root.querySelectorAll('button')]
        .some((button) => button.textContent?.trim() === i18n.global.t('dataset.reselectFolder'))).toBe(true)
      expect(view.convertToJpeg).not.toHaveBeenCalled()
      expect(view.jobs.createDataset).not.toHaveBeenCalled()
    } finally {
      await view.cleanup()
    }
  })

  it('keeps the direct path for a flat folder containing only JPG and JPEG images', async () => {
    const view = await mountPanel([
      folderFile('set/root.jpg', 'image/jpeg'),
      folderFile('set/other.jpeg', 'image/jpeg'),
    ])
    try {
      await vi.waitFor(() => expect(view.root.querySelector('.dataset-archive-summary')).not.toBeNull())
      expect(document.querySelector('.recommendation-content')).toBeNull()
      const startUpload = [...view.root.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === i18n.global.t('dataset.uploadSuccessfulImages', { count: 2 }))!
      expect(startUpload.disabled).toBe(false)
      expect(view.root.querySelector('.dataset-archive-summary')?.textContent).toContain('可上传 2 张图片')
      expect(view.convertToJpeg).not.toHaveBeenCalled()
      expect(view.jobs.createDataset).not.toHaveBeenCalled()
    } finally {
      await view.cleanup()
    }
  })

  it('closes after partial conversion failure, lists failures first, preserves results on cancel, and uploads successes', async () => {
    const convertToJpeg = vi.fn(async (file: File) => file.name === 'z-fail.png'
      ? err<File>(new DomainError('DATASET_CONVERSION_FAILED'))
      : ok(new File(['converted'], file.name.replace(/\.[^.]+$/, '.jpg'), { type: 'image/jpeg' })))
    const view = await mountPanel([
      folderFile('set/a-ok.jpg', 'image/jpeg'),
      folderFile('set/c-ok.webp', 'image/webp'),
      folderFile('set/z-fail.png', 'image/png'),
    ], { convertToJpeg })
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const accept = [...document.querySelectorAll<HTMLButtonElement>('[role="dialog"] button')]
        .find((button) => button.textContent?.includes(i18n.global.t('dataset.recommendationAccept')))!
      accept.click()

      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).toBeNull())
      expect(view.root.querySelector('.dataset-archive-summary')?.textContent).toContain('转换失败跳过 1 张图片')
      expect([...view.root.querySelectorAll('.dataset-detail-row')].map((row) => row.textContent))
        .toEqual([
          expect.stringContaining('z-fail.png'),
          expect.stringContaining('a-ok.jpg'),
          expect.stringContaining('c-ok.webp'),
        ])

      const input = view.root.querySelector<HTMLInputElement>('input[type="file"]')!
      const inputClick = vi.spyOn(input, 'click')
      const reselect = [...view.root.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === i18n.global.t('dataset.reselectFolder'))!
      expect(reselect).toBeDefined()
      reselect.click()
      expect(inputClick).toHaveBeenCalledOnce()
      expect(document.querySelector('.recommendation-content')).toBeNull()

      Object.defineProperty(input, 'files', { configurable: true, value: [] })
      input.dispatchEvent(new Event('change', { bubbles: true }))
      await nextTick()

      expect(view.root.querySelector('.dataset-archive-summary')?.textContent).toContain('转换失败跳过 1 张图片')
      expect([...view.root.querySelectorAll('.dataset-detail-row')].map((row) => row.textContent))
        .toEqual([
          expect.stringContaining('z-fail.png'),
          expect.stringContaining('a-ok.jpg'),
          expect.stringContaining('c-ok.webp'),
        ])

      const upload = [...view.root.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === i18n.global.t('dataset.uploadSuccessfulImages', { count: 2 }))!
      expect(upload.disabled).toBe(false)
      upload.click()
      await vi.waitFor(() => expect(view.jobs.createDataset).toHaveBeenCalledOnce())
      const createDataset = vi.mocked(view.jobs.createDataset)
      const archive = createDataset.mock.calls[0]![1]
      expect(archive.files.map((file) => file.originalName)).toEqual(['a-ok.jpg', 'c-ok.webp'])
      expect(archive.manifest.files.map((file) => file.originalName)).toEqual(['a-ok.jpg', 'c-ok.webp'])
    } finally {
      await view.cleanup()
    }
  })

  it('keeps the dialog open with a retry action after a processing error, then retries successfully', async () => {
    const convertToJpeg = vi.fn()
      .mockResolvedValueOnce(ok(crashingFile('conversion process crashed')))
      .mockResolvedValueOnce(ok(new File(['converted'], 'photo.jpg', { type: 'image/jpeg' })))
    const view = await mountPanel([
      folderFile('set/root.jpg', 'image/jpeg'),
      folderFile('set/photo.png', 'image/png'),
    ], { convertToJpeg })
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const accept = [...document.querySelectorAll<HTMLButtonElement>('[role="dialog"] button')]
        .find((button) => button.textContent?.includes(i18n.global.t('dataset.recommendationAccept')))!
      accept.click()

      await vi.waitFor(() => expect(document.querySelector('[role="alert"]')?.textContent)
        .toContain('conversion process crashed'))
      const dialog = document.querySelector<HTMLElement>('[role="dialog"]')!
      const retry = [...dialog.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === i18n.global.t('dataset.recommendationRetry'))!
      const manual = [...dialog.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.includes(i18n.global.t('dataset.recommendationManual')))!
      expect(retry.disabled).toBe(false)
      expect(manual.disabled).toBe(false)

      retry.click()
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).toBeNull())
      expect(view.root.querySelector('.dataset-archive-summary')?.textContent).toContain('转换成功 1 张')
      expect(convertToJpeg).toHaveBeenCalledTimes(2)
    } finally {
      await view.cleanup()
    }
  })

  it('shows a scan error without a recommendation dialog and allows reselecting the folder', async () => {
    const view = await mountPanel([new File(['image'], 'orphan.jpg', { type: 'image/jpeg' })])
    try {
      await vi.waitFor(() => expect(view.root.querySelector('.upload-error')?.textContent)
        .toContain(i18n.global.t('errors.DATASET_PATH_UNAVAILABLE')))
      expect(document.querySelector('.recommendation-content')).toBeNull()

      const input = view.root.querySelector<HTMLInputElement>('input[type="file"]')!
      const inputClick = vi.spyOn(input, 'click')
      const reselect = [...view.root.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === i18n.global.t('dataset.reselectFolder'))!
      expect(reselect).toBeDefined()
      reselect.click()
      expect(inputClick).toHaveBeenCalledOnce()
      expect(document.querySelector('.recommendation-content')).toBeNull()

      Object.defineProperty(input, 'files', { configurable: true, value: [] })
      input.dispatchEvent(new Event('change', { bubbles: true }))
      await nextTick()
      expect(view.root.querySelector('.upload-error')?.textContent)
        .toContain(i18n.global.t('errors.DATASET_PATH_UNAVAILABLE'))
    } finally {
      await view.cleanup()
    }
  })

  it('keeps the dialog open after every conversion fails, then closes on a successful retry', async () => {
    let conversionCount = 0
    const convertToJpeg = vi.fn(async (file: File) => {
      conversionCount += 1
      if (conversionCount <= 2) return err<File>(new DomainError('DATASET_CONVERSION_FAILED'))
      return ok(new File(['converted'], file.name.replace(/\.[^.]+$/, '.jpg'), { type: 'image/jpeg' }))
    })
    const view = await mountPanel([
      folderFile('set/one.png', 'image/png'),
      folderFile('set/two.webp', 'image/webp'),
    ], { convertToJpeg })
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const accept = [...document.querySelectorAll<HTMLButtonElement>('[role="dialog"] button')]
        .find((button) => button.textContent?.includes(i18n.global.t('dataset.recommendationAccept')))!
      accept.click()

      await vi.waitFor(() => expect(document.querySelector('[role="alert"]')?.textContent)
        .toContain(i18n.global.t('dataset.recommendationError')))
      const dialog = document.querySelector<HTMLElement>('[role="dialog"]')!
      const retry = [...dialog.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === i18n.global.t('dataset.recommendationRetry'))!
      const manual = [...dialog.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.includes(i18n.global.t('dataset.recommendationManual')))!
      expect(retry.disabled).toBe(false)
      expect(manual.disabled).toBe(false)
      expect(view.root.querySelector('.dataset-archive-summary')).toBeNull()
      expect(view.jobs.createDataset).not.toHaveBeenCalled()
      expect(view.put).not.toHaveBeenCalled()

      retry.click()
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).toBeNull())
      expect(view.root.querySelector('.dataset-archive-summary')?.textContent).toContain('转换成功 2 张')
      const upload = [...view.root.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === i18n.global.t('dataset.uploadSuccessfulImages', { count: 2 }))!
      await vi.waitFor(() => expect(upload.disabled).toBe(false))
      expect(convertToJpeg).toHaveBeenCalledTimes(4)
      expect(view.jobs.createDataset).not.toHaveBeenCalled()
      expect(view.put).not.toHaveBeenCalled()
    } finally {
      await view.cleanup()
    }
  })

  it('shows one dialog with real classifications, recommended defaults, and expected counts', async () => {
    const view = await mountPanel([
      folderFile('set/root.jpg', 'image/jpeg'),
      folderFile('set/nested/child.jpg', 'image/jpeg'),
      folderFile('set/photo.png', 'image/png'),
      folderFile('set/.DS_Store'),
    ])
    try {
      await vi.waitFor(() => expect(document.querySelector('.recommendation-content')).not.toBeNull())
      const dialogs = document.querySelectorAll('[role="dialog"]')
      expect(dialogs).toHaveLength(1)
      const dialog = dialogs[0] as HTMLElement
      expect(dialog.textContent).toContain(i18n.global.t('dataset.jpgClassification', { count: 2 }))
      expect(dialog.textContent).toContain(i18n.global.t('dataset.nonJpgClassification', { count: 1 }))
      expect(dialog.textContent).toContain(i18n.global.t('dataset.nonImageClassification', { count: 1 }))

      const rules = dialog.querySelectorAll<HTMLInputElement>('.recommendation-rule input')
      expect(rules).toHaveLength(2)
      expect([...rules].every((rule) => rule.checked)).toBe(true)
      expect(dialog.textContent).toContain(i18n.global.t('dataset.includeSubfolders'))
      expect(dialog.textContent).toContain(i18n.global.t('dataset.convertNonJpeg'))
      expect(dialog.textContent).toContain(i18n.global.t('dataset.recommendationIgnore'))
      expect(previewCounts(dialog)).toEqual({
        [i18n.global.t('dataset.recommendationUpload')]: '3',
        [i18n.global.t('dataset.recommendationUnchanged')]: '2',
        [i18n.global.t('dataset.recommendationConvert')]: '1',
        [i18n.global.t('dataset.recommendationIgnored')]: '1',
        [i18n.global.t('dataset.recommendationExcluded')]: '0',
      })
    } finally {
      await view.cleanup()
    }
  })
})
