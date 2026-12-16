<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { cancelOrder, createReview, fetchAccount, fetchAddresses, fetchDishes, fetchOrder, fetchOrderReview, payOrder, requestRefund, updateOrderInfo } from '../api'
import { useCartStore } from '../stores/cart'
import { usePolling } from '../composables/usePolling'
import {
  ACTIVE_STATUSES,
  estimateTime,
  formatTime,
  pickupText,
  statusClass,
  statusText,
} from '../utils/order'
import {
  isSupplyNow,
  parseSpecs,
  selectionFromKey,
  specKeyOf,
  specPrice,
  specTextOf,
} from '../utils/spec'

const route = useRoute()
const router = useRouter()
const cart = useCartStore()

const order = ref(null)
const error = ref('')
const cancelling = ref(false)
const confirmCancel = ref(false)
const reordering = ref(false)
const paying = ref('')
const account = ref({ balance: 0, campusCard: 0, points: 0 })
const review = ref(null)
const reviewRating = ref(5)
const reviewComment = ref('')
const reviewSaving = ref(false)

// 评价弹层：标签多选，最多 3 个
const reviewOpen = ref(false)
const reviewTags = ref([])
const REVIEW_TAGS = ['份量足', '味道好', '出餐快', '包装干净', '温度刚好']
const REVIEW_TAG_LIMIT = 3

// 退款申请
const refundOpen = ref(false)
const refundReason = ref('')
const refundSubmitting = ref(false)
const refundReasons = ['等待时间太长', '点错了', '暂时不想吃了', '其他原因']

// 订单信息修改：仅待支付状态可改取餐方式、地址与备注
const infoSheet = ref('')
const addressOptions = ref([])
const addressLoading = ref(false)
const remarkDraft = ref('')
const infoSaving = ref(false)
const contactDraft = ref({ name: '', phone: '' })
const pickupTimeDraft = ref('')
const PICKUP_TIME_OPTIONS = (() => {
  const options = []
  const start = new Date(Date.now() + 15 * 60000)
  start.setSeconds(0, 0)
  start.setMinutes(Math.ceil(start.getMinutes() / 15) * 15)
  for (let i = 0; i < 4; i += 1) {
    const time = new Date(start.getTime() + i * 15 * 60000)
    options.push(
      `${String(time.getHours()).padStart(2, '0')}:${String(time.getMinutes()).padStart(2, '0')}`,
    )
  }
  return options
})()
const REMARK_TAGS = ['少辣', '不要葱蒜', '多放醋', '不要香菜', '打包分开']

async function openInfoSheet(type) {
  if (!isUnpaid.value) return
  infoSheet.value = type
  if (type === 'address' || type === 'pickup') {
    addressLoading.value = true
    try {
      addressOptions.value = await fetchAddresses()
    } catch {
      addressOptions.value = []
    } finally {
      addressLoading.value = false
    }
  }
  if (type === 'remark') {
    remarkDraft.value = order.value?.remark || ''
  }
  if (type === 'contact') {
    contactDraft.value = {
      name: order.value?.contactName || '',
      phone: order.value?.contactPhone || '',
    }
  }
  if (type === 'time') {
    pickupTimeDraft.value = order.value?.pickupTime || ''
  }
}

async function patchInfo(payload) {
  if (infoSaving.value) return
  infoSaving.value = true
  try {
    order.value = await updateOrderInfo(order.value.id, payload)
    infoSheet.value = ''
    cart.showToast('订单信息已更新')
  } catch (err) {
    cart.showToast(err?.message || '修改失败，请稍后重试')
  } finally {
    infoSaving.value = false
  }
}

function choosePickup(type) {
  if (type === order.value.pickupType) {
    infoSheet.value = ''
    return
  }
  const payload = { pickupType: type }
  if (type === 'DELIVERY') {
    const fallback = addressOptions.value.find((item) => item.isDefault) || addressOptions.value[0]
    payload.address = fallback?.detail || order.value.address || '一号宿舍楼下'
  }
  patchInfo(payload)
}

function chooseAddress(item) {
  patchInfo({ address: item.detail })
}

function toggleRemarkTag(tag) {
  const parts = remarkDraft.value
    .split(/[，,]/)
    .map((item) => item.trim())
    .filter(Boolean)
  remarkDraft.value = parts.includes(tag)
    ? parts.filter((item) => item !== tag).join('，')
    : [...parts, tag].join('，')
}

function saveRemark() {
  patchInfo({ remark: remarkDraft.value.trim() })
}

function saveContact() {
  const phone = contactDraft.value.phone.trim()
  if (phone && !/^1\d{10}$/.test(phone)) {
    cart.showToast('请输入 11 位手机号')
    return
  }
  patchInfo({
    contactName: contactDraft.value.name.trim(),
    contactPhone: phone,
  })
}

function toggleTableware() {
  if (!isUnpaid.value) return
  patchInfo({ tableware: order.value?.tableware === 0 ? '1' : '0' })
}

function savePickupTime() {
  patchInfo({ pickupTime: pickupTimeDraft.value })
}

const isPickup = computed(() => order.value?.pickupType === 'PICKUP')
const isUnpaid = computed(() => order.value?.status === 'PENDING_PAYMENT')
const payMethodLabel = computed(() => {
  if (order.value?.payMethod === 'CAMPUS_CARD') return '校园卡'
  if (order.value?.payMethod === 'BALANCE') return '余额'
  return '账户'
})
const canReorder = computed(
  () => order.value && ['COMPLETED', 'CANCELLED'].includes(order.value.status),
)

/** 已支付、商家已接单但还未完成时可以申请退款 */
const canRequestRefund = computed(() => {
  const current = order.value
  if (!current) return false
  if (!['PREPARING', 'READY'].includes(current.status)) return false
  if (current.payStatus && current.payStatus !== 'PAID') return false
  return current.refundStatus !== 'REQUESTED' && current.refundStatus !== 'APPROVED'
})

const refundInfo = computed(() => {
  const current = order.value
  if (!current?.refundStatus || current.refundStatus === 'NONE') return null
  if (current.refundStatus === 'REQUESTED') {
    return {
      title: '退款申请已提交',
      desc: '正在等待商家处理，结果会自动更新',
    }
  }
  if (current.refundStatus === 'REJECTED') {
    return {
      title: '退款申请未通过',
      desc: current.refundReply || '商家已拒绝退款，如有疑问请联系食堂',
    }
  }
  if (current.refundStatus === 'APPROVED') {
    return {
      title: '退款申请已通过',
      desc: current.refundReply || '款项已原路退回，请注意查收',
    }
  }
  return null
})

const steps = computed(() => {
  const pickup = order.value?.pickupType === 'PICKUP'
  return [
    { key: 'CREATED', label: '已提交' },
    { key: 'PREPARING', label: '制作中' },
    { key: 'READY', label: pickup ? '待取餐' : '配送中' },
    { key: 'COMPLETED', label: '已完成' },
  ]
})

const currentIndex = computed(() => {
  const map = { CREATED: 0, PREPARING: 1, READY: 2, COMPLETED: 3 }
  return map[order.value?.status] ?? -1
})

/** 预计取餐/送达时间 */
const etaText = computed(() => {
  const current = order.value
  if (!current || !ACTIVE_STATUSES.includes(current.status)) return ''
  if (current.status === 'PENDING_PAYMENT') return ''
  if (current.status === 'READY') {
    return current.pickupType === 'PICKUP' ? '已出餐，请尽快到窗口取餐' : '已出餐，正在配送'
  }
  const time = estimateTime(current.createdAt)
  return current.pickupType === 'PICKUP' ? `预计 ${time} 可取餐` : `预计 ${time} 送达`
})

async function load() {
  try {
    order.value = await fetchOrder(route.params.id)
    await loadReview()
  } catch {
    error.value = '订单加载失败，请稍后重试'
  }
}

async function loadReview() {
  if (!order.value || order.value.status !== 'COMPLETED') {
    review.value = null
    return
  }
  try {
    const data = await fetchOrderReview(order.value.id)
    review.value = data.review
  } catch {
    review.value = null
  }
}

async function submitReview() {
  if (!order.value || reviewSaving.value || review.value) return
  reviewSaving.value = true
  try {
    const created = await createReview(
      order.value.id,
      reviewRating.value,
      reviewComment.value.trim(),
      [...reviewTags.value],
    )
    review.value = created?.review || created || {
      rating: reviewRating.value,
      comment: reviewComment.value.trim(),
      tags: [...reviewTags.value],
    }
    reviewOpen.value = false
    cart.showToast('评价已提交')
  } catch (err) {
    cart.showToast(err.message || '评价失败')
  } finally {
    reviewSaving.value = false
  }
}

/** 打开评价弹层 */
function openReview() {
  reviewOpen.value = true
}

/** 关闭评价弹层（提交中不允许关闭） */
function closeReview() {
  if (reviewSaving.value) return
  reviewOpen.value = false
}

/** 切换标签：已选则取消，未选且未达上限则加入 */
function toggleReviewTag(tag) {
  const index = reviewTags.value.indexOf(tag)
  if (index >= 0) {
    reviewTags.value.splice(index, 1)
    return
  }
  if (reviewTags.value.length >= REVIEW_TAG_LIMIT) {
    cart.showToast(`最多选择 ${REVIEW_TAG_LIMIT} 个标签`)
    return
  }
  reviewTags.value.push(tag)
}

/** 静默刷新订单状态：商家推进后无需手动刷新页面 */
async function refreshOrderSilently() {
  if (!order.value || !ACTIVE_STATUSES.includes(order.value.status)) return
  if (paying.value || cancelling.value || reordering.value) return

  const fresh = await fetchOrder(route.params.id)
  const previous = order.value.status
  const previousRefund = order.value.refundStatus
  order.value = fresh
  if (previous !== fresh.status) {
    cart.showToast(`订单状态：${statusText(fresh.status, fresh.pickupType)}`)
    if (previous === 'PENDING_PAYMENT' && fresh.status === 'CREATED') {
      await loadAccount()
    }
    if (fresh.status === 'COMPLETED') {
      await loadReview()
    }
  } else if (previousRefund !== fresh.refundStatus) {
    if (fresh.refundStatus === 'REJECTED') {
      cart.showToast('退款申请未通过')
    } else if (fresh.refundStatus === 'APPROVED') {
      cart.showToast('退款已原路退回')
    }
  }
}

usePolling(refreshOrderSilently, 6000)

async function loadAccount() {
  try {
    account.value = await fetchAccount()
  } catch {
    account.value = { balance: 0, campusCard: 0, points: 0 }
  }
}

onMounted(() => {
  load()
  loadAccount()
})

async function handlePay(method) {
  if (!order.value || paying.value) return
  paying.value = method
  try {
    await payOrder(order.value.id, method)
    cart.showToast('支付成功')
    await Promise.all([load(), loadAccount()])
  } catch (err) {
    cart.showToast(err.message || '支付失败，请稍后重试')
  } finally {
    paying.value = ''
  }
}

async function handleCancel() {
  if (!order.value || cancelling.value) return
  confirmCancel.value = true
  cart.showToast('取消后不可恢复，请确认')
}

async function doCancel() {
  if (!order.value || cancelling.value) return
  confirmCancel.value = false
  cancelling.value = true
  try {
    await cancelOrder(order.value.id)
    cart.showToast('订单已取消')
    await load()
  } catch (err) {
    cart.showToast(err.message || '取消失败，请稍后重试')
  } finally {
    cancelling.value = false
  }
}

function openRefund() {
  refundReason.value = ''
  refundOpen.value = true
}

function closeRefund() {
  if (refundSubmitting.value) return
  refundOpen.value = false
}

function pickRefundReason(text) {
  refundReason.value = text
}

async function submitRefund() {
  if (!order.value || refundSubmitting.value) return
  const reason = refundReason.value.trim()
  if (reason.length < 2) {
    cart.showToast('请填写退款原因')
    return
  }
  refundSubmitting.value = true
  try {
    await requestRefund(order.value.id, reason)
    cart.showToast('退款申请已提交，等待商家处理')
    refundOpen.value = false
    await load()
  } catch (err) {
    cart.showToast(err.message || '申请退款失败，请稍后重试')
  } finally {
    refundSubmitting.value = false
  }
}

/** 再来一单：在售菜品加回购物车，售罄/下架菜品自动跳过 */
async function handleReorder() {
  if (!order.value || reordering.value) return
  reordering.value = true
  try {
    const dishes = await fetchDishes()
    const dishMap = new Map(dishes.map((dish) => [dish.id, dish]))
    let added = 0
    let requested = 0

    for (const item of order.value.items) {
      requested += item.count
      const dish = dishMap.get(item.dishId)
      if (!dish || !isSupplyNow(dish)) {
        continue
      }
      const specs = parseSpecs(dish)
      const selection = selectionFromKey(item.specKey, specs)
      const spec = {
        key: specKeyOf(selection),
        text: item.specText || specTextOf(selection, specs),
        price: specPrice(dish, selection),
      }
      added += cart.add(dish, item.count, true, spec)
    }

    if (added === 0) {
      cart.showToast('菜品已售罄或下架，暂时无法再来一单')
      return
    }
    if (added < requested) {
      cart.showToast(`已加入 ${added} 份，其余受库存、限购或下架限制`)
    } else {
      cart.showToast(`已加入购物车，共 ${added} 份`)
    }
    router.push('/cart')
  } catch (err) {
    cart.showToast(err?.message || '再来一单失败，请稍后重试')
  } finally {
    reordering.value = false
  }
}
</script>

<template>
  <section class="order-detail">
    <RouterLink to="/orders" class="back-link">
      <i class="icon icon-back"></i>
      <span>返回订单列表</span>
    </RouterLink>

    <p v-if="error" class="hint">{{ error }}</p>
    <p v-else-if="!order" class="hint">加载中…</p>

    <template v-else>
      <div class="status-card">
        <span class="status" :class="statusClass(order.status)">
          {{ statusText(order.status, order.pickupType) }}
        </span>
        <p class="order-no">订单号：{{ order.orderNo || '#' + order.id }}</p>
        <p class="order-time">下单时间：{{ formatTime(order.createdAt) }}</p>
        <p v-if="etaText" class="eta">{{ etaText }}</p>

        <!-- 履约时间轴（待支付/已取消不展示） -->
        <div
          v-if="order.status !== 'CANCELLED' && order.status !== 'PENDING_PAYMENT'"
          class="timeline"
        >
          <div
            v-for="(step, index) in steps"
            :key="step.key"
            class="step"
            :class="{ done: index <= currentIndex, current: index === currentIndex }"
          >
            <span class="dot"></span>
            <span class="step-label">{{ step.label }}</span>
          </div>
        </div>
      </div>

      <!-- 待支付卡片 -->
      <div v-if="isUnpaid" class="pay-card">
        <div class="pay-head">
          <span class="pay-label">待支付</span>
          <strong class="pay-amount">¥{{ order.totalPrice }}</strong>
        </div>
        <p class="pay-tip">请在 15 分钟内完成支付，超时订单将自动取消</p>
        <div class="pay-actions">
          <button
            class="pay-btn"
            type="button"
            :disabled="!!paying"
            @click="handlePay('BALANCE')"
          >
            <span>{{ paying === 'BALANCE' ? '支付中…' : `余额支付 ¥${order.totalPrice}` }}</span>
            <span class="pay-balance">可用余额 ¥{{ account.balance }}</span>
          </button>
          <button
            class="pay-btn"
            type="button"
            :disabled="!!paying"
            @click="handlePay('CAMPUS_CARD')"
          >
            <span>{{ paying === 'CAMPUS_CARD' ? '支付中…' : `校园卡支付 ¥${order.totalPrice}` }}</span>
            <span class="pay-balance">卡内余额 ¥{{ account.campusCard }}</span>
          </button>
        </div>
      </div>

      <!-- 自取取餐码（支付后展示） -->
      <div
        v-if="isPickup && order.status !== 'CANCELLED' && order.status !== 'PENDING_PAYMENT'"
        class="pickup-card"
      >
        <span class="pickup-label">取餐码</span>
        <strong class="pickup-code">{{ order.pickupCode || '----' }}</strong>
        <span class="pickup-tip">
          {{ order.status === 'READY' ? '请到窗口报取餐码取餐' : '到店后凭取餐码取餐' }}
        </span>
      </div>

      <div class="detail-card">
        <div v-for="item in order.items" :key="item.id" class="item-row">
          <div class="item-name-wrap">
            <span class="item-name">{{ item.name }}</span>
            <span v-if="item.specText" class="item-spec">{{ item.specText }}</span>
          </div>
          <span class="item-count">× {{ item.count }}</span>
          <span class="item-price">¥{{ item.price * item.count }}</span>
        </div>

        <button
          class="info-row"
          :class="{ editable: isUnpaid }"
          type="button"
          :disabled="!isUnpaid"
          @click="openInfoSheet('pickup')"
        >
          <span class="info-label">取餐方式</span>
          <span class="info-value">
            {{ pickupText(order.pickupType) }}
            <i v-if="isUnpaid" class="icon icon-right"></i>
          </span>
        </button>
        <button
          v-if="order.pickupType !== 'PICKUP'"
          class="info-row"
          :class="{ editable: isUnpaid }"
          type="button"
          :disabled="!isUnpaid"
          @click="openInfoSheet('address')"
        >
          <span class="info-label">配送地址</span>
          <span class="info-value">
            {{ order.address }}
            <i v-if="isUnpaid" class="icon icon-right"></i>
          </span>
        </button>
        <div v-else class="info-row">
          <span class="info-label">自取点</span>
          <span class="info-value">{{ order.address }}</span>
        </div>
        <button
          v-if="order.pickupType === 'PICKUP'"
          class="info-row"
          :class="{ editable: isUnpaid }"
          type="button"
          :disabled="!isUnpaid"
          @click="openInfoSheet('time')"
        >
          <span class="info-label">取餐时间</span>
          <span class="info-value">
            {{ order.pickupTime ? '预约 ' + order.pickupTime : '尽快取餐' }}
            <i v-if="isUnpaid" class="icon icon-right"></i>
          </span>
        </button>
        <button
          v-if="order.pickupType !== 'PICKUP'"
          class="info-row"
          :class="{ editable: isUnpaid }"
          type="button"
          :disabled="!isUnpaid"
          @click="openInfoSheet('contact')"
        >
          <span class="info-label">联系人</span>
          <span
            class="info-value"
            :class="{ placeholder: !order.contactName && !order.contactPhone }"
          >
            {{
              order.contactName || order.contactPhone
                ? `${order.contactName || ''}${order.contactPhone ? ' ' + order.contactPhone : ''}`
                : isUnpaid
                  ? '填写收货人电话'
                  : '未填写'
            }}
            <i v-if="isUnpaid" class="icon icon-right"></i>
          </span>
        </button>
        <button
          class="info-row"
          :class="{ editable: isUnpaid }"
          type="button"
          :disabled="!isUnpaid"
          @click="toggleTableware"
        >
          <span class="info-label">餐具</span>
          <span class="info-value">
            {{ order.tableware === 0 ? '不需要餐具' : '需要餐具' }}
            <i v-if="isUnpaid" class="icon icon-right"></i>
          </span>
        </button>
        <button
          class="info-row"
          :class="{ editable: isUnpaid }"
          type="button"
          :disabled="!isUnpaid"
          @click="openInfoSheet('remark')"
        >
          <span class="info-label">备注</span>
          <span class="info-value" :class="{ placeholder: !order.remark }">
            {{ order.remark || (isUnpaid ? '口味、偏好等要求' : '无') }}
            <i v-if="isUnpaid" class="icon icon-right"></i>
          </span>
        </button>
        <div v-if="order.discount" class="info-row">
          <span class="info-label">优惠{{ order.couponCode ? '（' + order.couponCode + '）' : '' }}</span>
          <span class="info-value discount-text">-¥{{ order.discount }}</span>
        </div>

        <div class="summary-row">
          <span class="total-count">共 {{ order.totalCount }} 份</span>
          <span class="total-label">
            合计 <em class="total-price">¥{{ order.totalPrice }}</em>
          </span>
        </div>
      </div>

      <p v-if="order.payStatus === 'REFUNDED'" class="pay-note refund">
        ¥{{ order.totalPrice }} 已退回{{ payMethodLabel }}
      </p>
      <p v-else-if="order.payStatus === 'PAID'" class="pay-note">
        已通过{{ payMethodLabel }}支付
      </p>

      <!-- 退款进度 -->
      <div v-if="refundInfo" class="refund-card" :class="order.refundStatus.toLowerCase()">
        <strong class="refund-card-title">{{ refundInfo.title }}</strong>
        <p class="refund-card-desc">{{ refundInfo.desc }}</p>
        <p v-if="order.refundReason" class="refund-card-reason">
          申请原因：{{ order.refundReason }}
        </p>
      </div>

      <!-- 已完成订单：已评价展示 / 未评价入口 -->
      <div v-if="order.status === 'COMPLETED' && review" class="review-card">
        <h3 class="review-title">我的评价</h3>
        <p class="review-stars">
          {{ '★'.repeat(review.rating || 0) }}{{ '☆'.repeat(5 - (review.rating || 0)) }}
        </p>
        <div v-if="review.tags && review.tags.length" class="review-tag-list">
          <span v-for="tag in review.tags" :key="tag" class="review-tag">{{ tag }}</span>
        </div>
        <p class="review-comment">{{ review.comment || '未填写文字评价' }}</p>
      </div>

      <button
        v-else-if="order.status === 'COMPLETED'"
        class="review-entry"
        type="button"
        @click="openReview"
      >
        <span class="review-entry-main">
          <strong class="review-entry-title">评价本单</strong>
          <span class="review-entry-desc">说说这餐怎么样，帮同学避坑</span>
        </span>
        <span class="review-entry-arrow">去评价 ›</span>
      </button>

      <template v-if="order.status === 'CREATED' || order.status === 'PENDING_PAYMENT'">
        <template v-if="confirmCancel">
          <button class="cancel-btn" type="button" :disabled="cancelling" @click="doCancel">
            {{ cancelling ? '取消中…' : '确认取消订单' }}
          </button>
          <button
            class="keep-btn"
            type="button"
            :disabled="cancelling"
            @click="confirmCancel = false"
          >
            再想想
          </button>
        </template>
        <button v-else class="cancel-btn" type="button" @click="handleCancel">取消订单</button>
      </template>

      <button v-if="canRequestRefund" class="refund-btn" type="button" @click="openRefund">
        申请退款
      </button>

      <button
        v-if="canReorder"
        class="reorder-btn"
        type="button"
        :disabled="reordering"
        @click="handleReorder"
      >
        {{ reordering ? '加入中…' : '再来一单' }}
      </button>

      <RouterLink to="/menu" class="continue-link">继续点餐</RouterLink>

      <!-- 退款申请弹层 -->
      <div v-if="refundOpen" class="refund-mask" @click.self="closeRefund">
        <div class="refund-sheet">
          <h3 class="refund-title">申请退款</h3>
          <p class="refund-tip">提交后由商家处理，退款将原路退回</p>
          <div class="refund-reasons">
            <button
              v-for="reason in refundReasons"
              :key="reason"
              class="reason-chip"
              :class="{ active: refundReason === reason }"
              type="button"
              @click="pickRefundReason(reason)"
            >
              {{ reason }}
            </button>
          </div>
          <textarea
            v-model="refundReason"
            class="refund-input"
            maxlength="100"
            placeholder="请填写退款原因"
          ></textarea>
          <div class="refund-sheet-actions">
            <button
              class="keep-btn"
              type="button"
              :disabled="refundSubmitting"
              @click="closeRefund"
            >
              取消
            </button>
            <button
              class="refund-submit"
              type="button"
              :disabled="refundSubmitting"
              @click="submitRefund"
            >
              {{ refundSubmitting ? '提交中…' : '提交申请' }}
            </button>
          </div>
        </div>
      </div>

      <!-- 评价本单弹层 -->
      <Teleport to="body">
        <div v-if="reviewOpen" class="review-mask" @click.self="closeReview">
          <div class="review-sheet">
            <h3 class="review-sheet-title">评价本单</h3>
            <p class="review-sheet-tip">点亮星星，再选几个标签吧</p>

            <div class="rating-row">
              <button
                v-for="n in 5"
                :key="n"
                class="star-btn"
                :class="{ active: n <= reviewRating }"
                type="button"
                @click="reviewRating = n"
              >
                ★
              </button>
            </div>

            <div class="review-pick-list">
              <button
                v-for="tag in REVIEW_TAGS"
                :key="tag"
                class="review-pick-chip"
                :class="{ active: reviewTags.includes(tag) }"
                type="button"
                @click="toggleReviewTag(tag)"
              >
                {{ tag }}
              </button>
            </div>
            <p class="review-sheet-tip">
              已选 {{ reviewTags.length }}/{{ REVIEW_TAG_LIMIT }} 个标签
            </p>

            <textarea
              v-model="reviewComment"
              class="review-input"
              maxlength="200"
              placeholder="说说这餐怎么样（选填）"
            ></textarea>
            <p class="review-sheet-tip">{{ reviewComment.length }}/200</p>

            <div class="review-sheet-actions">
              <button
                class="keep-btn"
                type="button"
                :disabled="reviewSaving"
                @click="closeReview"
              >
                取消
              </button>
              <button
                class="review-submit"
                type="button"
                :disabled="reviewSaving"
                @click="submitReview"
              >
                {{ reviewSaving ? '提交中…' : '提交评价' }}
              </button>
            </div>
          </div>
        </div>
      </Teleport>

      <!-- 订单信息修改弹层（取餐方式 / 配送地址 / 备注） -->
      <Teleport to="body">
        <div v-if="infoSheet" class="info-mask" @click.self="infoSheet = ''">
          <div class="info-sheet">
            <h3 class="info-title">
              {{
                infoSheet === 'pickup'
                  ? '选择取餐方式'
                  : infoSheet === 'address'
                    ? '选择配送地址'
                    : infoSheet === 'contact'
                      ? '收货联系人'
                      : infoSheet === 'time'
                        ? '预约取餐时间'
                        : '修改备注'
              }}
            </h3>

            <template v-if="infoSheet === 'pickup'">
              <button
                class="pickup-option"
                :class="{ active: order.pickupType === 'DELIVERY' }"
                type="button"
                @click="choosePickup('DELIVERY')"
              >
                <span class="pickup-name">配送到宿舍</span>
                <small>送到宿舍楼下，约 15 分钟</small>
                <i v-if="order.pickupType === 'DELIVERY'" class="icon icon-check"></i>
              </button>
              <button
                class="pickup-option"
                :class="{ active: order.pickupType === 'PICKUP' }"
                type="button"
                @click="choosePickup('PICKUP')"
              >
                <span class="pickup-name">到店自取</span>
                <small>第一食堂自取窗口，凭取餐码取餐</small>
                <i v-if="order.pickupType === 'PICKUP'" class="icon icon-check"></i>
              </button>
            </template>

            <template v-else-if="infoSheet === 'address'">
              <p v-if="addressLoading" class="info-hint">加载中…</p>
              <template v-else-if="addressOptions.length">
                <button
                  v-for="item in addressOptions"
                  :key="item.id"
                  class="address-option"
                  :class="{ active: item.detail === order.address }"
                  type="button"
                  @click="chooseAddress(item)"
                >
                  <span class="address-main">{{ item.detail }}</span>
                  <small>{{ item.contactName }}{{ item.phone ? ' · ' + item.phone : '' }}</small>
                  <i v-if="item.detail === order.address" class="icon icon-check"></i>
                </button>
              </template>
              <p v-else class="info-hint">还没有收货地址，去地址簿添加一个</p>
              <RouterLink to="/addresses" class="sheet-link" @click="infoSheet = ''">
                管理地址簿
              </RouterLink>
            </template>

            <template v-else-if="infoSheet === 'contact'">
              <label class="contact-field">
                <span>联系人</span>
                <input
                  v-model="contactDraft.name"
                  type="text"
                  maxlength="20"
                  placeholder="收货人姓名"
                />
              </label>
              <label class="contact-field">
                <span>手机号</span>
                <input
                  v-model="contactDraft.phone"
                  type="tel"
                  maxlength="11"
                  placeholder="11 位手机号"
                />
              </label>
              <button class="info-save" type="button" :disabled="infoSaving" @click="saveContact">
                {{ infoSaving ? '保存中…' : '保存联系人' }}
              </button>
            </template>

            <template v-else-if="infoSheet === 'time'">
              <button
                class="pickup-option"
                :class="{ active: !pickupTimeDraft }"
                type="button"
                @click="pickupTimeDraft = ''"
              >
                <span class="pickup-name">尽快取餐</span>
                <small>做好即可取，大约 15 分钟</small>
                <i v-if="!pickupTimeDraft" class="icon icon-check"></i>
              </button>
              <button
                v-for="time in PICKUP_TIME_OPTIONS"
                :key="time"
                class="pickup-option"
                :class="{ active: pickupTimeDraft === time }"
                type="button"
                @click="pickupTimeDraft = time"
              >
                <span class="pickup-name">{{ time }}</span>
                <small>预约该时段取餐</small>
                <i v-if="pickupTimeDraft === time" class="icon icon-check"></i>
              </button>
              <button
                class="info-save"
                type="button"
                :disabled="infoSaving"
                @click="savePickupTime"
              >
                {{ infoSaving ? '保存中…' : '保存取餐时间' }}
              </button>
            </template>

            <template v-else>
              <div class="remark-tags">
                <button
                  v-for="tag in REMARK_TAGS"
                  :key="tag"
                  class="remark-tag"
                  :class="{ active: remarkDraft.includes(tag) }"
                  type="button"
                  @click="toggleRemarkTag(tag)"
                >
                  {{ tag }}
                </button>
              </div>
              <input
                v-model="remarkDraft"
                class="remark-input"
                type="text"
                maxlength="200"
                placeholder="口味、忌口、打包等要求"
              />
              <button class="info-save" type="button" :disabled="infoSaving" @click="saveRemark">
                {{ infoSaving ? '保存中…' : '保存备注' }}
              </button>
            </template>

            <button class="info-close" type="button" @click="infoSheet = ''">关闭</button>
          </div>
        </div>
      </Teleport>
    </template>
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

.hint {
  padding: 24px 0;
  text-align: center;
  color: var(--c-text-sub);
  font-size: 13px;
}

.status-card {
  margin-top: 12px;
  padding: 16px;
  background-color: var(--c-card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
}

.status {
  display: inline-block;
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  font-size: 12px;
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

.order-no {
  margin-top: 10px;
  font-size: 14px;
  font-weight: 600;
}

.order-time {
  margin-top: 4px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.eta {
  margin-top: 6px;
  color: var(--c-primary);
  font-size: 13px;
  font-weight: 600;
}

/* 待支付 */
.pay-card {
  margin-top: 12px;
  padding: 16px;
  background-color: var(--c-card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
}

.pay-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
}

.pay-label {
  color: var(--c-text-sub);
  font-size: 13px;
}

.pay-amount {
  color: var(--c-accent);
  font-size: 28px;
  font-weight: 700;
}

.pay-tip {
  margin-top: 6px;
  color: var(--c-text-sub);
  font-size: 12px;
  line-height: 1.5;
}

.pay-actions {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}

.pay-btn {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 9px 0;
  border: none;
  border-radius: 10px;
  background-color: var(--c-primary);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.pay-btn:disabled {
  opacity: 0.6;
}

.pay-balance {
  font-size: 10px;
  font-weight: 400;
  opacity: 0.8;
}

/* 履约时间轴 */
.timeline {
  display: flex;
  margin-top: 16px;
}

.step {
  position: relative;
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 5px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.step::before {
  content: '';
  position: absolute;
  top: 6px;
  left: -50%;
  width: 100%;
  height: 2px;
  background-color: var(--c-border);
}

.step:first-child::before {
  display: none;
}

.step.done::before {
  background-color: var(--c-primary);
}

.dot {
  position: relative;
  z-index: 1;
  width: 12px;
  height: 12px;
  border: 2px solid var(--c-card);
  border-radius: 50%;
  background-color: var(--c-border);
}

.step.done .dot {
  background-color: var(--c-primary);
}

.step.current .dot {
  box-shadow: 0 0 0 3px var(--c-green-light);
}

.step.done {
  color: var(--c-primary);
  font-weight: 600;
}

/* 自取取餐码 */
.pickup-card {
  margin-top: 12px;
  padding: 16px;
  border-radius: var(--radius-lg);
  background-color: var(--c-primary);
  color: #fff;
  text-align: center;
  box-shadow: var(--shadow-card);
}

.pickup-label {
  font-size: 12px;
  opacity: 0.8;
}

.pickup-code {
  display: block;
  margin: 2px 0 4px;
  font-size: 36px;
  font-weight: 700;
  letter-spacing: 8px;
  text-indent: 8px;
}

.pickup-tip {
  font-size: 12px;
  opacity: 0.8;
}

.detail-card {
  margin-top: 12px;
  padding: 14px;
  background-color: var(--c-card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
}

.item-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 0;
  border-bottom: 1px dashed var(--c-border);
  font-size: 14px;
}

.item-name-wrap {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.item-name {
  font-size: 14px;
}

.item-spec {
  color: var(--c-text-sub);
  font-size: 11px;
}

.item-count {
  color: var(--c-text-sub);
  font-size: 13px;
}

.item-price {
  color: var(--c-accent);
  font-weight: 600;
}

.info-row {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 0;
  font-size: 13px;
}

.info-label {
  color: var(--c-text-sub);
  flex-shrink: 0;
}

.info-value {
  text-align: right;
}

/* 待支付时信息行可点击修改 */
button.info-row {
  width: 100%;
  border: none;
  background: none;
  font-family: inherit;
  font-size: 13px;
  color: var(--c-text);
  text-align: left;
  cursor: default;
}

button.info-row.editable {
  cursor: pointer;
}

button.info-row.editable:active {
  opacity: 0.65;
}

button.info-row:disabled {
  color: var(--c-text);
}

.info-row .icon-right {
  width: 12px;
  height: 12px;
  margin-left: 2px;
  color: var(--c-text-sub);
}

.info-value.placeholder {
  color: var(--c-text-sub);
}

/* 订单信息修改弹层 */
.info-mask {
  position: fixed;
  inset: 0;
  z-index: 60;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background-color: rgba(0, 0, 0, 0.35);
}

.info-sheet {
  width: 100%;
  max-width: 480px;
  padding: 18px 16px calc(18px + env(safe-area-inset-bottom));
  border-radius: 20px 20px 0 0;
  background-color: var(--c-card);
}

.info-title {
  font-size: 18px;
  font-weight: 700;
}

.info-hint {
  padding: 16px 0;
  color: var(--c-text-sub);
  font-size: 13px;
  text-align: center;
}

.pickup-option,
.address-option {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 2px;
  width: 100%;
  margin-top: 10px;
  padding: 12px 14px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  background-color: var(--c-pill-bg);
  text-align: left;
  cursor: pointer;
}

.pickup-option.active,
.address-option.active {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
}

.pickup-name,
.address-main {
  font-size: 14px;
  font-weight: 600;
}

.pickup-option small,
.address-option small {
  color: var(--c-text-sub);
  font-size: 11px;
}

.pickup-option .icon,
.address-option .icon {
  position: absolute;
  top: 50%;
  right: 12px;
  transform: translateY(-50%);
  width: 16px;
  height: 16px;
  color: var(--c-primary);
}

.sheet-link {
  display: block;
  margin-top: 12px;
  color: var(--c-primary);
  font-size: 13px;
  font-weight: 600;
  text-align: center;
}

.remark-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

/* 联系人输入 */
.contact-field {
  display: block;
  margin-top: 12px;
}

.contact-field span {
  display: block;
  margin-bottom: 5px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.contact-field input {
  width: 100%;
  height: 42px;
  padding: 0 12px;
  border: 1px solid var(--c-border);
  border-radius: 9px;
  background-color: var(--c-pill-bg);
  color: var(--c-text);
  font-size: 14px;
  outline: none;
}

.remark-tag {
  padding: 6px 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-pill-bg);
  color: var(--c-text-sub);
  font-size: 12px;
  cursor: pointer;
}

.remark-tag.active {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-weight: 600;
}

.remark-input {
  width: 100%;
  height: 42px;
  margin-top: 12px;
  padding: 0 12px;
  border: 1px solid var(--c-border);
  border-radius: 9px;
  background-color: var(--c-pill-bg);
  color: var(--c-text);
  font-size: 14px;
  outline: none;
}

.info-save {
  width: 100%;
  margin-top: 14px;
  padding: 12px 0;
  border: none;
  border-radius: 10px;
  background-color: var(--c-primary);
  color: #fff;
  font-size: 15px;
  font-weight: 600;
  cursor: pointer;
}

.info-save:disabled {
  opacity: 0.6;
}

.info-close {
  width: 100%;
  margin-top: 8px;
  padding: 10px 0;
  border: none;
  background: none;
  color: var(--c-text-sub);
  font-size: 13px;
  cursor: pointer;
}

.discount-text {
  color: var(--c-accent);
  font-weight: 600;
}

/* 评价 */
.review-card {
  margin-top: 12px;
  padding: 14px;
  background-color: var(--c-card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
}

.review-title {
  margin-bottom: 8px;
  font-size: 15px;
  font-weight: 700;
}

.review-stars {
  color: var(--c-focus);
  font-size: 20px;
  letter-spacing: 2px;
}

.review-comment {
  margin-top: 6px;
  color: var(--c-text-sub);
  font-size: 13px;
  line-height: 1.6;
}

.rating-row {
  display: flex;
  gap: 4px;
  margin-top: 12px;
}

.star-btn {
  padding: 0;
  border: none;
  background: none;
  color: var(--c-border);
  font-size: 26px;
  line-height: 1;
  cursor: pointer;
}

.star-btn.active {
  color: var(--c-focus);
}

.review-input {
  width: 100%;
  min-height: 64px;
  margin-top: 8px;
  padding: 8px 10px;
  border: 1px solid var(--c-border);
  border-radius: 8px;
  background-color: var(--c-pill-bg);
  font-family: inherit;
  font-size: 13px;
  resize: vertical;
  outline: none;
}

.review-input:focus {
  border-color: var(--c-focus);
}

.review-submit {
  width: 100%;
  margin-top: 8px;
  padding: 9px 0;
  border: none;
  border-radius: 8px;
  background-color: var(--c-primary);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.review-submit:disabled {
  opacity: 0.6;
}

/* 已评价标签 */
.review-tag-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
}

.review-tag {
  padding: 3px 9px;
  border-radius: var(--radius-pill);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-size: 11px;
}

/* 评价本单入口卡片 */
.review-entry {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 12px;
  padding: 14px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  background-color: var(--c-card);
  box-shadow: var(--shadow-card);
  text-align: left;
  cursor: pointer;
}

.review-entry-main {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.review-entry-title {
  color: var(--c-text);
  font-size: 14px;
  font-weight: 600;
}

.review-entry-desc {
  color: var(--c-text-sub);
  font-size: 12px;
}

.review-entry-arrow {
  flex-shrink: 0;
  color: var(--c-accent);
  font-size: 13px;
  font-weight: 600;
}

/* 评价弹层 */
.review-mask {
  position: fixed;
  inset: 0;
  z-index: 60;
  display: flex;
  align-items: flex-end;
  justify-content: center;
}

/* 半透明遮罩：用文字色叠加透明度，避免新增裸色值 */
.review-mask::before {
  content: '';
  position: absolute;
  inset: 0;
  background-color: var(--c-text);
  opacity: 0.35;
}

.review-sheet {
  position: relative;
  width: 100%;
  max-width: 480px;
  padding: 18px 16px calc(18px + env(safe-area-inset-bottom));
  border-radius: 20px 20px 0 0;
  background-color: var(--c-card);
}

.review-sheet-title {
  font-size: 18px;
  font-weight: 700;
}

.review-sheet-tip {
  margin-top: 4px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.review-pick-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.review-pick-chip {
  padding: 6px 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-bg);
  color: var(--c-text-sub);
  font-size: 12px;
  cursor: pointer;
}

.review-pick-chip.active {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-weight: 600;
}

.review-sheet-actions {
  display: flex;
  gap: 10px;
  margin-top: 12px;
}

.review-sheet-actions .keep-btn {
  flex: 1;
  margin-top: 0;
  padding: 11px 0;
  border: 1px solid var(--c-border);
  border-radius: 10px;
  background-color: var(--c-card);
}

.review-sheet-actions .review-submit {
  flex: 2;
  margin-top: 0;
  padding: 11px 0;
  border-radius: 10px;
  font-size: 14px;
}

.summary-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-top: 6px;
  padding-top: 10px;
  border-top: 1px solid var(--c-border);
}

.pay-note {
  margin-top: 8px;
  color: var(--c-text-sub);
  font-size: 12px;
  text-align: right;
}

.pay-note.refund {
  color: var(--c-primary);
}

.total-count {
  color: var(--c-text-sub);
  font-size: 13px;
}

.total-label {
  font-size: 13px;
}

.total-price {
  font-style: normal;
  color: var(--c-accent);
  font-size: 20px;
  font-weight: 700;
}

.cancel-btn {
  width: 100%;
  margin-top: 14px;
  padding: 12px 0;
  border: 1px solid var(--c-border);
  border-radius: 10px;
  background-color: var(--c-card);
  color: var(--c-text-sub);
  font-size: 14px;
  cursor: pointer;
}

.cancel-btn:disabled {
  opacity: 0.6;
}

.keep-btn {
  width: 100%;
  margin-top: 8px;
  padding: 10px 0;
  border: none;
  background: none;
  color: var(--c-text-sub);
  font-size: 13px;
  cursor: pointer;
}

.reorder-btn {
  width: 100%;
  margin-top: 14px;
  padding: 13px 0;
  border: none;
  border-radius: 10px;
  background-color: var(--c-primary);
  color: #fff;
  font-size: 15px;
  font-weight: 600;
  cursor: pointer;
}

.reorder-btn:disabled {
  opacity: 0.6;
}

.continue-link {
  display: block;
  margin-top: 12px;
  padding: 12px 0;
  border: 1px solid var(--c-primary);
  border-radius: 10px;
  background-color: var(--c-card);
  color: var(--c-primary);
  text-align: center;
  font-size: 15px;
  font-weight: 600;
}

/* 退款进度 */
.refund-card {
  margin-top: 12px;
  padding: 12px 14px;
  border: 1px solid #f0d2b0;
  border-radius: var(--radius-card);
  background-color: #fff8ef;
}

.refund-card.approved {
  border-color: #bcd8cc;
  background-color: var(--c-green-light);
}

.refund-card.rejected {
  border-color: #efc4bd;
  background-color: #fdf0ee;
}

.refund-card-title {
  color: var(--c-text);
  font-size: 14px;
  font-weight: 600;
}

.refund-card-desc {
  margin-top: 4px;
  color: var(--c-text-sub);
  font-size: 12px;
  line-height: 1.5;
}

.refund-card-reason {
  margin-top: 4px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.refund-btn {
  width: 100%;
  margin-top: 10px;
  padding: 11px 0;
  border: 1px solid var(--c-accent);
  border-radius: 10px;
  background-color: var(--c-card);
  color: var(--c-accent);
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
}

/* 退款申请弹层 */
.refund-mask {
  position: fixed;
  inset: 0;
  z-index: 60;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background-color: rgba(0, 0, 0, 0.35);
}

.refund-sheet {
  width: 100%;
  max-width: 480px;
  padding: 18px 16px calc(18px + env(safe-area-inset-bottom));
  border-radius: 20px 20px 0 0;
  background-color: var(--c-card);
}

.refund-title {
  font-size: 18px;
  font-weight: 700;
}

.refund-tip {
  margin-top: 4px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.refund-reasons {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.reason-chip {
  padding: 6px 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-pill-bg);
  color: var(--c-text-sub);
  font-size: 12px;
  cursor: pointer;
}

.reason-chip.active {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-weight: 600;
}

.refund-input {
  width: 100%;
  min-height: 88px;
  margin-top: 10px;
  padding: 10px;
  border: 1px solid var(--c-border);
  border-radius: 10px;
  background-color: var(--c-pill-bg);
  color: var(--c-text);
  font-family: inherit;
  font-size: 13px;
  line-height: 1.5;
  outline: none;
  resize: none;
}

.refund-input:focus {
  border-color: var(--c-focus);
}

.refund-sheet-actions {
  display: flex;
  gap: 10px;
  margin-top: 12px;
}

.refund-sheet-actions .keep-btn {
  flex: 1;
  margin-top: 0;
  padding: 11px 0;
  border: 1px solid var(--c-border);
  border-radius: 10px;
  background-color: var(--c-card);
}

.refund-submit {
  flex: 2;
  padding: 11px 0;
  border: none;
  border-radius: 10px;
  background-color: var(--c-accent);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
}

.refund-submit:disabled {
  opacity: 0.6;
}
</style>
