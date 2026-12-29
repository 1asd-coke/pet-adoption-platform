import { describe, it, expect, beforeEach, vi } from 'vitest'
import { getSavedDarkMode, applyDarkMode, toggleDarkMode } from '../dark'

describe('深色模式工具', () => {
  beforeEach(() => {
    localStorage.clear()
    document.documentElement.classList.remove('dark')
    vi.restoreAllMocks()
  })

  it('默认浅色，applyDarkMode 切换类并持久化', () => {
    expect(getSavedDarkMode()).toBe(false)
    expect(applyDarkMode(true)).toBe(true)
    expect(document.documentElement.classList.contains('dark')).toBe(true)
    expect(getSavedDarkMode()).toBe(true)

    expect(applyDarkMode(false)).toBe(false)
    expect(document.documentElement.classList.contains('dark')).toBe(false)
    expect(getSavedDarkMode()).toBe(false)
  })

  it('toggleDarkMode 在深浅之间切换', () => {
    expect(toggleDarkMode()).toBe(true)
    expect(document.documentElement.classList.contains('dark')).toBe(true)
    expect(toggleDarkMode()).toBe(false)
    expect(document.documentElement.classList.contains('dark')).toBe(false)
  })

  it('localStorage 不可用时降级为仅切换类', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new Error('blocked') })
    expect(getSavedDarkMode()).toBe(false)
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('blocked') })
    expect(applyDarkMode(true)).toBe(true)
    expect(document.documentElement.classList.contains('dark')).toBe(true)
  })
})
