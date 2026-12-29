import { describe, it, expect, beforeEach } from 'vitest'
import router, { decodeJwtPayload } from '../index'

function makeToken(payload) {
  const body = btoa(JSON.stringify(payload)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  return `header.${body}.signature`
}

describe('路由守卫与 JWT 解析', () => {
  beforeEach(async () => {
    localStorage.clear()
    await router.push('/home')
    await router.isReady()
  })

  it('decodeJwtPayload 支持 base64url 且缺省 padding', () => {
    const token = makeToken({ role: 'admin', exp: 9999999999 })
    expect(decodeJwtPayload(token).role).toBe('admin')
    expect(() => decodeJwtPayload('invalid')).toThrow()
  })

  it('未登录访问后台跳转登录页', async () => {
    await router.push('/admin/dashboard')
    expect(router.currentRoute.value.path).toBe('/login')
  })

  it('普通用户访问后台被送回首页', async () => {
    localStorage.setItem('token', makeToken({ role: 'user', exp: Math.floor(Date.now() / 1000) + 3600 }))
    await router.push('/admin/dashboard')
    expect(router.currentRoute.value.path).toBe('/home')
  })

  it('管理员有效 token 可进入后台', async () => {
    localStorage.setItem('token', makeToken({ role: 'admin', exp: Math.floor(Date.now() / 1000) + 3600 }))
    await router.push('/admin/dashboard')
    expect(router.currentRoute.value.path).toBe('/admin/dashboard')
  })

  it('过期或损坏 token 清除并跳转登录页', async () => {
    localStorage.setItem('token', makeToken({ role: 'admin', exp: Math.floor(Date.now() / 1000) - 10 }))
    await router.push('/admin/dashboard')
    expect(router.currentRoute.value.path).toBe('/login')
    expect(localStorage.getItem('token')).toBeNull()

    localStorage.setItem('token', 'broken-token')
    await router.push('/admin/pet-manage')
    expect(router.currentRoute.value.path).toBe('/login')
    expect(localStorage.getItem('token')).toBeNull()
  })

  it('前台路由不拦截', async () => {
    await router.push('/pet')
    expect(router.currentRoute.value.path).toBe('/pet')
  })
})
