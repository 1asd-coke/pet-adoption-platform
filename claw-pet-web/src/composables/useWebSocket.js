/**
 * composables/useWebSocket.js - WebSocket 通知连接管理
 * 通过一次性 ticket 建连（不把登录 token 放进 URL），支持自动重连（指数退避，最大 30 秒）
 */
import { ref, onUnmounted } from 'vue'
import { getWsTicket } from '@/api/auth'

export function useWebSocket() {
  let ws = null
  let reconnectTimer = null
  let reconnectDelay = 1000
  let shouldReconnect = false
  const isConnected = ref(false)

  // 消息监听器集合
  const listeners = new Set()

  /** 建立 WebSocket 连接（每次连接/重连都先申请新的一次性 ticket） */
  async function connect() {
    if (shouldReconnect) return
    shouldReconnect = true
    await openConnection()
  }

  async function openConnection() {
    if (!shouldReconnect) return
    clearTimeout(reconnectTimer)
    closeSocket()

    let ticket
    try {
      const res = await getWsTicket()
      ticket = res.data?.ticket
      if (!ticket) throw new Error('未获取到 WebSocket 票据')
    } catch {
      scheduleReconnect()
      return
    }

    const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:'
    const host = location.host
    const url = `${protocol}//${host}/ws/notification?ticket=${encodeURIComponent(ticket)}`

    try {
      ws = new WebSocket(url)

      ws.onopen = () => {
        isConnected.value = true
        reconnectDelay = 1000
      }

      ws.onmessage = (event) => {
        try {
          const data = JSON.parse(event.data)
          listeners.forEach(fn => fn(data))
        } catch { /* 忽略非 JSON 消息 */ }
      }

      ws.onclose = () => {
        isConnected.value = false
        ws = null
        if (shouldReconnect) scheduleReconnect()
      }

      ws.onerror = () => {
        ws?.close()
      }
    } catch {
      scheduleReconnect()
    }
  }

  function closeSocket() {
    if (ws) {
      ws.onclose = null
      ws.onerror = null
      ws.close()
      ws = null
    }
    isConnected.value = false
  }

  /** 断开 WebSocket 连接，清除重连定时器 */
  function disconnect() {
    shouldReconnect = false
    clearTimeout(reconnectTimer)
    closeSocket()
  }

  /**
   * 注册消息监听器
   * @param {Function} fn - 消息回调函数，接收解析后的 data 对象
   * @returns {Function} 取消监听的函数
   */
  function onMessage(fn) {
    listeners.add(fn)
    return () => listeners.delete(fn)
  }

  /**
   * 自动重连（指数退避）
   * 重连延迟按 1s → 2s → 4s → ... → 30s 递增
   */
  function scheduleReconnect() {
    if (!shouldReconnect) return
    clearTimeout(reconnectTimer)
    reconnectTimer = setTimeout(() => {
      openConnection()
      reconnectDelay = Math.min(reconnectDelay * 2, 30000)
    }, reconnectDelay)
  }

  // 组件卸载时自动断开
  onUnmounted(() => {
    disconnect()
  })

  return { connect, disconnect, isConnected, onMessage }
}
