/**
 * utils/dark.js - 深色模式（Phase 5 选做）
 * 通过 html.dark 类切换 Element Plus 暗色变量与全局深色覆盖样式
 */
const KEY = 'clawpet_dark'

export function getSavedDarkMode() {
  try {
    return localStorage.getItem(KEY) === '1'
  } catch {
    return false
  }
}

export function applyDarkMode(enabled) {
  const on = !!enabled
  document.documentElement.classList.toggle('dark', on)
  try {
    localStorage.setItem(KEY, on ? '1' : '0')
  } catch {
    // 隐私模式等场景下 localStorage 不可用时忽略持久化
  }
  return on
}

export function toggleDarkMode() {
  const next = !document.documentElement.classList.contains('dark')
  return applyDarkMode(next)
}
