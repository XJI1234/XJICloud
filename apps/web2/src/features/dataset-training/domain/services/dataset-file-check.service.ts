export function checkImageFile(file: File): boolean {
	return /\.(jpg|jpeg|png|webp|heic|heif|hif)$/i.test(file.name)
}

export function checkJpegFile(file: File): boolean {
  return /\.(jpg|jpeg)$/i.test(file.name)
}
