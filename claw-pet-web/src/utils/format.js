export function formatDateTime(value) {
  if (!value) return '-'
  const s = String(value).replace('T', ' ')
  return s.length >= 16 ? s.substring(0, 16) : s
}

export function formatDate(value) {
  if (!value) return '-'
  const s = String(value).replace('T', ' ')
  return s.length >= 10 ? s.substring(0, 10) : s
}

export function ageText(value) {
  if (value === null || value === undefined || value === '') return ''
  const s = String(value).trim()
  if (!s) return ''
  return /[岁年月天周]/.test(s) ? s : `${s}岁`
}

export function weightText(value) {
  if (value === null || value === undefined || value === '') return ''
  const s = String(value).trim()
  if (!s) return ''
  return /(kg|g|斤|公斤)$/i.test(s) ? s : `${s}kg`
}
