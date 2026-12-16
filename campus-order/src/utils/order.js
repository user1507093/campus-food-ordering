/** 订单状态展示映射 */
const STATUS_MAP = {
  PENDING_PAYMENT: { text: '待支付', className: 'pending' },
  CREATED: { text: '已提交', className: 'created' },
  PREPARING: { text: '制作中', className: 'preparing' },
  READY: { text: '待取餐', className: 'ready' },
  COMPLETED: { text: '已完成', className: 'completed' },
  CANCELLED: { text: '已取消', className: 'cancelled' },
}

/** 进行中的订单状态 */
export const ACTIVE_STATUSES = ['PENDING_PAYMENT', 'CREATED', 'PREPARING', 'READY']

export function statusText(status, pickupType) {
  if (status === 'READY' && pickupType !== 'PICKUP') return '配送中'
  return STATUS_MAP[status]?.text || status
}

export function statusClass(status) {
  return STATUS_MAP[status]?.className || ''
}

/** 取餐方式展示 */
export function pickupText(type) {
  return type === 'PICKUP' ? '到店自取' : '配送到宿舍'
}

/** ISO 时间 → YYYY-MM-DD HH:mm */
export function formatTime(value) {
  if (!value) return '—'
  return value.replace('T', ' ').slice(0, 16)
}

/** 预计时间：下单时间 + 15 分钟，返回 HH:mm */
export function estimateTime(value, minutes = 15) {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '—'
  date.setMinutes(date.getMinutes() + minutes)
  const hh = String(date.getHours()).padStart(2, '0')
  const mm = String(date.getMinutes()).padStart(2, '0')
  return `${hh}:${mm}`
}
