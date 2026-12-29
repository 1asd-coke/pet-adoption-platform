import { describe, it, expect, vi, beforeEach } from 'vitest'
import { setActivePinia, createPinia } from 'pinia'

vi.mock('@/api/auth', () => ({
  login: vi.fn(),
  getCurrentUser: vi.fn(),
  phoneLogin: vi.fn(),
  phoneRegister: vi.fn()
}))

import { login as loginApi, getCurrentUser } from '@/api/auth'
import { useUserStore } from '../user'

describe('user store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.clearAllMocks()
  })

  it('初始状态为未登录', () => {
    const store = useUserStore()
    expect(store.isLoggedIn).toBe(false)
    expect(store.isAdmin).toBe(false)
    expect(store.username).toBe('')
  })

  it('登录写入 token 且 localStorage 只保留非敏感字段', async () => {
    loginApi.mockResolvedValue({
      data: {
        token: 'jwt-token',
        user: {
          id: 2, username: 'user', nickname: '用户', avatar: '', role: 'user', authStatus: 'unauth',
          phone: '13800000000', idCard: '110101199003078917', realName: '张三', address: '某地址'
        }
      }
    })
    const store = useUserStore()
    await store.login({ username: 'user', password: 'admin123' })

    expect(store.token).toBe('jwt-token')
    expect(store.isLoggedIn).toBe(true)
    expect(store.username).toBe('user')
    expect(store.isAdmin).toBe(false)
    expect(localStorage.getItem('token')).toBe('jwt-token')
    const saved = JSON.parse(localStorage.getItem('user'))
    expect(saved.username).toBe('user')
    expect(saved.phone).toBeUndefined()
    expect(saved.idCard).toBeUndefined()
    expect(saved.realName).toBeUndefined()
    expect(saved.address).toBeUndefined()
  })

  it('管理员角色计算与退出清理', async () => {
    loginApi.mockResolvedValue({
      data: { token: 'admin-token', user: { id: 1, username: 'admin', role: 'admin' } }
    })
    const store = useUserStore()
    await store.login({ username: 'admin', password: 'admin123' })
    expect(store.isAdmin).toBe(true)

    store.logout()
    expect(store.isLoggedIn).toBe(false)
    expect(store.userInfo).toBeNull()
    expect(localStorage.getItem('token')).toBeNull()
    expect(localStorage.getItem('user')).toBeNull()
  })

  it('fetchUser 成功更新缓存，失败自动退出', async () => {
    const store = useUserStore()
    store.token = 'tok'
    getCurrentUser.mockResolvedValue({
      data: { id: 2, username: 'user', nickname: '新昵称', role: 'user', phone: '13900000000' }
    })
    await store.fetchUser()
    expect(store.userInfo.nickname).toBe('新昵称')
    expect(JSON.parse(localStorage.getItem('user')).phone).toBeUndefined()

    getCurrentUser.mockRejectedValue(new Error('401'))
    await store.fetchUser()
    expect(store.isLoggedIn).toBe(false)
    expect(localStorage.getItem('token')).toBeNull()
  })
})
