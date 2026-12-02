import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import { describe, expect, it, vi } from 'vitest'
import i18n from '@/app/i18n'
import type { Web2Container } from '@/app/container.types'
import { createJobWatchHub } from '@/features/dataset-training/application/job-watch-hub'
import type { DatasetRow, TrainingJob } from '@/features/dataset-training/domain/entities/training-job.entity'
import type { TrainingJobRepository } from '@/features/dataset-training/domain/repositories/training-job.repository'
import { err, ok, type Result } from '@/shared/result'
import { DomainError } from '@/shared/domain-error'
import { CONTAINER_KEY } from '@/shared/di'
import TrainingJobPanel from './TrainingJobPanel.vue'

function job(id: string, projectId: string): TrainingJob {
  return {
    id,
    projectId,
    name: id,
    status: 'COMPLETED',
    progress: 100,
    stage: 'done',
    message: null,
    downloadUrl: null,
    errorMessage: null,
    createdAt: '2026-10-18T09:00:00Z',
    computeStatus: 'SUCCEEDED',
    cloudStatus: 'TERMINATED',
    computeStatusReason: null,
    cancellationPending: false,
    cleanupPending: false,
    updatedAt: '2026-10-18T09:00:00Z',
  }
}

// Wrap a training job in the dataset row shown to the user.
function dataset(trainingJob: TrainingJob): DatasetRow {
  return { id: 'dataset-' + trainingJob.id, projectId: trainingJob.projectId, name: trainingJob.name,
    status: 'READY', imageCount: 1, sizeBytes: 1024, createdAt: trainingJob.createdAt,
    updatedAt: trainingJob.updatedAt, job: trainingJob }
}

function deferred<T>() {
  let resolve!: (value: T) => void
  const promise = new Promise<T>((resolvePromise) => {
    resolve = resolvePromise
  })
  return { promise, resolve }
}

async function flushPromises() {
  await Promise.resolve()
  await Promise.resolve()
  await nextTick()
}

describe('TrainingJobPanel project loading', () => {
  it('does not replace the new project jobs with a late response from the old project', async () => {
    const oldProjectResponse = deferred<Result<DatasetRow[]>>()
    const newProjectResponse = deferred<Result<DatasetRow[]>>()
    const listDatasets = vi.fn((projectId: string) =>
      projectId === 'project-old' ? oldProjectResponse.promise : newProjectResponse.promise,
    )
    const jobs = {
      listDatasets,
      getById: async () => ok(job('job-1', 'project-old')),
      cancel: async () => ok(job('job-1', 'project-old')),
    } as unknown as TrainingJobRepository
    const jobWatch = createJobWatchHub({
      jobs,
      events: { subscribe: () => () => undefined },
    })
    const container = {
      jobs,
      objectStorage: { put: async () => undefined },
      jobWatch,
    } as unknown as Web2Container
    const projectId = ref<string | null>('project-old')
    const root = document.createElement('div')
    const app = createApp(defineComponent(() => () =>
      h(TrainingJobPanel, { projectId: projectId.value }),
    ))
    app.provide(CONTAINER_KEY, container)
    app.use(i18n)
    app.mount(root)

    try {
      await flushPromises()
      projectId.value = 'project-new'
      await nextTick()
      await flushPromises()
      newProjectResponse.resolve(ok([dataset(job('new-job', 'project-new'))]))
      await flushPromises()
      oldProjectResponse.resolve(ok([dataset(job('old-job', 'project-old'))]))
      await flushPromises()

      expect(listDatasets).toHaveBeenNthCalledWith(1, 'project-old')
      expect(listDatasets).toHaveBeenNthCalledWith(2, 'project-new')
      expect(jobWatch.jobs().map(({ id }) => id)).toEqual(['new-job'])
    } finally {
      app.unmount()
      root.remove()
    }
  })
})

function lifecycleJob(
  status: TrainingJob['status'],
  lifecycle: Pick<TrainingJob, 'cancellationPending' | 'cleanupPending'>,
): TrainingJob {
  return {
    ...job('job-1', 'project-1'),
    status,
    progress: status === 'RUNNING' ? 35 : 0,
    stage: status === 'RUNNING' ? 'training' : 'queued',
    ...lifecycle,
  }
}

async function mountPanelWithJob(trainingJob: TrainingJob) {
  const jobs = {
    listDatasets: async () => ok([dataset(trainingJob)]),
    getById: async () => ok(trainingJob),
    cancel: vi.fn(async () => ok({
      ...trainingJob,
      status: 'CANCELLED' as const,
      cancellationPending: true,
      cleanupPending: true,
    })),
    deleteDataset: vi.fn(async () => ok(undefined)),
  } as unknown as TrainingJobRepository
  const jobWatch = createJobWatchHub({
    jobs,
    events: { subscribe: () => () => undefined },
  })
  const container = {
    jobs,
    objectStorage: { put: async () => undefined },
    jobWatch,
  } as unknown as Web2Container
  const root = document.createElement('div')
  const app = createApp(defineComponent(() => () =>
    h(TrainingJobPanel, { projectId: 'project-1' }),
  ))
  app.provide(CONTAINER_KEY, container)
  app.use(i18n)
  app.mount(root)
  await flushPromises()

  return { app, root, jobs }
}

// Find the requested action in the row for this dataset.
function jobActionButton(root: HTMLElement, action: 'cancel' | 'delete'): HTMLButtonElement {
  const rows = [...root.querySelectorAll('article')].filter(row => row.querySelector('strong')?.textContent?.trim() === 'job-1')
  expect(rows).toHaveLength(1)
  const label = String(i18n.global.t(action === 'cancel' ? 'training.cancelRecord' : 'training.deleteRecord'))
  const buttons = [...rows[0].querySelectorAll('button')].filter(button => button.textContent?.trim() === label)
  expect(buttons).toHaveLength(1)
  return buttons[0]
}

describe('TrainingJobPanel cleanup presentation', () => {
  it.each(['QUEUED', 'RUNNING'] as const)(
    'lets the user cancel an active %s job with cleanupPending resources',
    async (status) => {
      const item = lifecycleJob(status, { cancellationPending: false, cleanupPending: true })
      const { app, root, jobs } = await mountPanelWithJob(item)
      const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true)

      try {
        const button = jobActionButton(root, 'cancel')
        expect(button.disabled).toBe(false)
        expect(button.textContent?.trim()).toBe(String(i18n.global.t('training.cancelRecord')))
        expect(root.textContent).not.toContain(String(i18n.global.t('training.cleanupPending')))

        button.click()
        await vi.waitFor(() => expect(jobs.cancel).toHaveBeenCalledWith('job-1'))
      } finally {
        confirm.mockRestore()
        app.unmount()
        root.remove()
      }
    },
  )

  it.each([
    {
      name: 'accepted cancellation',
      status: 'CANCELLED' as const,
      lifecycle: { cancellationPending: true, cleanupPending: true },
      visibleMessage: 'training.cancellationPending',
    },
    {
      name: 'terminal cleanup',
      status: 'FAILED' as const,
      lifecycle: { cancellationPending: false, cleanupPending: true },
      visibleMessage: 'training.cleanupPending',
    },
  ])('disables mutation and shows the $name state', async ({ status, lifecycle, visibleMessage }) => {
    const { app, root } = await mountPanelWithJob(lifecycleJob(status, lifecycle))

    try {
      expect(jobActionButton(root, 'delete').disabled).toBe(true)
      expect(root.textContent).toContain(String(i18n.global.t(visibleMessage)))
    } finally {
      app.unmount()
      root.remove()
    }
  })
})

// Late mutation results must leave the next project and its observers untouched.
describe('TrainingJobPanel mutation ownership', () => {
  // Exercise both user actions through the mounted panel and real composable.
  it.each(['cancel', 'delete'] as const)(
    'does not restore old project jobs after unmount during pending %s',
    async (action) => {
      const oldJob = lifecycleJob(action === 'cancel' ? 'RUNNING' : 'COMPLETED', {
        cancellationPending: false,
        cleanupPending: false,
      })
      const staleJob = { ...oldJob, status: 'CANCELLED' as const, cleanupPending: true }
      const cancelResponse = deferred<Result<TrainingJob>>()
      const deleteResponse = deferred<Result<void>>()
      const listDatasets = vi.fn<NonNullable<TrainingJobRepository['listDatasets']>>()
        .mockResolvedValueOnce(ok([dataset(oldJob)]))
        .mockResolvedValue(ok([dataset(staleJob)]))
      const cancel = vi.fn<TrainingJobRepository['cancel']>(() => cancelResponse.promise)
      const deleteDataset = vi.fn<NonNullable<TrainingJobRepository['deleteDataset']>>(() => deleteResponse.promise)
      const jobs = {
        listDatasets,
        getById: async () => ok(staleJob),
        cancel,
        deleteDataset,
      } as unknown as TrainingJobRepository
      const unsubscribe = vi.fn()
      const subscribe = vi.fn(() => unsubscribe)
      const jobWatch = createJobWatchHub({ jobs, events: { subscribe } })
      const container = { jobs, jobWatch } as unknown as Web2Container
      const root = document.createElement('div')
      const app = createApp(TrainingJobPanel, { projectId: 'project-1' })
      app.provide(CONTAINER_KEY, container)
      app.use(i18n)
      const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true)
      app.mount(root)
      let mounted = true

      try {
        await flushPromises()
        jobActionButton(root, action).click()
        await flushPromises()
        expect(action === 'cancel' ? cancel : deleteDataset).toHaveBeenCalledWith(action === 'cancel' ? 'job-1' : 'dataset-job-1')

        app.unmount()
        mounted = false
        const nextProjectJob = job('next-job', 'project-next')
        jobWatch.replaceAll([nextProjectJob])
        const subscriptionsAfterUnmount = subscribe.mock.calls.length

        cancelResponse.resolve(ok(staleJob))
        deleteResponse.resolve(ok(undefined))
        await flushPromises()
        await flushPromises()

        expect(jobWatch.jobs()).toEqual([nextProjectJob])
        expect(listDatasets).toHaveBeenCalledTimes(1)
        expect(subscribe).toHaveBeenCalledTimes(subscriptionsAfterUnmount)
      } finally {
        confirm.mockRestore()
        if (mounted) app.unmount()
        jobWatch.clear()
        root.remove()
      }
    },
  )
})

// A dataset that has been uploaded but never trained: the start action is available.
function untrainedDataset(id = 'dataset-1'): DatasetRow {
  return {
    id,
    projectId: 'project-1',
    name: id,
    status: 'READY',
    imageCount: 1,
    sizeBytes: 1024,
    createdAt: '2026-10-18T09:00:00Z',
    updatedAt: '2026-10-18T09:00:00Z',
    job: null,
  }
}

// Mount the panel through the real composable with an isolated training repository.
async function mountTrainingPanel(options: {
  rows: DatasetRow[]
  startTraining: NonNullable<TrainingJobRepository['startTraining']>
}) {
  const listDatasets = vi.fn(async () => ok(options.rows))
  const rowsJob = () => options.rows.find(row => row.job)?.job ?? job('job-1', 'project-1')
  const jobs = {
    listDatasets,
    getById: async () => ok(rowsJob()),
    cancel: async () => ok(rowsJob()),
    startTraining: options.startTraining,
  } as unknown as TrainingJobRepository
  const jobWatch = createJobWatchHub({ jobs, events: { subscribe: () => () => undefined } })
  const container = {
    jobs,
    objectStorage: { put: async () => undefined },
    jobWatch,
  } as unknown as Web2Container
  const root = document.createElement('div')
  const app = createApp(TrainingJobPanel, { projectId: 'project-1' })
  app.provide(CONTAINER_KEY, container)
  app.use(i18n)
  app.mount(root)
  await flushPromises()
  return { app, root, listDatasets }
}

// The cloud selector shares the row with the start action.
function providerSelect(root: HTMLElement): HTMLSelectElement {
  const selects = root.querySelectorAll<HTMLSelectElement>('select')
  expect(selects).toHaveLength(1)
  return selects[0]
}

function startTrainingButton(root: HTMLElement): HTMLButtonElement {
  const label = String(i18n.global.t('dataset.startTraining'))
  const buttons = [...root.querySelectorAll('button')].filter(button => button.textContent?.trim() === label)
  expect(buttons).toHaveLength(1)
  return buttons[0]
}

function terminalJob(): TrainingJob {
  return { ...job('job-1', 'project-1'), status: 'FAILED', progress: 0, stage: 'failed' }
}

describe('TrainingJobPanel cloud provider selection', () => {
  it('offers Aliyun and AutoDL on the start action, defaulting to Aliyun', async () => {
    const startTraining = vi.fn<NonNullable<TrainingJobRepository['startTraining']>>(async () => ok(job('job-1', 'project-1')))
    const { app, root } = await mountTrainingPanel({ rows: [untrainedDataset()], startTraining })

    try {
      const select = providerSelect(root)
      expect(select.value).toBe('ALIYUN')
      expect(select.getAttribute('aria-label')).toBe('云服务')
      expect([...select.options].map(option => option.textContent?.trim())).toEqual(['阿里云', 'AutoDL'])
    } finally {
      app.unmount()
      root.remove()
    }
  })

  it('submits the default Aliyun provider from the start action', async () => {
    const startTraining = vi.fn<NonNullable<TrainingJobRepository['startTraining']>>(async () => ok(job('job-1', 'project-1')))
    const { app, root } = await mountTrainingPanel({ rows: [untrainedDataset()], startTraining })

    try {
      startTrainingButton(root).click()
      await vi.waitFor(() => expect(startTraining).toHaveBeenCalledWith('dataset-1', 'ALIYUN'))
    } finally {
      app.unmount()
      root.remove()
    }
  })

  it('submits AutoDL when the user selects it for this execution', async () => {
    const startTraining = vi.fn<NonNullable<TrainingJobRepository['startTraining']>>(async () => ok(job('job-1', 'project-1')))
    const { app, root } = await mountTrainingPanel({ rows: [untrainedDataset()], startTraining })

    try {
      const select = providerSelect(root)
      select.value = 'AUTODL'
      select.dispatchEvent(new Event('change'))
      await nextTick()
      startTrainingButton(root).click()
      await vi.waitFor(() => expect(startTraining).toHaveBeenCalledWith('dataset-1', 'AUTODL'))
    } finally {
      app.unmount()
      root.remove()
    }
  })

  it('starts every retry from Aliyun instead of silently reusing the previous choice', async () => {
    const startTraining = vi.fn<NonNullable<TrainingJobRepository['startTraining']>>(async () => ok(terminalJob()))
    const { app, root } = await mountTrainingPanel({
      rows: [{ ...untrainedDataset(), job: terminalJob() }],
      startTraining,
    })

    try {
      let select = providerSelect(root)
      select.value = 'AUTODL'
      select.dispatchEvent(new Event('change'))
      await nextTick()
      startTrainingButton(root).click()
      await vi.waitFor(() => expect(startTraining).toHaveBeenCalledTimes(1))
      await flushPromises()
      expect(startTraining).toHaveBeenNthCalledWith(1, 'dataset-1', 'AUTODL')

      select = providerSelect(root)
      expect(select.value).toBe('ALIYUN')
      startTrainingButton(root).click()
      await vi.waitFor(() => expect(startTraining).toHaveBeenCalledTimes(2))
      expect(startTraining).toHaveBeenNthCalledWith(2, 'dataset-1', 'ALIYUN')
    } finally {
      app.unmount()
      root.remove()
    }
  })

  it('shows an unavailable AutoDL rejection without pretending the execution is queued', async () => {
    const rejection = new DomainError('NETWORK', 'AutoDL 私有云不可用：未配置访问凭据', { status: 503 })
    const startTraining = vi.fn<NonNullable<TrainingJobRepository['startTraining']>>(async () => err(rejection))
    const { app, root, listDatasets } = await mountTrainingPanel({ rows: [untrainedDataset()], startTraining })

    try {
      const select = providerSelect(root)
      select.value = 'AUTODL'
      select.dispatchEvent(new Event('change'))
      await nextTick()
      startTrainingButton(root).click()
      await vi.waitFor(() => expect(root.textContent).toContain('AutoDL 私有云不可用：未配置访问凭据'))
      expect(root.textContent).not.toContain(String(i18n.global.t('training.status.queued')))
      expect(root.textContent).toContain(String(i18n.global.t('dataset.untrained')))
      expect(listDatasets).toHaveBeenCalledTimes(1)
      expect(startTrainingButton(root).disabled).toBe(false)
    } finally {
      app.unmount()
      root.remove()
    }
  })

  it('shows the server rejection for an active execution', async () => {
    const rejection = new DomainError('NETWORK', '该数据集已有进行中的训练，请先等待完成或取消后再开始', { status: 409 })
    const startTraining = vi.fn<NonNullable<TrainingJobRepository['startTraining']>>(async () => err(rejection))
    const { app, root } = await mountTrainingPanel({ rows: [untrainedDataset()], startTraining })

    try {
      startTrainingButton(root).click()
      await vi.waitFor(() => expect(root.textContent).toContain('该数据集已有进行中的训练'))
      expect(root.textContent).not.toContain(String(i18n.global.t('training.status.queued')))
    } finally {
      app.unmount()
      root.remove()
    }
  })

  it('keeps the server message when an accepted execution cannot reach AutoDL', async () => {
    const unavailable = {
      ...job('job-1', 'project-1'),
      status: 'QUEUED' as const,
      stage: 'queued',
      message: '默认配置不可用: AutoDL 默认配置缺失: training.clouds.autodl.image-uuid',
    }
    const startTraining = vi.fn<NonNullable<TrainingJobRepository['startTraining']>>(async () => ok(unavailable))
    const { app, root } = await mountTrainingPanel({ rows: [{ ...untrainedDataset(), job: unavailable }], startTraining })

    try {
      // The failure feedback comes from the server's current execution, not from local wording.
      await vi.waitFor(() => expect(root.textContent).toContain('AutoDL 默认配置缺失'))
      expect(root.querySelector('select')).toBeNull()
    } finally {
      app.unmount()
      root.remove()
    }
  })

  it('returns to the default cloud choice when the panel changes project', async () => {
    const projectId = ref<string | null>('project-1')
    const startTraining = vi.fn<NonNullable<TrainingJobRepository['startTraining']>>(async () => ok(job('job-1', 'project-1')))
    const listDatasets = vi.fn(async () => ok([untrainedDataset()]))
    const jobs = {
      listDatasets,
      getById: async () => ok(job('job-1', 'project-1')),
      cancel: async () => ok(job('job-1', 'project-1')),
      startTraining,
    } as unknown as TrainingJobRepository
    const jobWatch = createJobWatchHub({ jobs, events: { subscribe: () => () => undefined } })
    const container = {
      jobs,
      objectStorage: { put: async () => undefined },
      jobWatch,
    } as unknown as Web2Container
    const root = document.createElement('div')
    const app = createApp(defineComponent(() => () => h(TrainingJobPanel, { projectId: projectId.value })))
    app.provide(CONTAINER_KEY, container)
    app.use(i18n)
    app.mount(root)

    try {
      await flushPromises()
      const select = providerSelect(root)
      select.value = 'AUTODL'
      select.dispatchEvent(new Event('change'))
      await nextTick()
      expect(providerSelect(root).value).toBe('AUTODL')

      projectId.value = 'project-2'
      await nextTick()
      await flushPromises()
      expect(providerSelect(root).value).toBe('ALIYUN')
    } finally {
      app.unmount()
      root.remove()
    }
  })

  it('keeps the existing status display and never offers image or resource choices', async () => {
    const completed = { ...job('job-1', 'project-1'), downloadUrl: 'http://oss.test/model.ply', progress: 100 }
    const running = { ...job('job-2', 'project-1'), status: 'RUNNING' as const, progress: 35, stage: 'training' }
    const startTraining = vi.fn<NonNullable<TrainingJobRepository['startTraining']>>(async () => ok(completed))
    const { app, root } = await mountTrainingPanel({
      rows: [
        untrainedDataset(),
        { ...untrainedDataset('dataset-2'), job: completed },
        { ...untrainedDataset('dataset-3'), job: running },
      ],
      startTraining,
    })

    try {
      // Only datasets that can be (re)started show the cloud choice; the running one shows no submit controls.
      const selects = root.querySelectorAll('select')
      expect(selects).toHaveLength(2)
      for (const select of selects) {
        expect([...select.options].map(option => option.value)).toEqual(['ALIYUN', 'AUTODL'])
      }
      expect(root.querySelectorAll('input')).toHaveLength(0)
      expect(root.textContent).not.toMatch(/镜像|GPU|CPU|内存|规格/)
      expect(root.textContent).toContain(String(i18n.global.t('training.status.completed')))
      expect(root.textContent).toContain('100%')
      expect(root.textContent).toContain(String(i18n.global.t('training.status.running')))
      expect(root.textContent).toContain('35%')
      expect(root.querySelector('a[href="http://oss.test/model.ply"]')).toBeTruthy()
    } finally {
      app.unmount()
      root.remove()
    }
  })
})
