/**
 * api/visit.js - 探访预约接口
 */
import request from './index'

export function getVisitSlots(date) {
  return request.get('/api/visit-appointments/slots', { params: { date } })
}

export function createVisitAppointment(data) {
  return request.post('/api/visit-appointments', data)
}

export function getMyVisitAppointments() {
  return request.get('/api/visit-appointments/my')
}

export function cancelVisitAppointment(id) {
  return request.put(`/api/visit-appointments/${id}/cancel`)
}

export function getAdminVisitAppointments(params) {
  return request.get('/api/admin/visit-appointments', { params })
}

export function reviewVisitAppointment(id, data) {
  return request.put(`/api/admin/visit-appointments/${id}/review`, data)
}
