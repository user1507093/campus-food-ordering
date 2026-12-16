<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  approveRefund,
  cancelOrder,
  createCategory,
  createDish,
  deleteCategory,
  deleteDish,
  fetchAdminCategories,
  fetchAdminDishes,
  fetchAdminOrders,
  fetchAdminStats,
  fetchBusinessHours,
  rejectRefund,
  updateCategory,
  updateDish,
  updateOrderStatus,
  uploadImage,
} from '../api'
import AdminDashboard from '../components/AdminDashboard.vue'
import SpecEditor from '../components/SpecEditor.vue'
import { useAuthStore } from '../stores/auth'
import { useCartStore } from '../stores/cart'
import { iconUrl, photoUrl } from '../utils/icons'
import { formatTime, pickupText, statusClass, statusText } from '../utils/order'
import { buildSpecsPayload, cloneSpecs, parseSpecs } from '../utils/spec'

const auth = useAuthStore()
const cart = useCartStore()
const router = useRouter()

const tab = ref('dashboard')
const stats = ref({
  todayOrders: 0,
  todayRevenue: 0,
  pendingOrders: 0,
  pendingRefunds: 0,
  todayCompleted: 0,
  todayCancelled: 0,
  avgOrderValue: 0,
  topDishes: [],
  categorySales: [],
  statusCounts: {},
  trend: [],
  hourlyOrders: [],
  lowStock: [],
  recentOrders: [],
  dishCount: 0,
  onSaleDishes: 0,
})

const orders = ref([])
const dishes = ref([])
const categories = ref([])
const orderGroup = ref('KITCHEN')
const loadingOrders = ref(false)
const loadingDishes = ref(false)
const loadingCategories = ref(false)
const statsError = ref('')
const ordersError = ref('')
const dishesError = ref('')
const categoriesError = ref('')

// 出餐队列：已支付且处于待制作 / 制作中 / 待取餐的订单
const queueOrders = ref([])
const loadingQueue = ref(false)
const queueError = ref('')
const queueBusyId = ref(null)
// 当前时间戳：用于刷新等待时长，每 30 秒更新一次
const nowTs = ref(Date.now())
let clockTimer = null

// 新订单提醒
const knownOrderIds = ref(new Set())
let pollTimer = null
let pollReady = false

// 语音提醒：新订单提示音 + 中文播报（开关状态存本地）
const SOUND_KEY = 'campus-admin-sound'
const soundEnabled = ref(localStorage.getItem(SOUND_KEY) !== '0')
let audioCtx = null

function ensureAudio() {
  if (!audioCtx) {
    const Ctx = window.AudioContext || window.webkitAudioContext
    if (!Ctx) return null
    audioCtx = new Ctx()
  }
  if (audioCtx.state === 'suspended') {
    audioCtx.resume()
  }
  return audioCtx
}

/** 双音提示音：不依赖音频文件，浏览器直接合成 */
function playChime() {
  const ctx = ensureAudio()
  if (!ctx) return
  const now = ctx.currentTime
  ;[880, 1174].forEach((freq, index) => {
    const start = now + index * 0.18
    const osc = ctx.createOscillator()
    const gain = ctx.createGain()
    osc.type = 'sine'
    osc.frequency.value = freq
    gain.gain.setValueAtTime(0.0001, start)
    gain.gain.exponentialRampToValueAtTime(0.25, start + 0.02)
    gain.gain.exponentialRampToValueAtTime(0.0001, start + 0.22)
    osc.connect(gain)
    gain.connect(ctx.destination)
    osc.start(start)
    osc.stop(start + 0.24)
  })
}

/** 中文语音播报 */
function speak(text) {
  if (!('speechSynthesis' in window)) return
  window.speechSynthesis.cancel()
  const utterance = new SpeechSynthesisUtterance(text)
  utterance.lang = 'zh-CN'
  utterance.rate = 1.05
  utterance.volume = 1
  window.speechSynthesis.speak(utterance)
}

function toggleSound() {
  soundEnabled.value = !soundEnabled.value
  localStorage.setItem(SOUND_KEY, soundEnabled.value ? '1' : '0')
  if (soundEnabled.value) {
    ensureAudio()
    playChime()
    speak('语音提醒已开启')
    cart.showToast('语音提醒已开启')
  } else {
    if ('speechSynthesis' in window) window.speechSynthesis.cancel()
    cart.showToast('语音提醒已关闭')
  }
}

/** 切换页签并回到顶部，避免停在长列表中间 */
function switchTab(key) {
  tab.value = key
  window.scrollTo({ top: 0 })
  const app = document.getElementById('app')
  if (app) app.scrollTop = 0
}

// 菜品搜索：菜品多时快速定位
const dishSearch = ref('')
const filteredDishes = computed(() => {
  const keyword = dishSearch.value.trim()
  return keyword ? dishes.value.filter((dish) => dish.name.includes(keyword)) : dishes.value
})

// 营业状态：非营业时段顾客无法下单，商家需要提前知道
const hours = ref({ open: true, label: '营业中', message: '' })
let hoursTimer = null

async function loadHours() {
  try {
    hours.value = await fetchBusinessHours()
  } catch {
    /* 状态获取失败不影响后台使用 */
  }
}

/** 待处理订单数同步到浏览器标签标题，切到别的页签也能看到 */
function updateTitle() {
  const count = queueOrders.value.length
  document.title = count ? `(${count}) 待处理 · 校园点餐` : '校园点餐 · 第一食堂'
}

/** 新订单播报：提示音 + “您有一笔新的订单，取餐码 X” */
function announceNewOrders(fresh) {
  if (!soundEnabled.value || !fresh.length) return
  const latest = [...fresh].sort((a, b) => b.id - a.id)[0]
  const code = String(latest.pickupCode || '').split('').join(' ')
  const count = latest.totalCount || 1
  const more = fresh.length > 1 ? `，还有 ${fresh.length - 1} 笔新订单` : ''
  playChime()
  setTimeout(() => {
    speak(`您有一笔新的订单，取餐码 ${code}，共 ${count} 件${more}，请及时处理`)
  }, 650)
}

// 新增菜品
const dishFormOpen = ref(false)
const creatingDish = ref(false)
const newDishPhotoUploading = ref(false)
const newDish = ref(defaultDish())

// 规格编辑
const specEditingId = ref(null)
const specForm = ref(cloneSpecs())
const newSpecs = ref(cloneSpecs())

// 退款处理
const confirmApproveRefundId = ref(null)
const rejectingRefundId = ref(null)
const refundReply = ref('')
const refundBusyId = ref(null)
const knownRefundIds = ref(new Set())
let refundPollReady = false

// 软删除二次确认
const confirmDishDeleteId = ref(null)

// 图片加载失败回退
const failedDishPhotos = ref(new Set())
const newDishPhotoError = ref(false)

// 取消订单二次确认
const confirmCancelOrderId = ref(null)

// 分类管理
const categoryForm = ref({ key: '', label: '', sortOrder: 0 })
const editingCategoryId = ref(null)
const categorySaving = ref(false)
const confirmCategoryDeleteId = ref(null)

function defaultDish() {
  return {
    name: '',
    desc: '',
    price: 12,
    category: '',
    image: '正餐',
    photo: '',
    stock: 20,
    limitPerOrder: 5,
    supplyStart: '',
    supplyEnd: '',
    active: true,
  }
}

const orderGroups = [
  { key: 'REFUND', label: '退款申请' },
  { key: 'KITCHEN', label: '待处理' },
  { key: 'ALL', label: '全部' },
  { key: 'DONE', label: '已完成' },
  { key: 'CANCELLED', label: '已取消' },
]

const nextActions = {
  CREATED: { label: '接单', next: 'PREPARING' },
  PREPARING: { label: '出餐', next: 'READY' },
  READY: { label: '完成', next: 'COMPLETED' },
}

function nextAction(order) {
  return nextActions[order.status] || null
}

// 出餐队列：分组顺序与推进按钮文案
const queueGroupsMeta = [
  { key: 'CREATED', label: '待制作' },
  { key: 'PREPARING', label: '制作中' },
  { key: 'READY', label: '待取餐' },
]

const queueActions = {
  CREATED: { label: '开始制作', next: 'PREPARING', done: '已开始制作' },
  PREPARING: { label: '已出餐', next: 'READY', done: '已标记出餐' },
  READY: { label: '完成订单', next: 'COMPLETED', done: '已完成' },
}

/** 已支付判断：历史订单 payStatus 为空时后端视为已支付 */
function isPaid(order) {
  return !order.payStatus || order.payStatus === 'PAID'
}

/** 打印小票：新窗口生成 58mm 小票并调起打印 */
function printTicket(order) {
  const items = (order.items || [])
    .map(
      (item) =>
        `<tr><td>${item.name}${item.specText ? '（' + item.specText + '）' : ''}</td><td class="num">×${item.count}</td><td class="num">¥${item.price * item.count}</td></tr>`,
    )
    .join('')
  const html = `<!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
<title>小票 ${order.orderNo || order.id}</title>
<style>
  * { box-sizing: border-box; }
  body { width: 58mm; margin: 0 auto; padding: 4mm; font-family: "Microsoft YaHei", sans-serif; color: #000; font-size: 12px; }
  h1 { font-size: 15px; text-align: center; margin: 0 0 2mm; }
  .sub { text-align: center; font-size: 10px; margin-bottom: 2mm; }
  .code { text-align: center; font-size: 26px; font-weight: 700; letter-spacing: 2px; margin: 1mm 0 3mm; }
  .row { display: flex; justify-content: space-between; gap: 4mm; margin: 1mm 0; }
  table { width: 100%; border-collapse: collapse; margin: 2mm 0; }
  td { padding: 1mm 0; vertical-align: top; }
  .num { text-align: right; white-space: nowrap; }
  .line { border-top: 1px dashed #000; margin: 2mm 0; }
  .total { display: flex; justify-content: space-between; font-size: 15px; font-weight: 700; }
  .tip { margin-top: 3mm; font-size: 10px; line-height: 1.6; }
</style></head><body>
<h1>第一食堂 · 校园点餐</h1>
<div class="sub">${order.orderNo || ''}</div>
<div class="code">${order.pickupCode || '----'}</div>
<div class="row"><span>下单时间</span><span>${formatTime(order.createdAt)}</span></div>
<div class="row"><span>取餐方式</span><span>${pickupText(order.pickupType)}</span></div>
<div class="row"><span>${order.pickupType === 'PICKUP' ? '自取点' : '送达地址'}</span><span>${order.address || ''}</span></div>
${order.contactPhone ? `<div class="row"><span>联系人</span><span>${order.contactName || ''} ${order.contactPhone}</span></div>` : ''}
${order.pickupTime ? `<div class="row"><span>预约取餐</span><span>${order.pickupTime}</span></div>` : ''}
<div class="line"></div>
<table>${items}</table>
<div class="line"></div>
<div class="total"><span>合计（${order.totalCount} 份）</span><span>¥${order.totalPrice}</span></div>
${order.discount ? `<div class="row"><span>优惠 ${order.couponCode || ''}</span><span>-¥${order.discount}</span></div>` : ''}
<div class="tip">备注：${order.remark || '无'}<br>餐具：${order.tableware === 0 ? '不需要' : '需要'}</div>
</body></html>`
  const win = window.open('', '_blank', 'width=420,height=640')
  if (!win) {
    cart.showToast('请允许弹出窗口后再打印小票')
    return
  }
  win.document.write(html)
  win.document.close()
  win.focus()
  setTimeout(() => win.print(), 300)
}

/** 支付时间（毫秒），缺失时回退下单时间 */
function paidTimestamp(order) {
  const time = new Date(order.paidAt || order.createdAt || 0).getTime()
  return Number.isNaN(time) ? 0 : time
}

/** 等待分钟数：从支付时间（或下单时间）起算 */
function waitMinutes(order) {
  const start = paidTimestamp(order)
  if (!start) return 0
  return Math.max(0, Math.floor((nowTs.value - start) / 60000))
}

/** 队列菜品摘要：菜品名 × 数量，最多 3 行 */
function queueDishes(order) {
  return (order.items || []).slice(0, 3).map((item) => ({
    id: item.id,
    text: `${item.name}${item.specText ? '（' + item.specText + '）' : ''} × ${item.count}`,
  }))
}

// 三个分组，组内按支付时间升序（最早的在最前）
const queueGrouped = computed(() => {
  const buckets = { CREATED: [], PREPARING: [], READY: [] }
  queueOrders.value.forEach((order) => {
    if (buckets[order.status]) buckets[order.status].push(order)
  })
  return queueGroupsMeta.map((group) => ({
    ...group,
    items: buckets[group.key].sort((a, b) => paidTimestamp(a) - paidTimestamp(b)),
  }))
})

const queueCounts = computed(() => {
  const counts = { CREATED: 0, PREPARING: 0, READY: 0 }
  queueGrouped.value.forEach((group) => {
    counts[group.key] = group.items.length
  })
  return counts
})

/** 菜品摘要：首项 × 数量，多品显示"等 N 件" */
function dishSummary(order) {
  const items = order.items || []
  if (!items.length) return '—'
  const first = `${items[0].name}${items[0].specText ? '（' + items[0].specText + '）' : ''} × ${items[0].count}`
  return items.length > 1 ? `${first} 等 ${items.length} 件` : first
}

async function loadStats() {
  try {
    stats.value = await fetchAdminStats()
    statsError.value = ''
  } catch {
    statsError.value = '经营数据暂时加载失败'
  }
}

async function loadOrders() {
  loadingOrders.value = true
  ordersError.value = ''
  try {
    const data = await fetchAdminOrders(orderGroup.value, 0, 50)
    orders.value = data.content
    // 只在首次加载时初始化已知订单，避免切换分组后把旧订单当成新订单重复播报
    if (!pollReady) {
      knownOrderIds.value = new Set(data.content.map((order) => order.id))
      pollReady = true
    }
  } catch {
    ordersError.value = '订单暂时加载失败，请稍后重试'
  } finally {
    loadingOrders.value = false
  }
}

/** 出餐队列：复用 KITCHEN 分组（待制作 / 制作中 / 待取餐），只保留已支付订单 */
async function loadQueue() {
  loadingQueue.value = true
  queueError.value = ''
  try {
    const data = await fetchAdminOrders('KITCHEN', 0, 50)
    queueOrders.value = data.content.filter(isPaid)
    updateTitle()
  } catch {
    queueError.value = '出餐队列暂时加载失败，请稍后重试'
  } finally {
    loadingQueue.value = false
  }
}

async function loadDishes() {
  loadingDishes.value = true
  dishesError.value = ''
  try {
    dishes.value = await fetchAdminDishes()
  } catch {
    dishesError.value = '菜品暂时加载失败，请稍后重试'
  } finally {
    loadingDishes.value = false
  }
}

async function loadCategories() {
  loadingCategories.value = true
  categoriesError.value = ''
  try {
    categories.value = await fetchAdminCategories()
    if (!newDish.value.category && categories.value.length) {
      newDish.value.category = categories.value[0].categoryKey
    }
  } catch {
    categoriesError.value = '分类暂时加载失败，请稍后重试'
  } finally {
    loadingCategories.value = false
  }
}

async function refreshAll() {
  await Promise.all([loadStats(), loadOrders(), loadQueue(), loadDishes(), loadCategories()])
}

function switchGroup(key) {
  if (orderGroup.value === key) return
  orderGroup.value = key
  loadOrders()
}

async function advance(order) {
  const action = nextAction(order)
  if (!action) return
  try {
    await updateOrderStatus(order.id, action.next)
    cart.showToast(`订单已${action.label}`)
    await refreshAll()
  } catch (err) {
    cart.showToast(err.message || '操作失败')
  }
}

/** 队列内推进订单状态，提交中禁用按钮避免重复点击 */
async function queueAdvance(order) {
  const action = queueActions[order.status]
  if (!action || queueBusyId.value) return
  queueBusyId.value = order.id
  try {
    await updateOrderStatus(order.id, action.next)
    cart.showToast(`订单${action.done}`)
    await refreshAll()
  } catch (err) {
    cart.showToast(err.message || '操作失败')
  } finally {
    queueBusyId.value = null
  }
}

function askCancel(order) {
  if (confirmCancelOrderId.value === order.id) return
  confirmCancelOrderId.value = order.id
  cart.showToast('取消后不可恢复，请确认')
}

async function doCancel(order) {
  confirmCancelOrderId.value = null
  try {
    await cancelOrder(order.id)
    cart.showToast('订单已取消')
    await refreshAll()
  } catch (err) {
    cart.showToast(err.message || '取消失败')
  }
}

async function saveDish(dish, patch) {
  try {
    const updated = await updateDish(dish.id, patch)
    Object.assign(dish, updated)
    cart.showToast(`${dish.name}已更新`)
    await loadStats()
    return true
  } catch (err) {
    cart.showToast(err.message || '菜品更新失败')
    await loadDishes()
    return false
  }
}

function sellOut(dish) {
  dish.stock = 0
  saveDish(dish, { stock: 0 })
}

function restock(dish) {
  const stock = (dish.stock || 0) + 10
  dish.stock = stock
  saveDish(dish, { stock })
}

function saveSupply(dish) {
  saveDish(dish, {
    supplyStart: dish.supplyStart || '',
    supplyEnd: dish.supplyEnd || '',
  })
}

async function uploadPhoto(dish, event) {
  const file = event.target.files?.[0]
  if (!file) return
  try {
    const data = await uploadImage(file)
    await saveDish(dish, { photo: data.url })
  } catch (err) {
    cart.showToast(err.message || '图片上传失败')
  } finally {
    event.target.value = ''
  }
}

/** 新增菜品时先上传图片，保存时随表单提交 */
async function uploadNewDishPhoto(event) {
  const file = event.target.files?.[0]
  if (!file) return
  newDishPhotoUploading.value = true
  try {
    const data = await uploadImage(file)
    newDish.value.photo = data.url
    cart.showToast('图片已上传，保存后生效')
  } catch (err) {
    cart.showToast(err.message || '图片上传失败')
  } finally {
    newDishPhotoUploading.value = false
    event.target.value = ''
  }
}

function toggleDishForm() {
  dishFormOpen.value = !dishFormOpen.value
  if (dishFormOpen.value) {
    const category = categories.value[0]?.categoryKey || ''
    newDish.value = { ...defaultDish(), category }
    newSpecs.value = cloneSpecs()
    newDishPhotoError.value = false
  }
}

async function submitDish() {
  if (creatingDish.value) return
  if (!newDish.value.name.trim()) {
    cart.showToast('请填写菜名')
    return
  }
  if (!newDish.value.category) {
    cart.showToast('请选择分类')
    return
  }
  let specs
  try {
    specs = buildSpecsPayload(newSpecs.value)
  } catch (err) {
    cart.showToast(err.message)
    return
  }
  creatingDish.value = true
  try {
    await createDish({
      ...newDish.value,
      name: newDish.value.name.trim(),
      specs,
    })
    cart.showToast('菜品已新增')
    dishFormOpen.value = false
    await refreshAll()
  } catch (err) {
    cart.showToast(err.message || '新增失败')
  } finally {
    creatingDish.value = false
  }
}

function openSpecEditor(dish) {
  specEditingId.value = dish.id
  specForm.value = cloneSpecs(parseSpecs(dish))
}

async function saveSpecs(dish) {
  let payload
  try {
    payload = buildSpecsPayload(specForm.value)
  } catch (err) {
    cart.showToast(err.message)
    return
  }
  const ok = await saveDish(dish, { specs: payload })
  if (ok) {
    specEditingId.value = null
  }
}

function refundBadge(order) {
  const map = {
    REQUESTED: '退款申请',
    APPROVED: '已退款',
    REJECTED: '退款被拒',
  }
  return map[order.refundStatus] || ''
}

function payMethodText(order) {
  if (order.payMethod === 'CAMPUS_CARD') return '校园卡'
  if (order.payMethod === 'BALANCE') return '余额'
  return '未支付'
}

async function approveRefundOrder(order) {
  if (refundBusyId.value) return
  if (confirmApproveRefundId.value !== order.id) {
    confirmApproveRefundId.value = order.id
    cart.showToast('再点一次确认退款')
    setTimeout(() => {
      if (confirmApproveRefundId.value === order.id) confirmApproveRefundId.value = null
    }, 5000)
    return
  }
  refundBusyId.value = order.id
  try {
    const result = await approveRefund(order.id)
    cart.showToast(
      result.refunded ? `已退款 ¥${result.refunded} 给顾客` : '退款已处理',
    )
    confirmApproveRefundId.value = null
    await refreshAll()
  } catch (err) {
    cart.showToast(err.message || '退款处理失败')
  } finally {
    refundBusyId.value = null
  }
}

function askRejectRefund(order) {
  rejectingRefundId.value = order.id
  refundReply.value = ''
}

function cancelRejectRefund() {
  rejectingRefundId.value = null
  refundReply.value = ''
}

async function doRejectRefund(order) {
  if (refundBusyId.value) return
  refundBusyId.value = order.id
  try {
    await rejectRefund(order.id, refundReply.value.trim())
    cart.showToast('已拒绝退款申请')
    rejectingRefundId.value = null
    refundReply.value = ''
    await refreshAll()
  } catch (err) {
    cart.showToast(err.message || '退款处理失败')
  } finally {
    refundBusyId.value = null
  }
}

function goRefunds() {
  tab.value = 'orders'
  orderGroup.value = 'REFUND'
  loadOrders()
}

function goDishes() {
  tab.value = 'dishes'
  loadDishes()
}

async function removeDish(dish) {
  if (confirmDishDeleteId.value !== dish.id) {
    confirmDishDeleteId.value = dish.id
    cart.showToast('再点一次确认删除')
    setTimeout(() => {
      if (confirmDishDeleteId.value === dish.id) confirmDishDeleteId.value = null
    }, 5000)
    return
  }
  try {
    await deleteDish(dish.id)
    confirmDishDeleteId.value = null
    cart.showToast(`${dish.name}已删除`)
    await refreshAll()
  } catch (err) {
    cart.showToast(err.message || '删除失败')
  }
}

function resetCategoryForm() {
  editingCategoryId.value = null
  categoryForm.value = { key: '', label: '', sortOrder: 0 }
}

function editCategory(category) {
  editingCategoryId.value = category.id
  categoryForm.value = {
    key: category.categoryKey,
    label: category.label,
    sortOrder: category.sortOrder || 0,
  }
}

async function saveCategory() {
  if (categorySaving.value) return
  if (!categoryForm.value.label.trim()) {
    cart.showToast('请填写分类名称')
    return
  }
  categorySaving.value = true
  try {
    if (editingCategoryId.value) {
      await updateCategory(editingCategoryId.value, {
        label: categoryForm.value.label.trim(),
        sortOrder: categoryForm.value.sortOrder,
      })
      cart.showToast('分类已更新')
    } else {
      await createCategory({
        key: categoryForm.value.key.trim(),
        label: categoryForm.value.label.trim(),
        sortOrder: categoryForm.value.sortOrder,
      })
      cart.showToast('分类已新增')
    }
    resetCategoryForm()
    await Promise.all([loadCategories(), loadDishes(), loadStats()])
  } catch (err) {
    cart.showToast(err.message || '分类保存失败')
  } finally {
    categorySaving.value = false
  }
}

async function removeCategory(category) {
  if (confirmCategoryDeleteId.value !== category.id) {
    confirmCategoryDeleteId.value = category.id
    cart.showToast('再点一次确认删除')
    setTimeout(() => {
      if (confirmCategoryDeleteId.value === category.id) confirmCategoryDeleteId.value = null
    }, 5000)
    return
  }
  try {
    await deleteCategory(category.id)
    confirmCategoryDeleteId.value = null
    cart.showToast('分类已删除')
    await loadCategories()
  } catch (err) {
    cart.showToast(err.message || '删除失败')
  }
}

function categoryLabel(key) {
  return categories.value.find((item) => item.categoryKey === key)?.label || key
}

function markDishPhotoFailed(dish) {
  failedDishPhotos.value = new Set([...failedDishPhotos.value, dish.id])
}

watch(
  () => newDish.value.photo,
  () => {
    newDishPhotoError.value = false
  },
)

async function pollKitchen() {
  try {
    const [kitchen, refunds] = await Promise.all([
      fetchAdminOrders('KITCHEN', 0, 50).catch(() => null),
      fetchAdminOrders('REFUND', 0, 50).catch(() => null),
    ])

    if (kitchen) {
      const ids = new Set(kitchen.content.map((order) => order.id))
      if (pollReady) {
        const fresh = kitchen.content.filter((order) => !knownOrderIds.value.has(order.id))
        if (fresh.length) {
          cart.showToast(`有新订单 ${fresh[0].orderNo || '#' + fresh[0].id}`)
          announceNewOrders(fresh)
        }
      }
      knownOrderIds.value = ids
      pollReady = true
      // 轮询结果同时刷新出餐队列，避免重复请求
      queueOrders.value = kitchen.content.filter(isPaid)
      updateTitle()
      queueError.value = ''
      if (orderGroup.value === 'KITCHEN' && !loadingOrders.value) {
        orders.value = kitchen.content
        ordersError.value = ''
      }
    }

    if (refunds) {
      const refundIds = new Set(refunds.content.map((order) => order.id))
      if (refundPollReady) {
        const fresh = refunds.content.filter((order) => !knownRefundIds.value.has(order.id))
        if (fresh.length) {
          cart.showToast('有新的退款申请，请及时处理')
        }
      }
      knownRefundIds.value = refundIds
      refundPollReady = true
      if (orderGroup.value === 'REFUND' && !loadingOrders.value) {
        orders.value = refunds.content
        ordersError.value = ''
      }
    }

    try {
      stats.value = await fetchAdminStats()
      statsError.value = ''
    } catch {
      statsError.value = '经营数据暂时加载失败'
    }
  } catch {
    /* 轮询失败静默处理，等待下次 */
  }
}

function logout() {
  auth.logout()
  cart.showToast('已退出商家账号')
  router.replace('/login')
}

/** 切换页签时主动刷新，避免看到旧库存/旧分类 */
watch(tab, (value) => {
  if (value === 'dashboard') {
    loadStats()
  } else if (value === 'orders') {
    loadOrders()
  } else if (value === 'dishes') {
    loadDishes()
  } else if (value === 'categories') {
    loadCategories()
  }
})

onMounted(() => {
  refreshAll()
  loadHours()
  hoursTimer = setInterval(loadHours, 60000)
  pollTimer = setInterval(pollKitchen, 10000)
  clockTimer = setInterval(() => {
    nowTs.value = Date.now()
  }, 30000)
  // 浏览器要求用户手势后才能出声：首次点击页面时解锁音频
  const unlock = () => {
    ensureAudio()
    window.removeEventListener('pointerdown', unlock)
  }
  window.addEventListener('pointerdown', unlock)
})

onUnmounted(() => {
  if (pollTimer) clearInterval(pollTimer)
  if (clockTimer) clearInterval(clockTimer)
  if (hoursTimer) clearInterval(hoursTimer)
  document.title = '校园点餐 · 第一食堂'
})
</script>

<template>
  <section class="admin-page">
    <header class="admin-head">
      <div>
        <p class="kicker">商家工作台</p>
        <h1 class="title">第一食堂</h1>
        <p class="head-status" :class="{ closed: !hours.open }">
          <i class="head-dot"></i>
          {{ hours.label }}<span v-if="hours.message"> · {{ hours.message }}</span>
        </p>
      </div>
      <div class="head-right">
        <button
          class="sound-toggle"
          :class="{ on: soundEnabled }"
          type="button"
          :title="soundEnabled ? '点击关闭语音提醒' : '点击开启语音提醒'"
          @click="toggleSound"
        >
          <i class="sound-dot"></i>
          <span>语音{{ soundEnabled ? '开' : '关' }}</span>
        </button>
        <span class="admin-user">{{ auth.displayName }}</span>
        <RouterLink to="/menu" class="exit-link">顾客端</RouterLink>
        <button class="exit-link" type="button" @click="logout">退出</button>
      </div>
    </header>

    <!-- 页签 -->
    <div class="admin-tabs">
      <button
        class="admin-tab"
        :class="{ active: tab === 'dashboard' }"
        type="button"
        @click="switchTab('dashboard')"
      >
        经营看板
      </button>
      <button
        class="admin-tab"
        :class="{ active: tab === 'orders' }"
        type="button"
        @click="switchTab('orders')"
      >
        订单处理
      </button>
      <button
        class="admin-tab"
        :class="{ active: tab === 'dishes' }"
        type="button"
        @click="switchTab('dishes')"
      >
        菜品管理
      </button>
      <button
        class="admin-tab"
        :class="{ active: tab === 'categories' }"
        type="button"
        @click="switchTab('categories')"
      >
        分类管理
      </button>
    </div>

    <AdminDashboard
      v-if="tab === 'dashboard'"
      :stats="stats"
      :error="statsError"
      :categories="categories"
      @retry="loadStats"
      @go-refunds="goRefunds"
      @go-dishes="goDishes"
    />

    <!-- 订单处理 -->
    <div v-else-if="tab === 'orders'">
      <!-- 出餐队列 -->
      <section class="queue-card">
        <div class="queue-head">
          <div>
            <h2 class="queue-title">出餐队列</h2>
            <p class="queue-sub">已支付且未完成的订单，等待最久的排在最前</p>
          </div>
          <div class="queue-stats">
            <span class="queue-stat">待制作 <strong>{{ queueCounts.CREATED }}</strong></span>
            <span class="queue-stat">制作中 <strong>{{ queueCounts.PREPARING }}</strong></span>
            <span class="queue-stat">待取餐 <strong>{{ queueCounts.READY }}</strong></span>
          </div>
        </div>

        <p v-if="queueError" class="hint">{{ queueError }}</p>
        <p v-else-if="loadingQueue && !queueOrders.length" class="hint">加载中…</p>
        <p v-else-if="!queueOrders.length" class="hint">暂无待出餐订单</p>
        <div v-else class="queue-groups">
          <div v-for="group in queueGrouped" :key="group.key" class="queue-group">
            <p class="queue-group-head">
              {{ group.label }}
              <span class="queue-group-count">{{ group.items.length }} 单</span>
            </p>
            <p v-if="!group.items.length" class="queue-group-empty">暂无</p>
            <article v-for="order in group.items" :key="order.id" class="queue-item">
              <strong class="queue-code">{{ order.pickupCode || '----' }}</strong>
              <div class="queue-item-info">
                <p class="queue-dishes">
                  <span v-for="dish in queueDishes(order)" :key="dish.id">{{ dish.text }}</span>
                </p>
                <p class="queue-meta">
                  {{ pickupText(order.pickupType) }}
                  <template v-if="order.pickupType === 'DELIVERY' && order.address">
                    · {{ order.address }}
                  </template>
                  <template v-if="order.contactPhone">
                    · {{ order.contactName || '收货人' }} {{ order.contactPhone }}
                  </template>
                </p>
                <p class="queue-meta">
                  下单 {{ formatTime(order.createdAt) }}
                  <span class="queue-wait" :class="{ warn: waitMinutes(order) > 15 }">
                    已等待 {{ waitMinutes(order) }} 分钟
                  </span>
                </p>
              </div>
              <button
                class="primary-btn queue-btn"
                type="button"
                :disabled="queueBusyId === order.id"
                @click="queueAdvance(order)"
              >
                {{ queueBusyId === order.id ? '处理中…' : queueActions[order.status].label }}
              </button>
            </article>
          </div>
        </div>
      </section>

      <div class="filter-tabs">
        <button
          v-for="group in orderGroups"
          :key="group.key"
          class="filter-tab"
          :class="{ active: orderGroup === group.key }"
          type="button"
          @click="switchGroup(group.key)"
        >
          {{ group.label }}
        </button>
      </div>

      <div v-if="ordersError" class="hint">
        <p>{{ ordersError }}</p>
        <button class="retry-btn" type="button" @click="loadOrders">重新加载</button>
      </div>
      <p v-else-if="loadingOrders" class="hint">加载中…</p>
      <div v-else-if="orders.length" class="order-list">
        <article v-for="order in orders" :key="order.id" class="order-card">
          <div class="order-head">
            <span class="order-no">{{ order.orderNo || '#' + order.id }}</span>
            <span class="order-tags">
              <span
                v-if="refundBadge(order)"
                class="refund-tag"
                :class="order.refundStatus.toLowerCase()"
              >
                {{ refundBadge(order) }}
              </span>
              <span class="status" :class="statusClass(order.status)">
                {{ statusText(order.status, order.pickupType) }}
              </span>
            </span>
          </div>
          <p class="order-dishes">{{ dishSummary(order) }}</p>
          <p v-if="order.pickupCode" class="order-code">
            取餐码 <strong>{{ order.pickupCode }}</strong>
            <span class="order-type">{{ pickupText(order.pickupType) }}</span>
          </p>
          <p v-if="order.remark" class="order-extra">备注：{{ order.remark }}</p>
          <p v-if="order.pickupType === 'DELIVERY'" class="order-extra">
            送至：{{ order.address }}
            <template v-if="order.contactPhone">
              （{{ order.contactName || '收货人' }} {{ order.contactPhone }}）
            </template>
          </p>
          <p v-if="order.tableware === 0" class="order-extra">餐具：不需要</p>
          <p class="order-extra">
            支付：{{ order.payStatus === 'REFUNDED' ? '已退款' : payMethodText(order) }}
            <span v-if="order.refundReason" class="refund-reason">
              · 退款原因：{{ order.refundReason }}
            </span>
          </p>
          <div class="order-foot">
            <span class="order-meta">{{ formatTime(order.createdAt) }}</span>
            <span class="order-price"><em>¥</em>{{ order.totalPrice }}</span>
          </div>
          <div class="order-actions">
            <template v-if="order.refundStatus === 'REQUESTED'">
              <button
                class="primary-btn"
                type="button"
                :disabled="refundBusyId === order.id"
                @click="approveRefundOrder(order)"
              >
                {{ confirmApproveRefundId === order.id ? '确认退款' : '同意退款' }}
              </button>
              <button class="ghost-btn" type="button" @click="askRejectRefund(order)">
                拒绝退款
              </button>
            </template>
            <template v-else>
              <button
                v-if="nextAction(order)"
                class="primary-btn"
                type="button"
                @click="advance(order)"
              >
                {{ nextAction(order).label }}
              </button>
              <template v-if="order.status === 'CREATED'">
                <template v-if="confirmCancelOrderId === order.id">
                  <button class="danger-btn" type="button" @click="doCancel(order)">
                    确认取消
                  </button>
                  <button
                    class="ghost-btn"
                    type="button"
                    @click="confirmCancelOrderId = null"
                  >
                    再想想
                  </button>
                </template>
                <button v-else class="ghost-btn" type="button" @click="askCancel(order)">
                  取消订单
                </button>
              </template>
            </template>
            <button class="ghost-btn" type="button" @click="printTicket(order)">
              打印小票
            </button>
          </div>
          <div v-if="rejectingRefundId === order.id" class="reject-box">
            <input
              v-model="refundReply"
              type="text"
              maxlength="100"
              placeholder="拒绝原因（选填）"
            />
            <div class="reject-actions">
              <button class="ghost-btn" type="button" @click="cancelRejectRefund">取消</button>
              <button
                class="danger-btn"
                type="button"
                :disabled="refundBusyId === order.id"
                @click="doRejectRefund(order)"
              >
                确认拒绝
              </button>
            </div>
          </div>
        </article>
      </div>
      <p v-else class="hint">暂无订单</p>
    </div>

    <!-- 菜品管理 -->
    <div v-else-if="tab === 'dishes'">
      <div class="section-head">
        <span class="section-hint">共 {{ filteredDishes.length }} 道菜</span>
        <button class="add-dish-btn" type="button" @click="toggleDishForm">
          {{ dishFormOpen ? '收起表单' : '+ 新增菜品' }}
        </button>
      </div>

      <div class="dish-search">
        <i class="icon icon-search"></i>
        <input v-model="dishSearch" type="text" placeholder="搜索菜名" />
        <button v-if="dishSearch" type="button" aria-label="清空搜索" @click="dishSearch = ''">
          <i class="icon icon-close"></i>
        </button>
      </div>

      <div v-if="dishFormOpen" class="new-dish-card">
        <div class="new-dish-grid">
          <label class="new-field">
            <span>菜名</span>
            <input v-model="newDish.name" type="text" maxlength="50" />
          </label>
          <label class="new-field">
            <span>价格</span>
            <input v-model.number="newDish.price" type="number" min="1" />
          </label>
          <label class="new-field">
            <span>分类</span>
            <select v-model="newDish.category">
              <option v-for="category in categories" :key="category.id" :value="category.categoryKey">
                {{ category.label }}
              </option>
            </select>
          </label>
          <label class="new-field">
            <span>库存</span>
            <input v-model.number="newDish.stock" type="number" min="0" />
          </label>
          <label class="new-field">
            <span>限购</span>
            <input v-model.number="newDish.limitPerOrder" type="number" min="1" />
          </label>
          <label class="new-field">
            <span>供应开始</span>
            <input v-model="newDish.supplyStart" type="time" />
          </label>
          <label class="new-field">
            <span>供应结束</span>
            <input v-model="newDish.supplyEnd" type="time" />
          </label>
          <label class="new-field full">
            <span>描述</span>
            <input v-model="newDish.desc" type="text" maxlength="100" />
          </label>
          <label class="new-field full">
            <span>菜品图片（可选）</span>
            <input
              type="file"
              accept="image/*"
              :disabled="newDishPhotoUploading"
              @change="uploadNewDishPhoto"
            />
            <small v-if="newDishPhotoUploading" class="photo-hint">上传中…</small>
            <small v-else-if="newDish.photo" class="photo-hint">已上传，保存后生效</small>
            <small v-else class="photo-hint">支持 jpg/png/webp，不超过 5MB</small>
          </label>
          <img
            v-if="newDish.photo && !newDishPhotoError"
            class="new-dish-photo"
            :src="photoUrl(newDish.photo)"
            alt="菜品图片预览"
            @error="newDishPhotoError = true"
          />
          <details class="new-field full spec-details">
            <summary>规格设置（选填）</summary>
            <SpecEditor v-model="newSpecs" />
          </details>
        </div>
        <div class="new-dish-actions">
          <label class="new-check">
            <input v-model="newDish.active" type="checkbox" />
            <span>立即上架</span>
          </label>
          <button class="ghost-btn" type="button" @click="dishFormOpen = false">取消</button>
          <button class="primary-btn" type="button" :disabled="creatingDish" @click="submitDish">
            {{ creatingDish ? '保存中…' : '保存菜品' }}
          </button>
        </div>
      </div>

      <div v-if="dishesError" class="hint">
        <p>{{ dishesError }}</p>
        <button class="retry-btn" type="button" @click="loadDishes">重新加载</button>
      </div>
      <p v-else-if="loadingDishes" class="hint">加载中…</p>
      <div v-else class="dish-list">
        <p v-if="!filteredDishes.length" class="hint">没有找到「{{ dishSearch }}」</p>
        <article v-for="dish in filteredDishes" :key="dish.id" class="dish-card">
          <div class="dish-head">
            <div class="dish-thumb">
              <img
                v-if="dish.photo && !failedDishPhotos.has(dish.id)"
                :src="photoUrl(dish.photo)"
                :alt="dish.name"
                @error="markDishPhotoFailed(dish)"
              />
              <i v-else class="icon" :style="{ '--icon': iconUrl(dish.image) }"></i>
            </div>
            <div class="dish-info">
              <h3 class="dish-name">{{ dish.name }}</h3>
              <p class="dish-sub">
                {{ categoryLabel(dish.category) }} · 销量 {{ dish.sales || 0 }} ·
                <span :class="{ off: dish.active === false }">
                  {{ dish.active === false ? '已下架' : '在售' }}
                </span>
              </p>
              <label class="upload-btn">
                更换图片
                <input type="file" accept="image/*" hidden @change="uploadPhoto(dish, $event)" />
              </label>
            </div>
          </div>

          <div class="dish-controls">
            <label class="field">
              <span>库存</span>
              <input
                v-model.number="dish.stock"
                type="number"
                min="0"
                @change="saveDish(dish, { stock: dish.stock })"
              />
            </label>
            <label class="field">
              <span>价格</span>
              <input
                v-model.number="dish.price"
                type="number"
                min="1"
                @change="saveDish(dish, { price: dish.price })"
              />
            </label>
            <label class="field">
              <span>限购</span>
              <input
                v-model.number="dish.limitPerOrder"
                type="number"
                min="1"
                @change="saveDish(dish, { limitPerOrder: dish.limitPerOrder })"
              />
            </label>
            <label class="field">
              <span>供应</span>
              <input
                v-model="dish.supplyStart"
                class="time-input"
                type="time"
                @change="saveSupply(dish)"
              />
              <span>-</span>
              <input
                v-model="dish.supplyEnd"
                class="time-input"
                type="time"
                @change="saveSupply(dish)"
              />
            </label>
          </div>
          <p class="supply-tip">供应时段留空表示全天供应</p>

          <div class="dish-actions">
            <button class="ghost-btn" type="button" @click="sellOut(dish)">沽清</button>
            <button class="ghost-btn" type="button" @click="restock(dish)">补货 +10</button>
            <button
              class="ghost-btn"
              type="button"
              @click="saveDish(dish, { active: dish.active === false })"
            >
              {{ dish.active === false ? '上架' : '下架' }}
            </button>
            <button class="ghost-btn" type="button" @click="openSpecEditor(dish)">编辑规格</button>
            <button class="ghost-btn danger" type="button" @click="removeDish(dish)">
              {{ confirmDishDeleteId === dish.id ? '再点一次删除' : '删除' }}
            </button>
          </div>

          <div v-if="specEditingId === dish.id" class="spec-editor">
            <SpecEditor v-model="specForm" />
            <div class="spec-actions">
              <button class="ghost-btn" type="button" @click="specEditingId = null">取消</button>
              <button class="primary-btn" type="button" @click="saveSpecs(dish)">保存规格</button>
            </div>
          </div>
        </article>
      </div>
    </div>

    <!-- 分类管理 -->
    <div v-else>
      <div class="new-dish-card">
        <div class="new-dish-grid">
          <label class="new-field">
            <span>分类标识</span>
            <input
              v-model="categoryForm.key"
              type="text"
              maxlength="20"
              placeholder="英文小写，如 soup"
              :disabled="!!editingCategoryId"
            />
          </label>
          <label class="new-field">
            <span>显示名称</span>
            <input v-model="categoryForm.label" type="text" maxlength="20" placeholder="如 汤类" />
          </label>
          <label class="new-field">
            <span>排序</span>
            <input v-model.number="categoryForm.sortOrder" type="number" />
          </label>
        </div>
        <div class="new-dish-actions">
          <button v-if="editingCategoryId" class="ghost-btn" type="button" @click="resetCategoryForm">
            取消编辑
          </button>
          <button class="primary-btn" type="button" :disabled="categorySaving" @click="saveCategory">
            {{ categorySaving ? '保存中…' : editingCategoryId ? '保存修改' : '新增分类' }}
          </button>
        </div>
      </div>

      <div v-if="categoriesError" class="hint">
        <p>{{ categoriesError }}</p>
        <button class="retry-btn" type="button" @click="loadCategories">重新加载</button>
      </div>
      <p v-else-if="loadingCategories" class="hint">加载中…</p>
      <div v-else class="category-list">
        <article v-for="category in categories" :key="category.id" class="category-row">
          <div class="category-main">
            <strong class="category-name">{{ category.label }}</strong>
            <span class="category-key">{{ category.categoryKey }} · 排序 {{ category.sortOrder }}</span>
          </div>
          <div class="category-actions">
            <button class="ghost-btn" type="button" @click="editCategory(category)">改名</button>
            <button class="ghost-btn danger" type="button" @click="removeCategory(category)">
              {{ confirmCategoryDeleteId === category.id ? '再点一次删除' : '删除' }}
            </button>
          </div>
        </article>
      </div>
      <p class="supply-tip">分类下还有菜品时不能删除；分类标识创建后不可修改。</p>
    </div>
  </section>
</template>

<style scoped>
.admin-page {
  padding-top: 12px;
}

.admin-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.head-right {
  display: flex;
  align-items: center;
  gap: 6px;
}

/* 语音提醒开关 */
.sound-toggle {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 10px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-text-sub);
  font-size: 11px;
  cursor: pointer;
}

.sound-toggle.on {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-weight: 600;
}

.sound-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background-color: currentColor;
}

.sound-toggle.on .sound-dot {
  animation: sound-pulse 1.6s ease-in-out infinite;
}

@keyframes sound-pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.25;
  }
}

.admin-user {
  max-width: 64px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--c-text-sub);
  font-size: 12px;
}

.kicker {
  color: var(--c-text-sub);
  font-size: 12px;
}

.title {
  margin-top: 2px;
  font-size: 30px;
  font-weight: 700;
}

.exit-link {
  padding: 7px 14px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-text-sub);
  font-size: 12px;
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
  margin-top: 14px;
}

.stat-card {
  padding: 12px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.stat-label {
  color: var(--c-text-sub);
  font-size: 12px;
}

.stat-value {
  display: block;
  margin-top: 4px;
  font-size: 24px;
  font-weight: 700;
}

.stat-value.accent {
  color: var(--c-accent);
}

.stat-sub {
  display: block;
  margin-top: 2px;
  color: var(--c-text-sub);
  font-size: 10px;
}

/* 今日热销 */
.top-card {
  margin-top: 10px;
  padding: 12px 14px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.top-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
}

.top-title {
  font-size: 14px;
  font-weight: 700;
}

.top-sub {
  color: var(--c-text-sub);
  font-size: 11px;
}

.top-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 0;
  border-bottom: 1px dashed var(--c-border);
}

.top-row:last-child {
  border-bottom: none;
}

.top-rank {
  width: 18px;
  height: 18px;
  flex-shrink: 0;
  border-radius: 50%;
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-size: 10px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.top-name {
  flex: 1;
  font-size: 13px;
}

.top-count {
  color: var(--c-accent);
  font-size: 12px;
}

/* 新增菜品 / 分类 */
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.section-hint {
  color: var(--c-text-sub);
  font-size: 12px;
}

.add-dish-btn {
  padding: 7px 14px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-primary);
  font-size: 12px;
  cursor: pointer;
}

.new-dish-card {
  margin-bottom: 12px;
  padding: 14px;
  background-color: var(--c-card);
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.new-dish-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 8px;
}

.new-field {
  display: flex;
  flex-direction: column;
  gap: 3px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.new-field.full {
  grid-column: 1 / -1;
}

.spec-details summary {
  color: var(--c-text-sub);
  font-size: 11px;
  cursor: pointer;
  list-style: none;
}

.photo-hint {
  color: var(--c-text-sub);
  font-size: 11px;
}

.new-dish-photo {
  grid-column: 1 / -1;
  width: 100%;
  max-height: 140px;
  object-fit: cover;
  border: 1px solid var(--c-border);
  border-radius: 10px;
}

.spec-details summary::before {
  content: '▸ ';
}

.spec-details[open] summary::before {
  content: '▾ ';
}

.spec-details[open] summary {
  margin-bottom: 4px;
}

.new-field input,
.new-field select,
.new-field textarea {
  width: 100%;
  min-height: 32px;
  padding: 0 8px;
  border: 1px solid var(--c-border);
  border-radius: 7px;
  background-color: var(--c-pill-bg);
  color: var(--c-text);
  font-family: inherit;
  font-size: 12px;
  outline: none;
}

.new-field textarea {
  padding: 6px 8px;
  font-family: monospace;
  resize: vertical;
}

.new-field input:focus,
.new-field select:focus,
.new-field textarea:focus {
  border-color: var(--c-focus);
}

.new-dish-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
}

.new-dish-actions .primary-btn {
  flex: 1;
  padding: 9px 0;
}

.new-check {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-right: auto;
  color: var(--c-text-sub);
  font-size: 12px;
}

/* 规格编辑 */
.spec-editor {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed var(--c-border);
}

.spec-editor textarea {
  width: 100%;
  padding: 8px;
  border: 1px solid var(--c-border);
  border-radius: 7px;
  background-color: var(--c-pill-bg);
  font-family: monospace;
  font-size: 11px;
  outline: none;
  resize: vertical;
}

.spec-actions {
  display: flex;
  gap: 8px;
  margin-top: 6px;
}

.spec-actions .primary-btn {
  flex: 1;
  padding: 8px 0;
}

.ghost-btn.danger {
  color: var(--c-accent);
}

/* 分类列表 */
.category-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.category-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 12px 14px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.category-name {
  font-size: 14px;
  font-weight: 600;
}

.category-key {
  display: block;
  margin-top: 2px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.category-actions {
  display: flex;
  gap: 6px;
}

.admin-tabs {
  display: flex;
  gap: 8px;
  margin: 16px 0 12px;
}

.admin-tab {
  flex: 1;
  padding: 9px 0;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-pill-bg);
  color: var(--c-text-sub);
  font-size: 13px;
  cursor: pointer;
}

.admin-tab.active {
  border-color: var(--c-primary);
  background-color: var(--c-primary);
  color: #fff;
  font-weight: 600;
}

.filter-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
  overflow-x: auto;
}

.filter-tab {
  flex-shrink: 0;
  padding: 5px 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-pill-bg);
  color: var(--c-text-sub);
  font-size: 12px;
  cursor: pointer;
}

.filter-tab.active {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-weight: 600;
}

.hint {
  padding: 24px 0;
  text-align: center;
  color: var(--c-text-sub);
  font-size: 13px;
}

.inline-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 10px;
  padding: 9px 12px;
  border: 1px solid var(--c-border);
  border-radius: 8px;
  background-color: var(--c-card);
  color: var(--c-accent);
  font-size: 12px;
}

.retry-btn {
  flex-shrink: 0;
  padding: 5px 12px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-primary);
  font-size: 11px;
  cursor: pointer;
}

.order-list,
.dish-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.order-card,
.dish-card {
  padding: 14px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.order-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.order-no {
  color: var(--c-text-sub);
  font-size: 12px;
}

.status {
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  font-size: 11px;
  font-weight: 600;
}

.status.created {
  background-color: var(--c-green-light);
  color: var(--c-primary);
}

.status.pending {
  background-color: var(--c-focus);
  color: #fff;
}

.status.preparing {
  background-color: var(--c-bubble);
  color: var(--c-primary);
}

.status.ready {
  background-color: var(--c-accent);
  color: #fff;
}

.status.completed,
.status.cancelled {
  background-color: var(--c-row-bg);
  color: var(--c-text-sub);
}

.order-dishes {
  margin-top: 8px;
  font-size: 15px;
  font-weight: 600;
  line-height: 1.5;
}

.order-code {
  margin-top: 6px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.order-code strong {
  color: var(--c-primary);
  font-size: 15px;
  letter-spacing: 2px;
}

.order-type {
  margin-left: 8px;
}

.order-foot {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-top: 6px;
}

.order-meta {
  color: var(--c-text-sub);
  font-size: 12px;
}

.order-price {
  color: var(--c-accent);
  font-size: 18px;
  font-weight: 700;
}

.order-price em {
  font-style: normal;
  font-size: 11px;
  margin-right: 1px;
}

.order-actions {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}

.primary-btn {
  flex: 1;
  padding: 9px 0;
  border: none;
  border-radius: 8px;
  background-color: var(--c-primary);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.ghost-btn {
  padding: 8px 12px;
  border: 1px solid var(--c-border);
  border-radius: 8px;
  background-color: var(--c-card);
  color: var(--c-text-sub);
  font-size: 12px;
  cursor: pointer;
}

.danger-btn {
  padding: 8px 12px;
  border: none;
  border-radius: 8px;
  background-color: var(--c-accent);
  color: #fff;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.dish-head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.dish-thumb {
  width: 52px;
  height: 52px;
  flex-shrink: 0;
  border-radius: 10px;
  background-color: var(--c-bubble);
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.dish-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.dish-thumb .icon {
  width: 52%;
  height: 52%;
  background-color: var(--c-primary);
  opacity: 0.35;
}

.dish-info {
  flex: 1;
  min-width: 0;
}

.dish-name {
  font-size: 15px;
  font-weight: 600;
}

.dish-sub {
  margin-top: 2px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.dish-sub .off {
  color: var(--c-accent);
}

.upload-btn {
  display: inline-block;
  margin-top: 4px;
  color: var(--c-primary);
  font-size: 11px;
  cursor: pointer;
}

.upload-btn:hover {
  text-decoration: underline;
}

.dish-controls {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 10px;
}

.field {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.field input {
  width: 64px;
  height: 30px;
  padding: 0 8px;
  border: 1px solid var(--c-border);
  border-radius: 7px;
  background-color: var(--c-pill-bg);
  font-size: 13px;
  outline: none;
}

.field input.time-input {
  width: 84px;
}

.supply-tip {
  margin-top: 6px;
  color: var(--c-text-sub);
  font-size: 10px;
}

.field input:focus {
  border-color: var(--c-focus);
}

.dish-actions {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}

.dish-actions .ghost-btn {
  flex: 1;
  padding: 7px 0;
}

/* 四个页签在 375px 画布内等分 */
.admin-tabs {
  gap: 6px;
}

.admin-tab {
  padding: 8px 0;
  font-size: 12px;
}

.order-tags {
  display: flex;
  align-items: center;
  gap: 6px;
}

.refund-tag {
  padding: 2px 7px;
  border-radius: var(--radius-pill);
  font-size: 10px;
  font-weight: 600;
  white-space: nowrap;
}

.refund-tag.requested {
  background-color: var(--c-accent);
  color: #fff;
}

.refund-tag.approved {
  background-color: var(--c-green-light);
  color: var(--c-primary);
}

.refund-tag.rejected {
  background-color: var(--c-row-bg);
  color: var(--c-accent);
}

.order-extra {
  margin-top: 4px;
  color: var(--c-text-sub);
  font-size: 11px;
  line-height: 1.5;
}

.refund-reason {
  color: var(--c-accent);
}

.reject-box {
  margin-top: 8px;
  padding: 8px;
  border: 1px dashed var(--c-border);
  border-radius: 8px;
  background-color: var(--c-pill-bg);
}

.reject-box input {
  width: 100%;
  height: 32px;
  padding: 0 8px;
  border: 1px solid var(--c-border);
  border-radius: 7px;
  background-color: var(--c-card);
  color: var(--c-text);
  font-family: inherit;
  font-size: 12px;
  outline: none;
}

.reject-box input:focus {
  border-color: var(--c-focus);
}

.reject-actions {
  display: flex;
  justify-content: flex-end;
  gap: 6px;
  margin-top: 6px;
}

/* 出餐队列 */
.queue-card {
  margin-bottom: 12px;
  padding: 12px 14px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.queue-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.queue-title {
  font-size: 14px;
  font-weight: 700;
}

.queue-sub {
  margin-top: 2px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.queue-stats {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.queue-stat {
  padding: 3px 9px;
  border-radius: var(--radius-pill);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-size: 11px;
  white-space: nowrap;
}

.queue-stat strong {
  font-size: 13px;
  font-weight: 700;
}

.queue-groups {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 10px;
}

.queue-group-head {
  display: flex;
  align-items: baseline;
  gap: 6px;
  color: var(--c-text);
  font-size: 12px;
  font-weight: 600;
}

.queue-group-count {
  color: var(--c-text-sub);
  font-size: 11px;
  font-weight: 400;
}

.queue-group-empty {
  padding: 4px 0;
  color: var(--c-text-sub);
  font-size: 11px;
}

.queue-item {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 6px;
  padding: 10px 12px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: 10px;
}

.queue-code {
  min-width: 64px;
  color: var(--c-primary);
  font-size: 28px;
  font-weight: 800;
  line-height: 1.1;
  letter-spacing: 1px;
  text-align: center;
  font-variant-numeric: tabular-nums;
}

.queue-item-info {
  flex: 1;
  min-width: 0;
}

.queue-dishes span {
  display: block;
  overflow: hidden;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.5;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.queue-meta {
  margin-top: 2px;
  color: var(--c-text-sub);
  font-size: 11px;
  line-height: 1.5;
}

.queue-wait {
  margin-left: 6px;
}

.queue-wait.warn {
  color: var(--c-accent);
  font-weight: 600;
}

.queue-btn {
  flex: 0 0 auto;
  padding: 8px 10px;
  font-size: 12px;
  white-space: nowrap;
}

.queue-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

/* ============ 商家后台可读性与触控优化 ============ */
/* 页签吸顶，滚动长列表时也能切换 */
.admin-tabs {
  position: sticky;
  top: 0;
  z-index: 20;
  gap: 6px;
  margin: 12px -16px 12px;
  padding: 8px 16px;
  background-color: var(--c-bg);
}

.admin-tab {
  min-height: 40px;
  padding: 10px 0;
  font-size: 13px;
}

/* 操作按钮统一到 40px 高，移动端更好点 */
.primary-btn,
.ghost-btn,
.danger-btn {
  min-height: 40px;
  padding: 0 14px;
  font-size: 13px;
}

/* 订单操作：主按钮独占一行，次要按钮平分下一行 */
.order-actions {
  flex-wrap: wrap;
}

.order-actions .primary-btn {
  flex: 1 1 100%;
}

.order-actions .ghost-btn,
.order-actions .danger-btn {
  flex: 1 1 calc(50% - 4px);
}

/* 菜品操作：两列排布，删除独占一行，避免误触 */
.dish-actions {
  flex-wrap: wrap;
}

.dish-actions .ghost-btn {
  flex: 1 1 calc(50% - 4px);
  padding: 0 8px;
}

.dish-actions .danger-btn,
.dish-actions .ghost-btn:last-child {
  flex: 1 1 100%;
}

.filter-tab {
  min-height: 34px;
  padding: 6px 14px;
  font-size: 13px;
}

.sound-toggle {
  min-height: 32px;
}

.queue-btn {
  min-height: 40px;
}

.queue-title {
  font-size: 15px;
}

.queue-sub,
.queue-meta,
.queue-group-empty {
  font-size: 12px;
}

.upload-btn {
  font-size: 12px;
}

/* 顶部营业状态 */
.head-status {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-top: 4px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.head-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background-color: var(--c-primary);
}

.head-status.closed .head-dot {
  background-color: var(--c-accent);
}

/* 菜品搜索 */
.dish-search {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 38px;
  margin-bottom: 10px;
  padding: 0 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
}

.dish-search .icon-search {
  width: 14px;
  height: 14px;
  color: var(--c-text-sub);
}

.dish-search input {
  flex: 1;
  min-width: 0;
  border: none;
  background: none;
  font-family: inherit;
  font-size: 13px;
  color: var(--c-text);
  outline: none;
}

.dish-search button {
  display: flex;
  padding: 0;
  border: none;
  background: none;
  color: var(--c-text-sub);
  cursor: pointer;
}

.dish-search button .icon {
  width: 12px;
  height: 12px;
}

/* 窄屏隐藏昵称，给语音开关和退出留空间 */
@media (max-width: 420px) {
  .admin-user {
    display: none;
  }
}
</style>
