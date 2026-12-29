/**
 * api/import.js - 管理端 CSV 导入与模板下载
 */
import request from './index'

export function downloadImportTemplate(type) {
  return request.get(`/api/admin/import/templates/${type}`, { responseType: 'blob' })
}

export function importPetsCsv(file) {
  const form = new FormData()
  form.append('file', file)
  return request.post('/api/admin/import/pets', form)
}

export function importRecordsCsv(file) {
  const form = new FormData()
  form.append('file', file)
  return request.post('/api/admin/import/records', form)
}
