import { describe, it, expect, vi, afterEach } from 'vitest'
import { compressImage } from '../compressImage'

describe('compressImage 图片压缩', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('非图片文件原样返回', async () => {
    const file = new File(['hello'], 'a.txt', { type: 'text/plain' })
    await expect(compressImage(file)).resolves.toBe(file)
  })

  it('GIF 图片不压缩原样返回', async () => {
    const file = new File(['gif'], 'a.gif', { type: 'image/gif' })
    await expect(compressImage(file)).resolves.toBe(file)
  })

  it('小于 100KB 的图片原样返回', async () => {
    const file = new File(['x'.repeat(1024)], 'small.jpg', { type: 'image/jpeg' })
    await expect(compressImage(file)).resolves.toBe(file)
  })

  it('图片加载失败时 reject', async () => {
    const big = new Uint8Array(120 * 1024)
    const file = new File([big], 'big.jpg', { type: 'image/jpeg' })
    URL.createObjectURL = vi.fn(() => 'blob:mock')
    URL.revokeObjectURL = vi.fn()
    const OriginalImage = globalThis.Image
    class FakeImage {
      set src(value) {
        this._src = value
        setTimeout(() => this.onerror && this.onerror(new Error('fail')), 0)
      }
    }
    globalThis.Image = FakeImage
    try {
      await expect(compressImage(file)).rejects.toThrow('图片加载失败')
      expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:mock')
    } finally {
      globalThis.Image = OriginalImage
    }
  })
})
