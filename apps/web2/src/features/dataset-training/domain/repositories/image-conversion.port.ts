import type { Result } from '@/shared/result'

export interface ImageConversionPort {
  convertToJpeg(file: File): Promise<Result<File>>
}
