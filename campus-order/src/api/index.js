/**
 * 统一 API 层
 *
 * 所有请求自动携带 localStorage 中的登录令牌（Authorization: Bearer）。
 * 401 时派发 auth:expired 事件，由 App.vue 统一退出登录。
 */

const TOKEN_KEY = 'campus-token'

/**
 * 基础请求：自动 JSON、令牌、错误信息与 401 处理
 */
export async function request(path, options = {}) {
  const isFormData = options.body instanceof FormData
  const headers = {
    ...(options.body && !isFormData ? { 'Content-Type': 'application/json' } : {}),
    ...(options.headers || {}),
  }
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }

  // 后端重启（约 8 秒）时会出现 5xx 或连接失败：
  // 只对幂等请求自动重试一次，避免下单等写操作重复执行
  const method = (options.method || 'GET').toUpperCase()
  const retryable =
    method === 'GET' ||
    path.startsWith('/api/auth/login') ||
    path.startsWith('/api/auth/register')
  const attempts = retryable ? 2 : 1

  let res = null
  for (let i = 0; i < attempts; i += 1) {
    try {
      res = await fetch(path, { ...options, headers })
    } catch {
      res = null
    }
    const shouldRetry = (res === null || res.status >= 500) && i < attempts - 1
    if (!shouldRetry) break
    await new Promise((resolve) => setTimeout(resolve, 800))
  }
  if (!res) {
    throw new Error('无法连接服务器，请稍后重试')
  }

  if (!res.ok) {
    const data = await res.json().catch(() => ({}))
    const fallback =
      res.status === 401
        ? '请先登录'
        : res.status === 403
          ? '没有操作权限'
          : res.status === 404
            ? '内容不存在或已下架'
            : res.status >= 500
              ? '服务暂时不可用，请稍后重试'
              : '操作失败，请稍后重试'
    const error = new Error(data.message || fallback)
    error.status = res.status
    if (
      res.status === 401 &&
      !path.startsWith('/api/auth/login') &&
      !path.startsWith('/api/auth/register')
    ) {
      window.dispatchEvent(new CustomEvent('auth:expired'))
    }
    throw error
  }
  if (res.status === 204) return null
  return res.json()
}

/* ---------------- 登录与个人资料 ---------------- */

export function login(username, password) {
  return request('/api/auth/login', {
    method: 'POST',
    body: JSON.stringify({ username, password }),
  })
}

export function register(payload) {
  return request('/api/auth/register', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function fetchMe() {
  return request('/api/auth/me')
}

export function fetchProfile() {
  return request('/api/profile')
}

export function updateProfile(payload) {
  return request('/api/profile', {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

/* ---------------- 菜品与分类 ---------------- */

export function fetchDishes(sort = 'default') {
  const params = new URLSearchParams({ sort })
  return request(`/api/dishes?${params}`)
}

export function fetchDish(id) {
  return request(`/api/dishes/${id}`)
}

export function fetchCategories() {
  return request('/api/categories')
}

/* ---------------- 订单 ---------------- */

/** 提交订单 */
export function submitOrder(items, address, options = {}) {
  return request('/api/orders', {
    method: 'POST',
    body: JSON.stringify({
      items: items.map((item) => ({
        dishId: item.dishId,
        count: item.count,
        specKey: item.specKey || 'default',
      })),
      address,
      pickupType: options.pickupType,
      remark: options.remark,
      couponCode: options.couponCode,
      contactName: options.contactName,
      contactPhone: options.contactPhone,
      tableware: options.tableware,
      pickupTime: options.pickupTime,
    }),
  })
}

/** 顾客订单分页列表；date 为 YYYY-MM-DD 时按日期筛选 */
export function fetchOrders(group = 'ALL', page = 0, size = 10, date = '') {
  const params = new URLSearchParams({ group, page: String(page), size: String(size) })
  if (date) params.set('date', date)
  return request(`/api/orders?${params}`)
}

/** 商家全部订单分页列表 */
export function fetchAdminOrders(group = 'KITCHEN', page = 0, size = 50) {
  const params = new URLSearchParams({ group, page: String(page), size: String(size) })
  return request(`/api/admin/orders?${params}`)
}

export function fetchOrder(id) {
  return request(`/api/orders/${id}`)
}

export function cancelOrder(id) {
  return request(`/api/orders/${id}/cancel`, { method: 'POST' })
}

/** 删除已结束订单（软删除，仅隐藏自己的记录） */
export function deleteOrder(id) {
  return request(`/api/orders/${id}`, { method: 'DELETE' })
}

/** 一键清理本人已结束订单 */
export function clearFinishedOrders() {
  return request('/api/orders/clear-finished', { method: 'POST' })
}

/** 修改待支付订单的取餐方式、配送地址与备注 */
export function updateOrderInfo(id, payload) {
  return request(`/api/orders/${id}/info`, {
    method: 'PATCH',
    body: JSON.stringify(payload),
  })
}

/** 顾客申请退款（已支付、未完成订单） */
export function requestRefund(id, reason) {
  return request(`/api/orders/${id}/refund`, {
    method: 'POST',
    body: JSON.stringify({ reason }),
  })
}

/** 商家同意退款 */
export function approveRefund(id) {
  return request(`/api/admin/orders/${id}/refund/approve`, { method: 'POST' })
}

/** 商家拒绝退款 */
export function rejectRefund(id, reply) {
  return request(`/api/admin/orders/${id}/refund/reject`, {
    method: 'POST',
    body: JSON.stringify({ reply }),
  })
}

export function payOrder(id, method) {
  return request(`/api/orders/${id}/pay`, {
    method: 'POST',
    body: JSON.stringify({ method }),
  })
}

export function updateOrderStatus(id, status) {
  return request(`/api/orders/${id}/status`, {
    method: 'POST',
    body: JSON.stringify({ status }),
  })
}

/* ---------------- 账户 / 优惠券 / 地址 / 收藏 ---------------- */

export function fetchAccount() {
  return request('/api/account')
}

/** 账户流水（最近 20 条） */
export function fetchAccountTransactions() {
  return request('/api/account/transactions')
}

/** 模拟充值：channel 为 BALANCE 或 CAMPUS_CARD */
export function rechargeAccount(amount, channel = 'BALANCE') {
  return request('/api/account/recharge', {
    method: 'POST',
    body: JSON.stringify({ amount, channel }),
  })
}

/** 营业时段状态（营业中 / 休息中） */
export function fetchBusinessHours() {
  return request('/api/business-hours')
}

export function fetchCoupons() {
  return request('/api/coupons')
}

/** 当前用户已使用的优惠券码（取消的订单不占用） */
export function fetchUsedCoupons() {
  return request('/api/coupons/used')
}

export function fetchAddresses() {
  return request('/api/addresses')
}

export function createAddress(payload) {
  return request('/api/addresses', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function updateAddress(id, payload) {
  return request(`/api/addresses/${id}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

export function deleteAddress(id) {
  return request(`/api/addresses/${id}`, { method: 'DELETE' })
}

export function setDefaultAddress(id) {
  return request(`/api/addresses/${id}/default`, { method: 'POST' })
}

export function fetchFavorites() {
  return request('/api/favorites')
}

export function fetchFavoriteIds() {
  return request('/api/favorites/ids')
}

export function addFavorite(dishId) {
  return request(`/api/favorites/${dishId}`, { method: 'POST' })
}

export function removeFavorite(dishId) {
  return request(`/api/favorites/${dishId}`, { method: 'DELETE' })
}

/* ---------------- 商家后台 ---------------- */

export function fetchAdminStats() {
  return request('/api/admin/stats')
}

export function fetchAdminDishes() {
  return request('/api/admin/dishes')
}

export function updateDish(id, patch) {
  return request(`/api/admin/dishes/${id}`, {
    method: 'PATCH',
    body: JSON.stringify(patch),
  })
}

export function createDish(payload) {
  return request('/api/admin/dishes', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function deleteDish(id) {
  return request(`/api/admin/dishes/${id}`, { method: 'DELETE' })
}

/* ---------------- 商家分类 ---------------- */

export function fetchAdminCategories() {
  return request('/api/admin/categories')
}

export function createCategory(payload) {
  return request('/api/admin/categories', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function updateCategory(id, payload) {
  return request(`/api/admin/categories/${id}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

export function deleteCategory(id) {
  return request(`/api/admin/categories/${id}`, { method: 'DELETE' })
}

/* ---------------- AI ---------------- */

/** AI 对话；后端不可用时返回兜底文案，避免界面卡住 */
export async function askAssistant(text, history = []) {
  try {
    return await request('/api/ai/chat', {
      method: 'POST',
      body: JSON.stringify({ message: text, history }),
    })
  } catch {
    return { text: 'AI 暂时联系不上，请稍后再试。' }
  }
}

/**
 * AI 流式对话：NDJSON 增量回调 onDelta(text)，返回最终元信息（dish/order）
 */
export async function askAssistantStream(text, history = [], onDelta = () => {}) {
  const res = await fetch('/api/ai/chat/stream', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ message: text, history }),
  })
  if (!res.ok || !res.body) {
    throw new Error('AI 流式请求失败')
  }

  const reader = res.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  let meta = {}
  while (true) {
    const { value, done } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true })
    let index
    while ((index = buffer.indexOf('\n')) >= 0) {
      const line = buffer.slice(0, index).trim()
      buffer = buffer.slice(index + 1)
      if (!line) continue
      let data
      try {
        data = JSON.parse(line)
      } catch {
        continue
      }
      if (data.type === 'delta' && data.text) {
        onDelta(data.text)
      } else if (data.type === 'done') {
        meta = data
      }
    }
  }
  return meta
}

/* ---------------- 订单评价 ---------------- */

export function createReview(orderId, rating, comment, tags = []) {
  return request(`/api/orders/${orderId}/review`, {
    method: 'POST',
    body: JSON.stringify({ rating, comment, tags }),
  })
}

export function fetchOrderReview(orderId) {
  return request(`/api/orders/${orderId}/review`)
}

export function fetchDishReviews(dishId) {
  return request(`/api/dishes/${dishId}/reviews`)
}

/* ---------------- 商家图片上传 ---------------- */

export function uploadImage(file) {
  const form = new FormData()
  form.append('file', file)
  return request('/api/admin/uploads', { method: 'POST', body: form })
}
