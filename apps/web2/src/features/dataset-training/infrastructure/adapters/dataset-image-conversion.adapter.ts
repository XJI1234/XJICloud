import { err } from '@/shared/result'
import { DomainError } from '@/shared/domain-error'
import type { ImageConversionPort } from '../../domain/repositories/image-conversion.port'
import { createBrowserImageConversion } from './browser-image-conversion.adapter'
import { createHeifImageConversion } from './heif-image-conversion.adapter'

export function createDatasetImageConversion(): ImageConversionPort {
  const browserConversion = createBrowserImageConversion()
  const heifConversion = createHeifImageConversion()

  return {
    convertToJpeg(file) {
      if (/\.(?:png|webp)$/i.test(file.name)) return browserConversion.convertToJpeg(file)
      if (/\.(?:heic|heif|hif)$/i.test(file.name)) return heifConversion.convertToJpeg(file)
      return Promise.resolve(err(new DomainError('DATASET_CONVERSION_UNSUPPORTED')))
    },
  }
}
