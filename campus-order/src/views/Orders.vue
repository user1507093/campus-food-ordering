<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { clearFinishedOrders, deleteOrder, fetchOrders } from '../api'
import { usePolling } from '../composables/usePolling'
import { useAuthStore } from '../stores/auth'
import { useCartStore } from '../stores/cart'
import { photoUrl } from '../utils/icons'
import { formatTime, pickupText, statusClass, statusText } from '../utils/order'

const auth = useAuthStore()
const cart = useCartStore()

// 进行中订单在「全部」里置顶，避免用户翻找
const ACTIVE_STATUSES = ['PENDING_PAYMENT', 'CREATED', 'PREPARING', 'READY']
const STATUS_WEIGHT = {
  READY: 0,
  PREPARING: 1,
  CREATED: 2,
  PENDING_PAYMENT: 3,
  COMPLETED: 4,
  CANCELLED: 5,
}

const shownOrders = computed(() => {
  if (activeGroup.value !== 'ALL') return orders.value
  return [...orders.value].sort(
    (a, b) => (STATUS_WEIGHT[a.status] ?? 9) - (STATUS_WEIGHT[b.status] ?? 9),
  )
})

/** 日期筛选：全部 / 今天 / 昨天 */
function dayString(offset) {
  const date = new Date()
  date.setDate(date.getDate() - offset)
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

const dateOptions = computed(() => [
  { key: '', label: '全部日期' },
  { key: dayString(0), label: '今天' },
  { key: dayString(1), label: '昨天' },
])

// 订单管理：删除已结束订单，避免列表越积越多
const manageMode = ref(false)
const selectedIds = ref([])
const deleting = ref(false)
const confirmDelete = ref(false)
const clearing = ref(false)
const clearConfirm = ref(false)

function canDelete(order) {
  return ['COMPLETED', 'CANCELLED'].includes(order.status)
}

const deletableOrders = computed(() => shownOrders.value.filter(canDelete))
const allSelected = computed(
  () =>
    deletableOrders.value.length > 0 &&
    selectedIds.value.length === deletableOrders.value.length,
)

function toggleManage() {
  manageMode.value = !manageMode.value
  selectedIds.value = []
  confirmDelete.value = false
  clearConfirm.value = false
}

function handleCardClick(event, order) {
  if (!manageMode.value) return
  event.preventDefault()
  if (!canDelete(order)) {
    cart.showToast('进行中的订单不能删除')
    return
  }
  const index = selectedIds.value.indexOf(order.id)
  if (index >= 0) {
    selectedIds.value.splice(index, 1)
  } else {
    selectedIds.value.push(order.id)
  }
  confirmDelete.value = false
}

function toggleSelectAll() {
  selectedIds.value = allSelected.value
    ? []
    : deletableOrders.value.map((order) => order.id)
  confirmDelete.value = false
}

async function handleDeleteSelected() {
  if (!selectedIds.value.length || deleting.value) return
  if (!confirmDelete.value) {
    confirmDelete.value = true
    return
  }
  deleting.value = true
  const count = selectedIds.value.length
  try {
    for (const id of selectedIds.value) {
      await deleteOrder(id)
    }
    cart.showToast(`已删除 ${count} 笔订单`)
    selectedIds.value = []
    confirmDelete.value = false
    await load(true)
  } catch (err) {
    cart.showToast(err?.message || '删除失败，请稍后重试')
  } finally {
    deleting.value = false
  }
}

async function handleClearFinished() {
  if (clearing.value) return
  if (!clearConfirm.value) {
    clearConfirm.value = true
    return
  }
  clearing.value = true
  try {
    const result = await clearFinishedOrders()
    cart.showToast(`已清理 ${result?.cleared ?? 0} 笔已结束订单`)
    clearConfirm.value = false
    selectedIds.value = []
    await load(true)
  } catch (err) {
    cart.showToast(err?.message || '清理失败，请稍后重试')
  } finally {
    clearing.value = false
  }
}

/** 列表缩略图：取第一张有图的菜品 */
function firstPhoto(order) {
  return (order.items || []).find((item) => item.photo)?.photo || ''
}

function isActiveOrder(order) {
  return ACTIVE_STATUSES.includes(order.status)
}

/** 预计取餐 / 送达时间：下单或支付时间 + 15 分钟 */
function etaText(order) {
  if (!isActiveOrder(order) || order.status === 'PENDING_PAYMENT') return ''
  const base = order.paidAt || order.createdAt
  if (!base) return ''
  const time = new Date(base)
  if (Number.isNaN(time.getTime())) return ''
  time.setMinutes(time.getMinutes() + 15)
  const hh = String(time.getHours()).padStart(2, '0')
  const mm = String(time.getMinutes()).padStart(2, '0')
  return order.pickupType === 'PICKUP' ? `预计 ${hh}:${mm} 可取餐` : `预计 ${hh}:${mm} 送达`
}

const groups = [
  { key: 'ALL', label: '全部', empty: '还没有订单' },
  { key: 'ACTIVE', label: '进行中', empty: '没有进行中的订单' },
  { key: 'DONE', label: '已完成', empty: '还没有已完成的订单' },
  { key: 'CANCELLED', label: '已取消', empty: '没有已取消的订单' },
]

const activeGroup = ref('ALL')
const dateFilter = ref('')
const orders = ref([])
const page = ref(0)
const hasNext = ref(false)
const loading = ref(true)
const loadingMore = ref(false)
const error = ref('')

// 防止快速切换筛选时旧请求覆盖新结果
let requestSeq = 0

/** 菜品摘要：首项 × 数量，多品显示"等 N 件" */
function dishSummary(order) {
  const items = order.items || []
  if (!items.length) return '—'
  const first = `${items[0].name}${items[0].specText ? '（' + items[0].specText + '）' : ''} × ${items[0].count}`
  return items.length > 1 ? `${first} 等 ${items.length} 件` : first
}

function emptyText() {
  return groups.find((group) => group.key === activeGroup.value)?.empty || '还没有订单'
}

async function load(reset = true) {
  const seq = ++requestSeq
  if (reset) {
    loading.value = true
    error.value = ''
    orders.value = []
    page.value = 0
  }
  try {
    const data = await fetchOrders(activeGroup.value, page.value, 10, dateFilter.value)
    if (seq !== requestSeq) return
    orders.value = reset ? data.content : [...orders.value, ...data.content]
    hasNext.value = data.hasNext
  } catch {
    if (seq === requestSeq) error.value = '订单暂时加载失败，请稍后重试'
  } finally {
    if (seq === requestSeq) {
      loading.value = false
      loadingMore.value = false
    }
  }
}

function loadMore() {
  if (!hasNext.value || loadingMore.value) return
  loadingMore.value = true
  page.value += 1
  load(false)
}

/** 静默刷新：保留当前筛选和已加载分页，不显示骨架屏 */
async function refreshSilently() {
  if (loading.value || loadingMore.value) return
  const group = activeGroup.value
  const date = dateFilter.value
  const size = Math.max(10, (page.value + 1) * 10)
  const data = await fetchOrders(group, 0, size, date)
  if (group !== activeGroup.value || date !== dateFilter.value) return
  orders.value = data.content
  hasNext.value = data.hasNext
  error.value = ''
  page.value = data.content.length ? Math.ceil(data.content.length / 10) - 1 : 0
}

usePolling(refreshSilently, 8000)

watch([activeGroup, dateFilter], () => {
  selectedIds.value = []
  confirmDelete.value = false
  load(true)
})

onMounted(() => load(true))
</script>

<template>
  <section class="orders-page">
    <RouterLink to="/cart" class="back-link">
      <i class="icon icon-back"></i>
      <span>返回购物车</span>
    </RouterLink>

    <div class="title-row">
      <h1 class="page-title">我的订单</h1>
      <button class="manage-toggle" type="button" @click="toggleManage">
        {{ manageMode ? '完成' : '管理' }}
      </button>
    </div>

    <div class="filter-tabs">
      <button
        v-for="group in groups"
        :key="group.key"
        class="filter-tab"
        :class="{ active: activeGroup === group.key }"
        type="button"
        @click="activeGroup = group.key"
      >
        {{ group.label }}
      </button>
    </div>

    <!-- 日期筛选 -->
    <div class="date-row">
      <button
        v-for="option in dateOptions"
        :key="option.key"
        class="date-chip"
        :class="{ active: dateFilter === option.key }"
        type="button"
        @click="dateFilter = option.key"
      >
        {{ option.label }}
      </button>
    </div>

    <!-- 管理操作栏 -->
    <div v-if="manageMode" class="manage-bar">
      <button class="manage-link" type="button" @click="toggleSelectAll">
        {{ allSelected ? '取消全选' : '全选' }}
      </button>
      <button
        class="manage-link danger"
        type="button"
        :disabled="clearing"
        @click="handleClearFinished"
      >
        {{ clearConfirm ? '再点确认清空' : '清空已结束' }}
      </button>
      <button
        class="manage-delete"
        type="button"
        :disabled="!selectedIds.length || deleting"
        @click="handleDeleteSelected"
      >
        {{ confirmDelete ? `确认删除 ${selectedIds.length} 单` : `删除选中 ${selectedIds.length}` }}
      </button>
    </div>

    <div v-if="error" class="hint">
      <p>{{ error }}</p>
      <button class="retry-btn" type="button" @click="load(true)">重新加载</button>
    </div>
    <p v-else-if="loading" class="hint">加载中…</p>

    <div v-else-if="orders.length" class="order-list">
      <RouterLink
        v-for="order in shownOrders"
        :key="order.id"
        :to="`/orders/${order.id}`"
        class="order-card"
        :class="{
          selectable: manageMode,
          selected: selectedIds.includes(order.id),
          locked: manageMode && !canDelete(order),
        }"
        @click="handleCardClick($event, order)"
      >
        <span v-if="manageMode" class="select-dot">
          <i v-if="selectedIds.includes(order.id)" class="icon icon-check"></i>
        </span>
        <div class="order-head">
          <span class="order-no">{{ order.orderNo || '#' + order.id }}</span>
          <span class="status" :class="statusClass(order.status)">
            {{ statusText(order.status, order.pickupType) }}
          </span>
        </div>
        <div class="order-body">
          <div class="order-thumb">
            <img v-if="firstPhoto(order)" :src="photoUrl(firstPhoto(order))" alt="" />
            <i v-else class="icon icon-dish"></i>
          </div>
          <div class="order-main">
            <p class="order-dishes">{{ dishSummary(order) }}</p>
            <p v-if="isActiveOrder(order) && order.status !== 'PENDING_PAYMENT'" class="order-eta">
              <span v-if="order.pickupType === 'PICKUP' && order.pickupCode" class="order-code">
                取餐码 {{ order.pickupCode }}
              </span>
              <span>{{ etaText(order) }}</span>
            </p>
          </div>
        </div>
        <div class="order-foot">
          <span class="order-meta">
            {{ formatTime(order.createdAt) }} · {{ pickupText(order.pickupType) }}
          </span>
          <span class="order-price"><em>¥</em>{{ order.totalPrice }}</span>
        </div>
      </RouterLink>

      <button v-if="hasNext" class="load-more" type="button" :disabled="loadingMore" @click="loadMore">
        {{ loadingMore ? '加载中…' : '加载更多' }}
      </button>
    </div>

    <div v-else class="empty">
      <p class="empty-text">{{ emptyText() }}</p>
      <RouterLink to="/menu" class="empty-link">去点餐</RouterLink>
    </div>

    <RouterLink v-if="auth.isAdmin" to="/admin" class="admin-entry">商家管理入口</RouterLink>
  </section>
</template>

<style scoped>
.back-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding-top: 4px;
  color: var(--c-text-sub);
  font-size: 13px;
}

.back-link .icon {
  width: 14px;
  height: 14px;
}

.title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.page-title {
  margin: 8px 0 12px;
  font-size: 30px;
  font-weight: 700;
}

.manage-toggle {
  padding: 6px 14px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-primary);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

/* 管理操作栏 */
.manage-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
  padding: 10px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  background-color: var(--c-card);
  box-shadow: var(--shadow-card);
}

.manage-link {
  padding: 6px 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-pill-bg);
  color: var(--c-text-sub);
  font-size: 12px;
  cursor: pointer;
}

.manage-link.danger {
  border-color: var(--c-accent);
  color: var(--c-accent);
}

.manage-delete {
  flex: 1 1 100%;
  min-height: 38px;
  border: none;
  border-radius: 10px;
  background-color: var(--c-accent);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.manage-delete:disabled {
  background-color: var(--c-border);
  color: var(--c-text-sub);
  cursor: not-allowed;
}

/* 管理态卡片选中 */
.order-card {
  position: relative;
}

.order-card.selectable {
  padding-left: 40px;
  cursor: pointer;
}

.order-card.selected {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
}

.order-card.locked {
  opacity: 0.55;
}

.select-dot {
  position: absolute;
  top: 14px;
  left: 12px;
  width: 18px;
  height: 18px;
  border: 1px solid var(--c-border);
  border-radius: 50%;
  background-color: var(--c-card);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
}

.order-card.selected .select-dot {
  border-color: var(--c-primary);
  background-color: var(--c-primary);
}

.select-dot .icon {
  width: 10px;
  height: 10px;
}

.filter-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 14px;
  overflow-x: auto;
}

/* 日期筛选 */
.date-row {
  display: flex;
  gap: 6px;
  margin: -6px 0 12px;
  overflow-x: auto;
}

.date-chip {
  flex-shrink: 0;
  padding: 4px 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-pill-bg);
  color: var(--c-text-sub);
  font-size: 11px;
  cursor: pointer;
}

.date-chip.active {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-weight: 600;
}

.filter-tab {
  flex-shrink: 0;
  padding: 6px 14px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-pill-bg);
  color: var(--c-text-sub);
  font-size: 13px;
  cursor: pointer;
}

.filter-tab.active {
  border-color: var(--c-primary);
  background-color: var(--c-primary);
  color: #fff;
}

.hint {
  padding: 24px 0;
  text-align: center;
  color: var(--c-text-sub);
  font-size: 13px;
}

.retry-btn {
  margin-top: 10px;
  padding: 7px 18px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-primary);
  font-size: 12px;
  cursor: pointer;
}

.order-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.order-card {
  display: block;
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
  margin-top: 0;
  font-size: 15px;
  font-weight: 600;
  line-height: 1.5;
}

/* 缩略图 + 摘要 */
.order-body {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 8px;
}

.order-thumb {
  flex-shrink: 0;
  width: 54px;
  height: 54px;
  border-radius: 10px;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  background-color: var(--c-bubble);
  color: var(--c-primary);
}

.order-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.order-thumb .icon {
  width: 24px;
  height: 24px;
  opacity: 0.45;
}

.order-main {
  flex: 1;
  min-width: 0;
}

/* 取餐码与预计时间 */
.order-eta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.order-code {
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-weight: 700;
}

.order-foot {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-top: 8px;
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

.load-more {
  width: 100%;
  margin-top: 2px;
  padding: 10px 0;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-text-sub);
  font-size: 13px;
  cursor: pointer;
}

.load-more:disabled {
  opacity: 0.6;
}

.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 60px 0;
}

.empty-text {
  color: var(--c-text-sub);
  font-size: 14px;
}

.empty-link {
  padding: 10px 28px;
  border-radius: var(--radius-pill);
  background-color: var(--c-primary);
  color: #fff;
  font-size: 14px;
}

.admin-entry {
  display: block;
  margin-top: 24px;
  padding-top: 14px;
  border-top: 1px dashed var(--c-border);
  text-align: center;
  color: var(--c-text-sub);
  font-size: 12px;
}
</style>
