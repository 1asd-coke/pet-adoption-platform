import { describe, it, expect, beforeEach } from 'vitest'
import themes, { applyTheme, getSavedTheme } from '../themes'

describe('themes 主题工具', () => {
  beforeEach(() => {
    localStorage.clear()
    document.documentElement.removeAttribute('style')
  })

  it('内置 10 套主题且每套都有主要颜色变量', () => {
    expect(Object.keys(themes)).toHaveLength(10)
    for (const key of Object.keys(themes)) {
      expect(themes[key].colors['--brand-primary']).toBeTruthy()
      expect(themes[key].colors['--el-color-primary']).toBeTruthy()
    }
  })

  it('applyTheme 写入 CSS 变量并持久化', () => {
    applyTheme('green')
    expect(document.documentElement.style.getPropertyValue('--brand-primary')).toBe('#5fa87f')
    expect(localStorage.getItem('claw-pet-theme')).toBe('green')
  })

  it('applyTheme 忽略不存在的主题', () => {
    applyTheme('not-exist')
    expect(localStorage.getItem('claw-pet-theme')).toBeNull()
    expect(document.documentElement.style.getPropertyValue('--brand-primary')).toBe('')
  })

  it('getSavedTheme 默认 white，非法值回退 white', () => {
    expect(getSavedTheme()).toBe('white')
    localStorage.setItem('claw-pet-theme', 'blue')
    expect(getSavedTheme()).toBe('blue')
    localStorage.setItem('claw-pet-theme', 'bad-theme')
    expect(getSavedTheme()).toBe('white')
  })
})
