<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { useCartStore } from '../stores/cart'
import { fetchAddresses, fetchBusinessHours, fetchCoupons, fetchUsedCoupons, submitOrder } from '../api'
import Stepper from '../components/Stepper.vue'
import { iconUrl, photoUrl } from '../utils/icons'

const cart = useCartStore()
const auth = useAuthStore()
const router = useRouter()

// 提交中状态（防止重复点击）
const submitting = ref(false)

// 取餐方式与备注
const pickupType = ref('delivery')
const remark = ref('')

// 营业状态：休息时段禁止下单
const biz = ref({ open: true, message: '', label: '营业中' })

// 配送联系人（来自地址簿）与餐具需求
const contact = ref({ contactName: '', phone: '' })
const needTableware = ref(true)

// 预约取餐时间（仅自取）
const pickupTime = ref('')
const timeSheet = ref(false)
const timeOptions = computed(() => {
  const options = []
  const start = new Date(Date.now() + 15 * 60000)
  start.setSeconds(0, 0)
  start.setMinutes(Math.ceil(start.getMinutes() / 15) * 15)
  for (let i = 0; i < 4; i += 1) {
    const time = new Date(start.getTime() + i * 15 * 60000)
    const hh = String(time.getHours()).padStart(2, '0')
    const mm = String(time.getMinutes()).padStart(2, '0')
    options.push(`${hh}:${mm}`)
  }
  return options
})

function choosePickupTime(value) {
  pickupTime.value = value
  timeSheet.value = false
}

function syncContact(address) {
  if (!address) return
  contact.value = { contactName: address.contactName || '', phone: address.phone || '' }
}

async function loadHours() {
  try {
    biz.value = await fetchBusinessHours()
  } catch {
    /* 状态获取失败时不阻塞购物车 */
  }
}

// 优惠券
const coupons = ref([])
const couponsError = ref('')
const usedCoupons = ref([])
const selectedCoupon = ref(null)
const couponSheet = ref(false)

const availableCouponCount = computed(
  () => coupons.value.filter((coupon) => !usedCoupons.value.includes(coupon.code)).length,
)

const discount = computed(() => {
  const coupon = selectedCoupon.value
  if (!coupon || cart.totalPrice < coupon.threshold) return 0
  return Math.min(coupon.amount, cart.totalPrice)
})

const payable = computed(() => Math.max(0, cart.totalPrice - discount.value))

/** 优惠券是否已过期（无 expireAt 视为长期有效） */
function couponExpired(coupon) {
  if (!coupon?.expireAt) return false
  return new Date(`${coupon.expireAt}T23:59:59`).getTime() < Date.now()
}

function chooseCoupon(coupon) {
  if (usedCoupons.value.includes(coupon.code)) {
    cart.showToast('该优惠券已使用')
    return
  }
  if (couponExpired(coupon)) {
    cart.showToast('该优惠券已过期')
    return
  }
  if (cart.totalPrice < coupon.threshold) {
    cart.showToast(`还差 ¥${coupon.threshold - cart.totalPrice} 可使用该券`)
    return
  }
  selectedCoupon.value = selectedCoupon.value?.code === coupon.code ? null : coupon
  couponSheet.value = false
}

function clearCoupon() {
  selectedCoupon.value = null
  couponSheet.value = false
}

function couponState(coupon) {
  if (usedCoupons.value.includes(coupon.code)) return '已使用'
  if (couponExpired(coupon)) return '已过期'
  if (cart.totalPrice < coupon.threshold) {
    return `还差 ¥${coupon.threshold - cart.totalPrice}`
  }
  if (selectedCoupon.value?.code === coupon.code) return '已选'
  return '使用'
}

async function loadCoupons() {
  try {
    coupons.value = await fetchCoupons()
    couponsError.value = ''
  } catch {
    coupons.value = []
    couponsError.value = '优惠券暂时加载失败'
  }
}

/** 已使用券（同一张券只能用于一笔有效订单） */
async function loadUsedCoupons() {
  try {
    const data = await fetchUsedCoupons()
    usedCoupons.value = data.codes || []
  } catch {
    usedCoupons.value = []
  }
}

onMounted(async () => {
  loadHours()
  await loadCoupons()
  if (auth.isLoggedIn) {
    loadAddresses()
    loadUsedCoupons()
  }
})

// 地址选择弹层
const addressSheet = ref(false)
const addressOptions = ref([])
const addressLoading = ref(false)
const addressError = ref('')
// 图片加载失败的商品（回退为图标）
const failedPhotos = ref(new Set())

function markPhotoFailed(item) {
  failedPhotos.value = new Set([...failedPhotos.value, item.key])
}

async function loadAddresses() {
  addressLoading.value = true
  addressError.value = ''
  try {
    addressOptions.value = await fetchAddresses()
    if (!addressOptions.value.length) return
    const current = addressOptions.value.find((item) => item.detail === cart.address)
    const fallback = addressOptions.value.find((item) => item.isDefault)
    if (!current && fallback) {
      cart.setAddress(fallback.detail)
      syncContact(fallback)
    } else if (current) {
      syncContact(current)
    }
  } catch {
    addressError.value = '地址暂时加载失败，请稍后重试'
  } finally {
    addressLoading.value = false
  }
}

async function openAddressSheet() {
  if (!auth.isLoggedIn) {
    cart.showToast('请先登录后选择地址')
    router.push({ path: '/login', query: { redirect: '/cart' } })
    return
  }
  addressSheet.value = true
  await loadAddresses()
}

function chooseAddress(address) {
  cart.setAddress(address.detail)
  syncContact(address)
  addressSheet.value = false
}

// 删除单个菜品（规格行）
function handleRemove(item) {
  cart.remove(item.key)
  cart.showToast(`${item.name}已移除`)
}

// 清空购物车：二次点击确认（3 秒内有效）
const confirmClear = ref(false)
let clearTimer = null

function handleClear() {
  if (!confirmClear.value) {
    confirmClear.value = true
    cart.showToast('再点一次确认清空')
    clearTimer = setTimeout(() => {
      confirmClear.value = false
    }, 5000)
    return
  }
  clearTimeout(clearTimer)
  confirmClear.value = false
  cart.clear()
  cart.showToast('购物车已清空')
}

// 提交订单：调用后端 → 成功后清空购物车、跳转订单详情完成支付
async function handleSubmit() {
  if (!cart.items.length || submitting.value) return
  if (!biz.value.open) {
    cart.showToast(biz.value.message || '当前为休息时段，暂不可下单')
    return
  }
  if (!auth.isLoggedIn) {
    cart.showToast('请先登录后下单')
    router.push({ path: '/login', query: { redirect: '/cart' } })
    return
  }
  if (selectedCoupon.value && cart.totalPrice < selectedCoupon.value.threshold) {
    cart.showToast(`满 ${selectedCoupon.value.threshold} 元可用该券`)
    return
  }
  submitting.value = true
  try {
    const order = await submitOrder(cart.items, cart.address, {
      pickupType: pickupType.value === 'pickup' ? 'PICKUP' : 'DELIVERY',
      remark: remark.value.trim(),
      couponCode: selectedCoupon.value?.code,
      contactName: pickupType.value === 'delivery' ? contact.value.contactName : '',
      contactPhone: pickupType.value === 'delivery' ? contact.value.phone : '',
      tableware: needTableware.value ? 1 : 0,
      pickupTime: pickupType.value === 'pickup' ? pickupTime.value : '',
    })
    cart.clear()
    cart.showToast('订单已提交，请完成支付')
    router.push(`/orders/${order.id}`)
  } catch (err) {
    cart.showToast(err.message || '下单失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <section class="cart-page">
    <!-- 返回菜单 -->
    <RouterLink to="/menu" class="back-link">
      <i class="icon icon-back"></i>
      <span>返回菜单</span>
    </RouterLink>

    <div class="title-row">
      <h1 class="page-title">购物车</h1>
      <RouterLink to="/orders" class="orders-link">
        <span>我的订单</span>
        <i class="icon icon-right"></i>
      </RouterLink>
    </div>

    <!-- 有商品 -->
    <div v-if="cart.items.length" class="cart-card">
      <div v-for="item in cart.items" :key="item.key" class="item-row">
        <div class="item-img">
          <img
            v-if="item.photo && !failedPhotos.has(item.key)"
            class="item-photo"
            :src="photoUrl(item.photo)"
            :alt="item.name"
            @error="markPhotoFailed(item)"
          />
          <i v-else class="item-icon" :style="{ '--icon': iconUrl(item.image) }"></i>
        </div>
        <div class="item-info">
          <h3 class="item-name">{{ item.name }}</h3>
          <p v-if="item.specText" class="item-spec">{{ item.specText }}</p>
          <span class="item-price"><em>¥</em>{{ item.price }}</span>
        </div>
        <div class="item-actions">
          <Stepper
            :count="item.count"
            @increase="cart.increase(item.key)"
            @decrease="cart.decrease(item.key)"
          />
          <button class="item-del" type="button" @click="handleRemove(item)">
            <i class="icon icon-trash"></i>
          </button>
        </div>
      </div>

      <!-- 取餐方式 -->
      <div class="pickup-row">
        <button
          class="pickup-btn"
          :class="{ active: pickupType === 'delivery' }"
          type="button"
          @click="pickupType = 'delivery'"
        >
          配送到宿舍
        </button>
        <button
          class="pickup-btn"
          :class="{ active: pickupType === 'pickup' }"
          type="button"
          @click="pickupType = 'pickup'"
        >
          到店自取
        </button>
      </div>

      <button
        v-if="pickupType === 'delivery'"
        class="delivery-row"
        type="button"
        @click="openAddressSheet"
      >
        <span class="delivery-left">
          <i class="icon icon-pin"></i>
          <span>配送到</span>
        </span>
        <span class="delivery-right">
          <span class="delivery-addr">{{ cart.address }}</span>
          <small v-if="contact.contactName || contact.phone" class="delivery-contact">
            {{ contact.contactName }}{{ contact.phone ? ' · ' + contact.phone : '' }}
          </small>
          <i class="icon icon-right"></i>
        </span>
      </button>
      <div v-else class="delivery-row static">
        <span class="delivery-left">
          <i class="icon icon-pin"></i>
          <span>自取点</span>
        </span>
        <span class="delivery-addr">第一食堂自取窗口</span>
      </div>

      <!-- 自取订单可预约错峰取餐 -->
      <button
        v-if="pickupType === 'pickup'"
        class="delivery-row"
        type="button"
        @click="timeSheet = true"
      >
        <span class="delivery-left">
          <i class="icon icon-order"></i>
          <span>取餐时间</span>
        </span>
        <span class="delivery-right">
          <span class="delivery-addr">{{ pickupTime ? `预约 ${pickupTime}` : '尽快取餐' }}</span>
          <i class="icon icon-right"></i>
        </span>
      </button>

      <!-- 备注 -->
      <div class="remark-row">
        <input
          v-model="remark"
          class="remark-input"
          type="text"
          maxlength="200"
          placeholder="备注：少辣、不要葱…"
        />
      </div>

      <!-- 餐具需求 -->
      <div class="tableware-row">
        <span class="tableware-label">餐具</span>
        <button class="tableware-toggle" type="button" @click="needTableware = !needTableware">
          {{ needTableware ? '需要餐具' : '不需要餐具' }}
          <i class="icon icon-right"></i>
        </button>
      </div>

      <!-- 优惠券：点开选择，浏览全部券去「我的」 -->
      <div class="coupon-row">
        <span class="coupon-label">优惠券</span>
        <button class="coupon-entry" type="button" @click="couponSheet = true">
          <span v-if="selectedCoupon" class="coupon-selected">
            {{ selectedCoupon.title }}<em> -¥{{ discount }}</em>
          </span>
          <span v-else>
            {{ availableCouponCount ? availableCouponCount + ' 张可用' : '暂无可用' }}
          </span>
          <i class="icon icon-right"></i>
        </button>
      </div>

      <div class="summary-row">
        <span class="total-count">共 {{ cart.totalCount }} 份</span>
        <span class="total-label">
          {{ discount ? '小计' : '合计' }}
          <em class="total-price" :class="{ minor: discount }">¥{{ cart.totalPrice }}</em>
        </span>
      </div>
      <div v-if="discount" class="summary-row discount-row">
        <span class="discount-label">优惠券 {{ selectedCoupon.title }}</span>
        <span class="discount-value">-¥{{ discount }}</span>
      </div>
      <div v-if="discount" class="summary-row payable-row">
        <span>应付</span>
        <em class="total-price">¥{{ payable }}</em>
      </div>

      <p v-if="!biz.open" class="closed-tip">{{ biz.message }}</p>
      <button
        class="submit-btn"
        type="button"
        :disabled="submitting || !biz.open"
        @click="handleSubmit"
      >
        <span>{{ !biz.open ? '休息中，暂不可下单' : submitting ? '提交中…' : '提交订单' }}</span>
        <i class="icon icon-right"></i>
      </button>

      <button class="clear-btn" type="button" @click="handleClear">
        {{ confirmClear ? '再点一次确认清空' : '清空购物车' }}
      </button>
    </div>

    <!-- 取餐时间弹层 -->
    <div v-if="timeSheet" class="sheet-mask" @click.self="timeSheet = false">
      <div class="sheet">
        <h3 class="sheet-title">选择取餐时间</h3>
        <p class="coupon-sheet-tip">错峰取餐可以少等一会儿</p>
        <button
          class="time-option"
          :class="{ active: !pickupTime }"
          type="button"
          @click="choosePickupTime('')"
        >
          <span>尽快取餐</span>
          <small>大约 15 分钟后可取</small>
          <i v-if="!pickupTime" class="icon icon-check"></i>
        </button>
        <button
          v-for="time in timeOptions"
          :key="time"
          class="time-option"
          :class="{ active: pickupTime === time }"
          type="button"
          @click="choosePickupTime(time)"
        >
          <span>{{ time }}</span>
          <small>预约该时段取餐</small>
          <i v-if="pickupTime === time" class="icon icon-check"></i>
        </button>
        <button class="sheet-clear" type="button" @click="timeSheet = false">关闭</button>
      </div>
    </div>

    <!-- 优惠券选择弹层 -->
    <div v-if="couponSheet" class="sheet-mask" @click.self="couponSheet = false">
      <div class="sheet">
        <h3 class="sheet-title">选择优惠券</h3>
        <p class="coupon-sheet-tip">每张券限用一次，未达到门槛暂不可用</p>
        <div v-if="couponsError" class="sheet-error">
          <p>{{ couponsError }}</p>
          <button class="retry-btn" type="button" @click="loadCoupons">重新加载</button>
        </div>
        <template v-else-if="coupons.length">
          <button
            v-for="coupon in coupons"
            :key="coupon.code"
            class="coupon-option"
            :class="{
              active: selectedCoupon?.code === coupon.code,
              disabled:
                cart.totalPrice < coupon.threshold ||
                usedCoupons.includes(coupon.code) ||
                couponExpired(coupon),
            }"
            type="button"
            @click="chooseCoupon(coupon)"
          >
            <span class="coupon-option-amount">¥{{ coupon.amount }}</span>
            <span class="coupon-option-info">
              <strong>{{ coupon.title }}</strong>
              <small>
                满 ¥{{ coupon.threshold }} 可用{{ coupon.expireAt ? ` · ${coupon.expireAt} 到期` : '' }}
              </small>
            </span>
            <span class="coupon-option-state">{{ couponState(coupon) }}</span>
          </button>
        </template>
        <p v-else class="sheet-hint">暂无可用优惠券</p>
        <button class="sheet-clear" type="button" @click="clearCoupon">
          {{ selectedCoupon ? '不使用优惠券' : '关闭' }}
        </button>
      </div>
    </div>

    <!-- 地址选择弹层 -->
    <div v-if="addressSheet" class="sheet-mask" @click.self="addressSheet = false">
      <div class="sheet">
        <h3 class="sheet-title">选择配送地址</h3>
        <p v-if="addressLoading" class="sheet-hint">加载中…</p>
        <div v-else-if="addressError" class="sheet-error">
          <p>{{ addressError }}</p>
          <button class="retry-btn" type="button" @click="loadAddresses">重新加载</button>
        </div>
        <template v-else-if="addressOptions.length">
          <button
            v-for="address in addressOptions"
            :key="address.id"
            class="sheet-item"
            :class="{ active: address.detail === cart.address }"
            type="button"
            @click="chooseAddress(address)"
          >
            <span class="sheet-address">
              <strong>{{ address.detail }}</strong>
              <small>{{ address.contactName }}{{ address.phone ? ' · ' + address.phone : '' }}</small>
            </span>
            <i v-if="address.detail === cart.address" class="icon icon-check"></i>
          </button>
        </template>
        <p v-else class="sheet-hint">还没有收货地址，请先添加</p>
        <RouterLink to="/addresses" class="sheet-manage" @click="addressSheet = false">
          管理地址簿
        </RouterLink>
      </div>
    </div>

    <!-- 空购物车 -->
    <div v-else class="empty">
      <p class="empty-text">购物车还是空的</p>
      <RouterLink to="/menu" class="empty-link">去点餐</RouterLink>
    </div>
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

.page-title {
  margin: 8px 0 14px;
  font-size: 30px;
  font-weight: 700;
}

.title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.orders-link {
  display: flex;
  align-items: center;
  gap: 2px;
  color: var(--c-text-sub);
  font-size: 13px;
}

.orders-link .icon {
  width: 12px;
  height: 12px;
}

.pickup-row {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}

.pickup-btn {
  flex: 1;
  padding: 8px 0;
  border: 1px solid var(--c-border);
  border-radius: 8px;
  background-color: var(--c-pill-bg);
  color: var(--c-text-sub);
  font-size: 13px;
  cursor: pointer;
}

.pickup-btn.active {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-weight: 600;
}

.delivery-row.static {
  cursor: default;
}

.remark-row {
  margin-top: 10px;
}

.remark-input {
  width: 100%;
  height: 38px;
  padding: 0 12px;
  border: 1px solid var(--c-border);
  border-radius: 8px;
  background-color: var(--c-card);
  font-size: 13px;
  outline: none;
}

.remark-input:focus {
  border-color: var(--c-focus);
}

/* 优惠券 */
.coupon-row {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}

.coupon-label {
  flex-shrink: 0;
  color: var(--c-text-sub);
  font-size: 13px;
  line-height: 32px;
}

.coupon-entry {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 32px;
  padding: 0 10px;
  border: 1px solid var(--c-border);
  border-radius: 8px;
  background-color: var(--c-pill-bg);
  color: var(--c-text-sub);
  font-family: inherit;
  font-size: 12px;
  cursor: pointer;
}

.coupon-entry .icon {
  width: 12px;
  height: 12px;
  color: var(--c-text-sub);
}

.coupon-selected {
  color: var(--c-accent);
  font-weight: 600;
}

.coupon-selected em {
  font-style: normal;
}

.coupon-sheet-tip {
  margin-bottom: 8px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.coupon-option {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 10px 6px;
  border: none;
  border-bottom: 1px solid var(--c-border);
  background: none;
  color: var(--c-text);
  font-family: inherit;
  text-align: left;
  cursor: pointer;
}

.coupon-option.active {
  border-radius: 8px;
  background-color: var(--c-green-light);
}

.coupon-option.disabled {
  opacity: 0.55;
}

.coupon-option-amount {
  width: 50px;
  flex-shrink: 0;
  color: var(--c-accent);
  font-size: 22px;
  font-weight: 700;
  text-align: center;
}

.coupon-option-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.coupon-option-info strong {
  font-size: 13px;
  font-weight: 600;
}

.coupon-option-info small {
  color: var(--c-text-sub);
  font-size: 10px;
}

.coupon-option-state {
  flex-shrink: 0;
  color: var(--c-primary);
  font-size: 11px;
}

.coupon-option.disabled .coupon-option-state {
  color: var(--c-text-sub);
}

.sheet-clear {
  width: 100%;
  margin-top: 10px;
  padding: 10px 0;
  border: 1px solid var(--c-border);
  border-radius: 8px;
  background-color: var(--c-card);
  color: var(--c-text-sub);
  font-family: inherit;
  font-size: 13px;
  cursor: pointer;
}

.discount-row {
  margin-top: 6px;
  color: var(--c-accent);
  font-size: 13px;
}

.discount-value {
  font-weight: 600;
}

.payable-row {
  margin-top: 4px;
  font-size: 13px;
}

.total-price.minor {
  color: var(--c-text-sub);
  font-size: 16px;
}

.cart-card {
  padding: 14px;
  background-color: var(--c-card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
}

.item-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.item-img {
  width: 68px;
  height: 68px;
  flex-shrink: 0;
  border-radius: 10px;
  background-color: var(--c-bubble);
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.item-photo {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.item-icon {
  width: 54%;
  height: 54%;
  background-color: var(--c-primary);
  opacity: 0.35;
  -webkit-mask: var(--icon) center / contain no-repeat;
  mask: var(--icon) center / contain no-repeat;
}

.item-info {
  flex: 1;
  min-width: 0;
}

.item-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.item-del {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 2px;
  border: none;
  background: none;
  cursor: pointer;
}

.item-del .icon {
  width: 15px;
  height: 15px;
  color: var(--c-text-sub);
}

.item-name {
  font-size: 15px;
  font-weight: 600;
  line-height: 1.4;
}

.item-spec {
  margin-top: 1px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.item-price {
  display: inline-block;
  margin-top: 4px;
  color: var(--c-accent);
  font-size: 16px;
  font-weight: 700;
}

.item-price em {
  font-style: normal;
  font-size: 11px;
  margin-right: 1px;
}

.delivery-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  margin-top: 12px;
  padding: 9px 12px;
  border: none;
  background-color: var(--c-row-bg);
  border-radius: 8px;
  font-family: inherit;
  font-size: 13px;
  text-align: left;
  cursor: pointer;
}

.delivery-right {
  display: flex;
  align-items: center;
  gap: 2px;
}

.delivery-right .icon {
  width: 12px;
  height: 12px;
  color: var(--c-text-sub);
}

.delivery-left {
  display: flex;
  align-items: center;
  gap: 4px;
  color: var(--c-text-sub);
}

.delivery-left .icon {
  width: 14px;
  height: 14px;
  color: var(--c-primary);
}

.delivery-addr {
  color: var(--c-text);
}

.summary-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-top: 12px;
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

.submit-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  width: 100%;
  margin-top: 12px;
  padding: 14px 0;
  border: none;
  border-radius: 10px;
  background-color: var(--c-primary);
  color: #fff;
  font-size: 15px;
  font-weight: 600;
  cursor: pointer;
}

/* 休息时段提示 */
.closed-tip {
  margin-top: 10px;
  padding: 8px 12px;
  border: 1px solid var(--c-accent);
  border-radius: var(--radius-pill);
  color: var(--c-accent);
  font-size: 11px;
  text-align: center;
}

.submit-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

/* 地址联系人 */
.delivery-contact {
  display: block;
  color: var(--c-text-sub);
  font-size: 11px;
}

/* 餐具需求 */
.tableware-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 12px 0 0;
}

.tableware-row.is-hidden {
  display: none;
}

/* 取餐时间选项 */
.time-option {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 2px;
  width: 100%;
  margin-top: 8px;
  padding: 10px 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  background-color: var(--c-pill-bg);
  text-align: left;
  cursor: pointer;
}

.time-option.active {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
}

.time-option span {
  font-size: 14px;
  font-weight: 600;
}

.time-option small {
  color: var(--c-text-sub);
  font-size: 11px;
}

.time-option .icon {
  position: absolute;
  top: 50%;
  right: 12px;
  transform: translateY(-50%);
  width: 15px;
  height: 15px;
  color: var(--c-primary);
}

.tableware-label {
  color: var(--c-text-sub);
  font-size: 13px;
}

.tableware-toggle {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 0;
  border: none;
  background: none;
  color: var(--c-primary);
  font-family: inherit;
  font-size: 13px;
  cursor: pointer;
}

.tableware-toggle .icon {
  width: 12px;
  height: 12px;
  color: var(--c-text-sub);
}

.submit-btn .icon {
  width: 14px;
  height: 14px;
}

.submit-btn:active {
  transform: scale(0.99);
}

.clear-btn {
  display: block;
  width: 100%;
  margin-top: 10px;
  padding: 6px 0;
  border: none;
  background: none;
  color: var(--c-text-sub);
  font-size: 12px;
  cursor: pointer;
}

/* 地址选择弹层 */
.sheet-mask {
  position: fixed;
  inset: 0;
  z-index: 60;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background-color: rgba(0, 0, 0, 0.35);
}

.sheet {
  width: 100%;
  max-width: 480px;
  padding: 16px 16px 24px;
  background-color: var(--c-card);
  border-radius: 16px 16px 0 0;
}

.sheet-title {
  margin-bottom: 8px;
  font-size: 16px;
  font-weight: 700;
}

.sheet-address {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.sheet-address strong {
  font-size: 14px;
  font-weight: 600;
}

.sheet-address small {
  color: var(--c-text-sub);
  font-size: 11px;
}

.sheet-hint {
  padding: 16px 4px;
  text-align: center;
  color: var(--c-text-sub);
  font-size: 13px;
}

.sheet-error {
  padding: 16px 4px;
  text-align: center;
  color: var(--c-text-sub);
  font-size: 13px;
}

.retry-btn {
  margin-top: 10px;
  padding: 7px 18px;
  border: 1px solid var(--c-primary);
  border-radius: 8px;
  background-color: transparent;
  color: var(--c-primary);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.sheet-manage {
  display: block;
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px solid var(--c-border);
  text-align: center;
  color: var(--c-primary);
  font-size: 13px;
  font-weight: 600;
}

.sheet-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 12px 4px;
  border: none;
  border-bottom: 1px solid var(--c-border);
  background: none;
  color: var(--c-text);
  font-family: inherit;
  font-size: 14px;
  text-align: left;
  cursor: pointer;
}

.sheet-item:last-child {
  border-bottom: none;
}

.sheet-item.active {
  color: var(--c-primary);
  font-weight: 600;
}

.sheet-item .icon {
  width: 15px;
  height: 15px;
  color: var(--c-primary);
}

/* 空状态 */
.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 80px 0;
}

.empty-text {
  color: var(--c-text-sub);
  font-size: 14px;
}

.empty-link {
  padding: 8px 22px;
  background-color: var(--c-primary);
  color: #fff;
  border-radius: var(--radius-pill);
  font-size: 14px;
}
</style>
