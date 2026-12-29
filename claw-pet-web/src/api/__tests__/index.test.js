import { describe, it, expect, vi, beforeEach } from 'vitest'

vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn() } }))

import { ElMessage } from 'element-plus'
import request from '../index'

describe('axios 请求封装', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.clearAllMocks()
  })

  it('请求拦截器自动注入 Bearer token', () => {
    const handler = request.interceptors.request.handlers[0].fulfilled
    localStorage.setItem('token', 'abc')
    const config = handler({ headers: {} })
    expect(config.headers.Authorization).toBe('Bearer abc')

    localStorage.removeItem('token')
    const noToken = handler({ headers: {} })
    expect(noToken.headers.Authorization).toBeUndefined()
  })

  it('响应拦截器放行 code=200 并拒绝业务错误', async () => {
    const fulfilled = request.interceptors.response.handlers[0].fulfilled
    expect(fulfilled({ data: { code: 200, data: { ok: true } } })).toEqual({ code: 200, data: { ok: true } })

    const blobRes = { data: new Blob(['a']), config: { responseType: 'blob' } }
    expect(fulfilled(blobRes)).toBe(blobRes)
    await expect(fulfilled({ data: { code: 400, message: '参数错误' } })).rejects.toThrow('参数错误')
    expect(ElMessage.error).toHaveBeenCalledWith('参数错误')
  })

  it('401 清除凭证并跳转登录，403 不清除凭证', async () => {
    const rejected = request.interceptors.response.handlers[0].rejected
    localStorage.setItem('token', 't')
    localStorage.setItem('user', '{"id":2}')

    await expect(rejected({ response: { status: 403, data: { message: '无权访问' } } })).rejects.toBeTruthy()
    expect(localStorage.getItem('token')).toBe('t')
    expect(ElMessage.error).toHaveBeenCalledWith('无权访问')

    await expect(rejected({ response: { status: 401, data: { message: '未登录' } } })).rejects.toBeTruthy()
    expect(localStorage.getItem('token')).toBeNull()
    expect(localStorage.getItem('user')).toBeNull()
  })
})
