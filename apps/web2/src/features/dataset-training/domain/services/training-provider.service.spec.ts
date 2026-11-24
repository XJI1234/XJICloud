import { describe, expect, it } from 'vitest'
import {
  DEFAULT_TRAINING_PROVIDER,
  TRAINING_PROVIDERS,
  resolveTrainingProvider,
} from './training-provider.service'

describe('training provider selection', () => {
  it('offers Aliyun and AutoDL with Aliyun as the default', () => {
    expect(TRAINING_PROVIDERS).toEqual(['ALIYUN', 'AUTODL'])
    expect(DEFAULT_TRAINING_PROVIDER).toBe('ALIYUN')
  })

  it('submits Aliyun when the caller has no explicit selection', () => {
    expect(resolveTrainingProvider(undefined)).toBe('ALIYUN')
    expect(resolveTrainingProvider(null)).toBe('ALIYUN')
  })

  it('submits the provider selected for the current execution', () => {
    expect(resolveTrainingProvider('AUTODL')).toBe('AUTODL')
  })
})
