import { describe, it, expect } from 'vitest'
import { formatDateTime, formatDate, ageText, weightText } from '../format'

describe('format 工具', () => {
  it('formatDateTime 处理空值、T 分隔和截断到分钟', () => {
    expect(formatDateTime(null)).toBe('-')
    expect(formatDateTime('')).toBe('-')
    expect(formatDateTime('2026-12-30T10:20:30')).toBe('2026-12-30 10:20')
    expect(formatDateTime('2026-12-30 10:20')).toBe('2026-12-30 10:20')
  })

  it('formatDate 截断到日期', () => {
    expect(formatDate(undefined)).toBe('-')
    expect(formatDate('2026-12-30T10:20:30')).toBe('2026-12-30')
    expect(formatDate('2026-12-30')).toBe('2026-12-30')
  })

  it('ageText 补全岁字且保留已有单位', () => {
    expect(ageText(null)).toBe('')
    expect(ageText('  ')).toBe('')
    expect(ageText(2)).toBe('2岁')
    expect(ageText('2岁')).toBe('2岁')
    expect(ageText('8个月')).toBe('8个月')
  })

  it('weightText 补全 kg 且保留已有单位', () => {
    expect(weightText(undefined)).toBe('')
    expect(weightText('')).toBe('')
    expect(weightText(4.8)).toBe('4.8kg')
    expect(weightText('5kg')).toBe('5kg')
    expect(weightText('10斤')).toBe('10斤')
  })
})
