import type { TrainingProvider } from '../entities/training-job.entity'

/** Cloud providers offered for one training execution, Aliyun first. */
export const TRAINING_PROVIDERS: readonly TrainingProvider[] = ['ALIYUN', 'AUTODL']

/** Every new execution starts from Aliyun, including retries. */
export const DEFAULT_TRAINING_PROVIDER: TrainingProvider = 'ALIYUN'
