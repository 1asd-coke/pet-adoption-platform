/**
 * stores/user.js - Pinia 用户状态管理
 * 管理登录态、用户信息、token 的读写与持久化（localStorage）
 */
import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { login as loginApi, getCurrentUser, phoneLogin as phoneLoginApi, phoneRegister as phoneRegisterApi } from '@/api/auth'

// 只把非敏感字段落 localStorage，身份证/手机号/住址等 PII 不持久化
const SAFE_USER_FIELDS = ['id', 'username', 'nickname', 'avatar', 'role', 'authStatus']
function safeUser(user) {
  if (!user) return null
  return Object.fromEntries(SAFE_USER_FIELDS.filter(k => user[k] !== undefined).map(k => [k, user[k]]))
}

export const useUserStore = defineStore('user', () => {
  // 从 localStorage 恢复持久化状态
  const token = ref(localStorage.getItem('token') || '')
  const userInfo = ref(JSON.parse(localStorage.getItem('user') || 'null'))

  // 计算属性：是否已登录 / 是否为管理员 / 用户名
  const isLoggedIn = computed(() => !!token.value)
  const isAdmin = computed(() => userInfo.value?.role === 'admin')
  const username = computed(() => userInfo.value?.username || '')

  /**
   * 登录：调用 API，写入 token 和用户信息到 state 和 localStorage
   * @param {Object} credentials - { username, password }
   */
  function applyLogin(res) {
    const userData = res.data.user
    token.value = res.data.token
    userInfo.value = userData
    localStorage.setItem('token', res.data.token)
    localStorage.setItem('user', JSON.stringify(safeUser(userData)))
  }

  async function login(credentials) {
    applyLogin(await loginApi(credentials))
  }

  async function phoneLogin(payload) {
    applyLogin(await phoneLoginApi(payload))
  }

  async function phoneRegister(payload) {
    applyLogin(await phoneRegisterApi(payload))
  }

  /** 退出登录：清空所有状态和缓存 */
  function logout() {
    token.value = ''
    userInfo.value = null
    localStorage.removeItem('token')
    localStorage.removeItem('user')
  }

  /**
   * 获取当前用户最新信息并更新缓存
   * 若请求失败（如 token 过期）则自动退出
   */
  async function fetchUser() {
    try {
      const res = await getCurrentUser()
      userInfo.value = res.data
      localStorage.setItem('user', JSON.stringify(safeUser(res.data)))
    } catch {
      logout()
    }
  }

  return { token, userInfo, isLoggedIn, isAdmin, username, login, phoneLogin, phoneRegister, logout, fetchUser }
})
