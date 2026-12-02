import { describe, expect, it, vi } from 'vitest'
import { DomainError } from '@/shared/domain-error'
import { err, ok } from '@/shared/result'
import type { TrainingJob } from '../../domain/entities/training-job.entity'
import type { TrainingJobRepository } from '../../domain/repositories/training-job.repository'
import { startTrainingUseCase } from './start-training.usecase'

// A queued execution as returned by the submission contract.
function job(): TrainingJob {
  return {
    id: 'job-1',
    projectId: 'project-1',
    datasetId: 'dataset-1',
    name: 'dataset',
    status: 'QUEUED',
    progress: 0,
    stage: 'queued',
    message: null,
    downloadUrl: null,
    errorMessage: null,
    createdAt: '2026-11-24T00:00:00Z',
    updatedAt: '2026-11-24T00:00:00Z',
  }
}

describe('startTrainingUseCase', () => {
  it('sends the provider selected for this execution', async () => {
    const startTraining = vi.fn(async () => ok(job()))
    const [error, data] = await startTrainingUseCase({ jobs: { startTraining } as unknown as TrainingJobRepository }, {
      datasetId: 'dataset-1',
      provider: 'AUTODL',
    })

    expect(error).toBeNull()
    expect(data?.status).toBe('QUEUED')
    expect(startTraining).toHaveBeenCalledWith('dataset-1', 'AUTODL')
  })

  it('submits Aliyun when the caller omits a selection', async () => {
    const startTraining = vi.fn(async () => ok(job()))
    const [error] = await startTrainingUseCase({ jobs: { startTraining } as unknown as TrainingJobRepository }, {
      datasetId: 'dataset-1',
    })

    expect(error).toBeNull()
    expect(startTraining).toHaveBeenCalledWith('dataset-1', 'ALIYUN')
  })

  it('returns a rejected submission as the server reported it', async () => {
    const rejection = new DomainError('NETWORK', '该数据集已有进行中的训练，请先等待完成或取消后再开始', { status: 409 })
    const startTraining = vi.fn(async () => err(rejection))
    const [error, data] = await startTrainingUseCase({ jobs: { startTraining } as unknown as TrainingJobRepository }, {
      datasetId: 'dataset-1',
      provider: 'AUTODL',
    })

    expect(error).toBe(rejection)
    expect(data).toBeNull()
  })
})
