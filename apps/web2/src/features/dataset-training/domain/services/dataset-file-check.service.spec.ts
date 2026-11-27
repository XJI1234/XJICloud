import { describe, expect, it } from 'vitest'
import { checkImageFile, checkJpegFile } from './dataset-file-check.service'

describe('dataset filename checks', () => {
  it('checks filenames without trusting MIME or image bytes', () => {
    const jpeg = new File([], 'a.JPEG', { type: 'text/plain' })
    const png = new File(['not an image'], 'b.png', { type: 'image/jpeg' })
    const text = new File(['x'], 'c.txt', { type: 'image/jpeg' })
    expect(checkImageFile(jpeg)).toBe(true)
    expect(checkJpegFile(jpeg)).toBe(true)
    expect(checkImageFile(png)).toBe(true)
    expect(checkJpegFile(png)).toBe(false)
    expect(checkImageFile(text)).toBe(false)
    expect(checkJpegFile(text)).toBe(false)
  })

  it.each([
    ['a.jpg.png', true, false],
    ['a.png.jpg', true, true],
    ['a.WeBp', true, false],
    ['a.PNG', true, false],
    ['a.jPg', true, true],
    ['a.HEIC', true, false],
    ['a.HeIf', true, false],
    ['a.HIF', true, false],
    ['a.heic.png', true, false],
    ['a.png.heif', true, false],
    ['a.heif.txt', false, false],
    ['a.jpg.txt', false, false],
    ['a.gif', false, false],
    ['jpg', false, false],
    ['a.jpeg.', false, false],
  ])('uses only the last extension for %s', (name, image, jpeg) => {
    const file = new File([], name, { type: 'image/jpeg' })
    expect(checkImageFile(file)).toBe(image)
    expect(checkJpegFile(file)).toBe(jpeg)
  })

  it('never accesses MIME or file reading methods', () => {
    const file = new File(['unread'], 'a.jpg')
    for (const property of ['type', 'arrayBuffer', 'text', 'stream', 'slice']) {
      Object.defineProperty(file, property, { get: () => { throw new Error(`Read ${property}`) } })
    }
    expect(checkImageFile(file)).toBe(true)
    expect(checkJpegFile(file)).toBe(true)
  })
})
