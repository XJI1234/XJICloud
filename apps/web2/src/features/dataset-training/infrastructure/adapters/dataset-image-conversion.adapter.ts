import { err } from '@/shared/result'
import { DomainError } from '@/shared/domain-error'
import type { ImageConversionPort } from '../../domain/repositories/image-conversion.port'
import { datasetImageFormat } from '../../domain/services/dataset-preprocessing.service'
import { createBrowserImageConversion } from './browser-image-conversion.adapter'
import { createHeifImageConversion } from './heif-image-conversion.adapter'

export function createDatasetImageConversion(): ImageConversionPort {
  const browserConversion = createBrowserImageConversion()
  const heifConversion = createHeifImageConversion()

  return {
    convertToJpeg(file) {
      const format = datasetImageFormat(file.name)
      if (format === 'png-webp') return browserConversion.convertToJpeg(file)
      if (format === 'heif') return heifConversion.convertToJpeg(file)
      return Promise.resolve(err(new DomainError('DATASET_CONVERSION_UNSUPPORTED')))
    },
  }
}
