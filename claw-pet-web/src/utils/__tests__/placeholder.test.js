import { describe, it, expect } from 'vitest'
import { PET_PLACEHOLDER } from '../placeholder'

describe('placeholder 占位图', () => {
  it('导出内联 SVG data URI', () => {
    expect(PET_PLACEHOLDER.startsWith('data:image/svg+xml;charset=UTF-8,')).toBe(true)
    expect(decodeURIComponent(PET_PLACEHOLDER)).toContain('<svg')
  })
})
