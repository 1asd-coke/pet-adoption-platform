/**
 * api/trust.js - 信任闭环相关接口：领养协议、回访计划、实名审核、审计、黑名单、Outbox、导出
 */
import request from './index'

export function getAgreementTemplate() {
  return request.get('/api/agreement/template')
}

export function getAgreementInfo(applicationId) {
  return request.get(`/api/agreement/application/${applicationId}`)
}

export function signAgreement(applicationId, signedName) {
  return request.post(`/api/agreement/application/${applicationId}/sign`, { signedName })
}

export function getMyFollowupPlans() {
  return request.get('/api/followup-plans/my')
}

export function getTrustOverview() {
  return request.get('/api/admin/trust/overview')
}

export function getRealNameRequests(params) {
  return request.get('/api/admin/real-name/requests', { params })
}

export function getRealNameDetail(userId) {
  return request.get(`/api/admin/real-name/${userId}`)
}

export function reviewRealName(userId, data) {
  return request.put(`/api/admin/real-name/${userId}/review`, data)
}

export function getFollowupPlans(params) {
  return request.get('/api/admin/followup-plans', { params })
}

export function completeFollowupPlan(id, data) {
  return request.post(`/api/admin/followup-plans/${id}/complete`, data)
}

export function runFollowupReminders() {
  return request.post('/api/admin/followup-plans/run-reminders')
}

export function getAuditLogs(params) {
  return request.get('/api/admin/audit-logs', { params })
}

export function getLoginLogs(params) {
  return request.get('/api/admin/login-logs', { params })
}

export function getBlacklist(params) {
  return request.get('/api/admin/blacklist', { params })
}

export function addBlacklist(data) {
  return request.post('/api/admin/blacklist', data)
}

export function removeBlacklist(id) {
  return request.delete(`/api/admin/blacklist/${id}`)
}

export function getOutbox(params) {
  return request.get('/api/admin/outbox', { params })
}

export function retryOutbox(id) {
  return request.post(`/api/admin/outbox/${id}/retry`)
}

export function exportData(type) {
  return request.get(`/api/admin/export/${type}`, { responseType: 'blob' })
}

export function getAgreementTemplates() {
  return request.get('/api/admin/agreement-templates')
}

export function createAgreementTemplate(data) {
  return request.post('/api/admin/agreement-templates', data)
}
