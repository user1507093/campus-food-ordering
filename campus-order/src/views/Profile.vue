<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  fetchAccountTransactions,
  fetchCoupons,
  fetchFavoriteIds,
  fetchProfile,
  fetchUsedCoupons,
  rechargeAccount,
} from '../api'
import { useAuthStore } from '../stores/auth'
import { useCartStore } from '../stores/cart'

const auth = useAuthStore()
const cart = useCartStore()
const router = useRouter()

const loading = ref(true)
const loadError = ref('')
const couponCount = ref(null)
const favoriteCount = ref(null)

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const data = await fetchProfile()
    auth.setUser(data.user)
    auth.setAccount(data.account)
  } catch {
    loadError.value = '资料暂时加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

async function loadCounts() {
  const [couponResult, usedResult, favoriteResult] = await Promise.allSettled([
    fetchCoupons(),
    fetchUsedCoupons(),
    fetchFavoriteIds(),
  ])
  if (couponResult.status === 'fulfilled') {
    const usedCodes =
      usedResult.status === 'fulfilled' ? usedResult.value.codes || [] : []
    couponCount.value = couponResult.value.filter(
      (coupon) => !usedCodes.includes(coupon.code),
    ).length
  } else {
    couponCount.value = null
  }
  favoriteCount.value =
    favoriteResult.status === 'fulfilled' ? favoriteResult.value.length : null
}

onMounted(() => {
  load()
  loadCounts()
})

const features = computed(() => {
  const list = [
    { label: '我的订单', icon: 'icon-order', to: '/orders' },
    { label: '优惠券', icon: 'icon-coupon', to: '/coupons' },
    { label: '地址簿', icon: 'icon-pin', to: '/addresses' },
    { label: '我的收藏', icon: 'icon-favorite', to: '/favorites' },
    { label: 'AI 点餐', icon: 'icon-sparkle', to: '/ai' },
    { label: '个人资料', icon: 'icon-profile', to: '/profile/edit' },
  ]
  if (auth.isAdmin) {
    list.push({ label: '商家工作台', icon: 'icon-chef', to: '/admin' })
  }
  return list
})

function logout() {
  auth.logout()
  cart.showToast('已退出登录')
  router.replace('/menu')
}

/* ---------------- 账户明细弹层 ---------------- */

/** 流水类型与渠道中文文案 */
const TYPE_TEXT = { RECHARGE: '充值', PAYMENT: '消费', REFUND: '退款' }
const CHANNEL_TEXT = { BALANCE: '余额', CAMPUS_CARD: '校园卡' }

const sheetOpen = ref(false)
const transactions = ref([])
const txLoading = ref(false)
const txError = ref('')

/** 快捷充值金额与当前渠道 */
const QUICK_AMOUNTS = [20, 50, 100]
const selectedAmount = ref(20)
const customAmount = ref('')
const rechargeChannel = ref('BALANCE')
const recharging = ref(false)
const rechargeError = ref('')

function typeText(type) {
  return TYPE_TEXT[type] || '其他'
}

function channelText(channel) {
  return CHANNEL_TEXT[channel] || '余额'
}

/** 出账显示负号，入账显示正号 */
function signedAmount(amount) {
  const value = Number(amount) || 0
  const sign = value < 0 ? '-' : '+'
  return `${sign}¥${Math.abs(value).toFixed(2)}`
}

/** createdAt 统一格式化为 YYYY-MM-DD HH:mm */
function formatTime(value) {
  if (!value) return ''
  return String(value).replace('T', ' ').slice(0, 16)
}

async function loadTransactions() {
  txLoading.value = true
  txError.value = ''
  try {
    const data = await fetchAccountTransactions()
    transactions.value = (data?.items || []).slice(0, 20)
    if (data?.account) auth.setAccount(data.account)
  } catch {
    transactions.value = []
    txError.value = '账户记录加载失败，请稍后重试'
  } finally {
    txLoading.value = false
  }
}

function openSheet() {
  sheetOpen.value = true
  loadTransactions()
}

function closeSheet() {
  sheetOpen.value = false
}

/** 选择快捷金额时清空自定义输入 */
function pickAmount(value) {
  selectedAmount.value = value
  customAmount.value = ''
  rechargeError.value = ''
}

async function submitRecharge() {
  rechargeError.value = ''
  const raw = customAmount.value === '' ? selectedAmount.value : Number(customAmount.value)
  const amount = Math.round(raw * 100) / 100
  if (!Number.isFinite(amount) || Number.isNaN(amount)) {
    rechargeError.value = '请输入 1~500 之间的充值金额'
    return
  }
  if (amount < 1 || amount > 500) {
    rechargeError.value = '充值金额需在 1~500 元之间'
    return
  }
  recharging.value = true
  try {
    const data = await rechargeAccount(amount, rechargeChannel.value)
    if (data?.account) auth.setAccount(data.account)
    customAmount.value = ''
    cart.showToast('充值成功')
    await loadTransactions()
  } catch (err) {
    rechargeError.value = err?.message || '充值失败，请稍后重试'
  } finally {
    recharging.value = false
  }
}
</script>

<template>
  <section class="profile-page">
    <div class="user-card">
      <span class="avatar">{{ auth.avatarText }}</span>
      <div class="user-info">
        <h1 class="nickname">{{ auth.displayName }}</h1>
        <p class="username">@{{ auth.user?.username }}</p>
        <p v-if="auth.user?.studentNo" class="student-no">学号 {{ auth.user.studentNo }}</p>
      </div>
      <span v-if="auth.isAdmin" class="role-badge">商家</span>
      <RouterLink to="/profile/edit" class="edit-btn">编辑</RouterLink>
    </div>

    <div v-if="loadError" class="load-error">
      <span>{{ loadError }}</span>
      <button type="button" @click="load">重新加载</button>
    </div>

    <!-- 钱包 -->
    <div class="wallet-card">
      <div class="wallet-head">
        <span class="wallet-title">我的钱包</span>
        <button type="button" class="wallet-link" @click="openSheet">明细 ›</button>
      </div>
      <div class="wallet-grid">
        <div class="wallet-item">
          <span class="wallet-label">余额</span>
          <strong class="wallet-value">¥{{ auth.account?.balance ?? (loading ? '…' : '—') }}</strong>
        </div>
        <div class="wallet-item">
          <span class="wallet-label">校园卡</span>
          <strong class="wallet-value">¥{{ auth.account?.campusCard ?? (loading ? '…' : '—') }}</strong>
        </div>
        <div class="wallet-item">
          <span class="wallet-label">积分</span>
          <strong class="wallet-value accent">
            {{ auth.account?.points ?? (loading ? '…' : '—') }}
          </strong>
        </div>
      </div>
    </div>

    <!-- 快捷数据 -->
    <div class="quick-card">
      <RouterLink to="/coupons" class="quick-item">
        <strong class="quick-value">{{ couponCount ?? '—' }}</strong>
        <span class="quick-label">优惠券</span>
      </RouterLink>
      <RouterLink to="/favorites" class="quick-item">
        <strong class="quick-value">{{ favoriteCount ?? '—' }}</strong>
        <span class="quick-label">我的收藏</span>
      </RouterLink>
      <RouterLink to="/orders" class="quick-item">
        <strong class="quick-value">全部</strong>
        <span class="quick-label">我的订单</span>
      </RouterLink>
    </div>

    <!-- 我的功能 -->
    <section class="feature-card">
      <h2 class="section-title">我的功能</h2>
      <div class="feature-grid">
        <RouterLink
          v-for="item in features"
          :key="item.label"
          :to="item.to"
          class="feature-item"
        >
          <span class="feature-icon">
            <i class="icon" :class="item.icon"></i>
          </span>
          <span class="feature-label">{{ item.label }}</span>
        </RouterLink>
      </div>
    </section>

    <button class="logout-btn" type="button" @click="logout">退出登录</button>

    <!-- 账户明细 / 充值 底部弹层 -->
    <Teleport to="body">
      <div v-if="sheetOpen" class="sheet-mask" @click.self="closeSheet">
        <section class="sheet" role="dialog" aria-label="账户明细">
          <header class="sheet-head">
            <h2 class="sheet-title">账户明细</h2>
            <button type="button" class="sheet-close" @click="closeSheet">关闭</button>
          </header>

          <div class="sheet-summary">
            <div class="summary-item">
              <span class="summary-label">当前余额</span>
              <strong class="summary-value">¥{{ auth.account?.balance ?? '—' }}</strong>
            </div>
            <div class="summary-item">
              <span class="summary-label">校园卡</span>
              <strong class="summary-value">¥{{ auth.account?.campusCard ?? '—' }}</strong>
            </div>
          </div>

          <!-- 充值 -->
          <div class="recharge">
            <div class="recharge-row">
              <span class="recharge-label">充值金额</span>
              <div class="chips">
                <button
                  v-for="value in QUICK_AMOUNTS"
                  :key="value"
                  type="button"
                  class="chip"
                  :class="{ active: customAmount === '' && selectedAmount === value }"
                  @click="pickAmount(value)"
                >
                  ¥{{ value }}
                </button>
              </div>
            </div>
            <div class="recharge-row">
              <span class="recharge-label">自定义</span>
              <input
                v-model="customAmount"
                class="amount-input"
                type="number"
                inputmode="decimal"
                min="1"
                max="500"
                placeholder="1~500 元"
              />
            </div>
            <div class="recharge-row">
              <span class="recharge-label">充值渠道</span>
              <div class="chips">
                <button
                  type="button"
                  class="chip"
                  :class="{ active: rechargeChannel === 'BALANCE' }"
                  @click="rechargeChannel = 'BALANCE'"
                >
                  余额
                </button>
                <button
                  type="button"
                  class="chip"
                  :class="{ active: rechargeChannel === 'CAMPUS_CARD' }"
                  @click="rechargeChannel = 'CAMPUS_CARD'"
                >
                  校园卡
                </button>
              </div>
            </div>
            <p v-if="rechargeError" class="recharge-error">{{ rechargeError }}</p>
            <button
              type="button"
              class="recharge-btn"
              :disabled="recharging"
              @click="submitRecharge"
            >
              {{ recharging ? '充值中…' : '确认充值' }}
            </button>
          </div>

          <!-- 最近流水 -->
          <div class="tx-list">
            <p v-if="txLoading" class="tx-state">加载中…</p>
            <div v-else-if="txError" class="tx-state">
              <span>{{ txError }}</span>
              <button type="button" class="retry-btn" @click="loadTransactions">重新加载</button>
            </div>
            <p v-else-if="!transactions.length" class="tx-state">暂无账户记录</p>
            <ul v-else class="tx-items">
              <li v-for="item in transactions" :key="item.id" class="tx-item">
                <div class="tx-main">
                  <p class="tx-type">
                    {{ typeText(item.type) }}
                    <span class="tx-channel">{{ channelText(item.channel) }}</span>
                  </p>
                  <p v-if="item.note" class="tx-note">{{ item.note }}</p>
                  <p class="tx-time">{{ formatTime(item.createdAt) }}</p>
                </div>
                <span class="tx-amount" :class="item.amount > 0 ? 'in' : 'out'">
                  {{ signedAmount(item.amount) }}
                </span>
              </li>
            </ul>
          </div>
        </section>
      </div>
    </Teleport>
  </section>
</template>

<style scoped>
.profile-page {
  padding-bottom: 12px;
}

.user-card {
  position: relative;
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 12px;
  padding: 18px 16px;
  background: linear-gradient(135deg, var(--c-primary), #2f7a63);
  border-radius: var(--radius-lg);
  color: #fff;
  box-shadow: var(--shadow-card);
}

.avatar {
  width: 54px;
  height: 54px;
  flex-shrink: 0;
  border-radius: 50%;
  background-color: var(--c-green-light);
  color: var(--c-primary);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
  font-weight: 700;
}

.user-info {
  flex: 1;
  min-width: 0;
}

.nickname {
  font-size: 21px;
  font-weight: 700;
}

.username {
  margin-top: 2px;
  font-size: 12px;
  opacity: 0.82;
}

.student-no {
  margin-top: 2px;
  font-size: 12px;
  opacity: 0.82;
}

.role-badge {
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  background-color: var(--c-focus);
  color: #fff;
  font-size: 11px;
  font-weight: 600;
}

.edit-btn {
  padding: 4px 12px;
  border: 1px solid rgba(255, 255, 255, 0.55);
  border-radius: var(--radius-pill);
  color: #fff;
  font-size: 11px;
}

.load-error {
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

.load-error button {
  padding: 4px 10px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-primary);
  font-size: 11px;
  cursor: pointer;
}

.wallet-card {
  margin-top: 12px;
  padding: 12px 0 14px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

/* 钱包卡片头部：标题 + 明细入口 */
.wallet-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 14px 8px;
}

.wallet-title {
  font-size: 13px;
  font-weight: 700;
}

.wallet-link {
  padding: 3px 10px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-primary);
  font-family: inherit;
  font-size: 11px;
  cursor: pointer;
}

.wallet-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
}

.wallet-item {
  text-align: center;
  border-right: 1px solid var(--c-border);
}

.wallet-item:last-child {
  border-right: none;
}

.wallet-label {
  display: block;
  color: var(--c-text-sub);
  font-size: 11px;
}

.wallet-value {
  display: block;
  margin-top: 4px;
  font-size: 19px;
  font-weight: 700;
}

.wallet-value.accent {
  color: var(--c-accent);
}

.quick-card {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  margin-top: 10px;
  padding: 13px 0;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.quick-item {
  text-align: center;
  border-right: 1px solid var(--c-border);
}

.quick-item:last-child {
  border-right: none;
}

.quick-value {
  display: block;
  font-size: 19px;
  font-weight: 700;
}

.quick-label {
  display: block;
  margin-top: 2px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.feature-card {
  margin-top: 10px;
  padding: 14px 12px 6px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.section-title {
  margin-bottom: 10px;
  font-size: 15px;
  font-weight: 700;
}

.feature-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
}

.feature-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 8px 2px 12px;
  color: var(--c-text);
}

.feature-icon {
  width: 42px;
  height: 42px;
  border-radius: 50%;
  background-color: var(--c-green-light);
  display: flex;
  align-items: center;
  justify-content: center;
}

.feature-icon .icon {
  width: 21px;
  height: 21px;
  color: var(--c-primary);
}

.feature-label {
  font-size: 11px;
  text-align: center;
  white-space: nowrap;
}

.logout-btn {
  width: 100%;
  margin-top: 14px;
  padding: 12px 0;
  border: 1px solid var(--c-border);
  border-radius: 10px;
  background-color: var(--c-card);
  color: var(--c-accent);
  font-size: 14px;
  cursor: pointer;
}

/* ---------- 账户明细弹层 ---------- */
.sheet-mask {
  position: fixed;
  inset: 0;
  z-index: 80;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background-color: rgba(0, 0, 0, 0.35);
}

.sheet {
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: 480px;
  max-height: 82vh;
  padding: 16px 16px 20px;
  background-color: var(--c-card);
  border-radius: var(--radius-card) var(--radius-card) 0 0;
  color: var(--c-text);
}

.sheet-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.sheet-title {
  font-size: 16px;
  font-weight: 700;
}

.sheet-close {
  padding: 3px 10px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-text-sub);
  font-family: inherit;
  font-size: 11px;
  cursor: pointer;
}

/* 当前余额 / 校园卡 */
.sheet-summary {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
  margin-top: 12px;
  padding: 10px 0;
  background-color: var(--c-green-light);
  border-radius: var(--radius-card);
}

.summary-item {
  text-align: center;
}

.summary-label {
  display: block;
  color: var(--c-text-sub);
  font-size: 11px;
}

.summary-value {
  display: block;
  margin-top: 2px;
  font-size: 17px;
  font-weight: 700;
  color: var(--c-primary);
}

/* 充值表单 */
.recharge {
  margin-top: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--c-border);
}

.recharge-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}

.recharge-label {
  flex-shrink: 0;
  width: 56px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.chips {
  display: flex;
  flex: 1;
  gap: 8px;
}

.chip {
  flex: 1;
  padding: 6px 0;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-bg);
  color: var(--c-text);
  font-family: inherit;
  font-size: 12px;
  cursor: pointer;
}

.chip.active {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-weight: 600;
}

.amount-input {
  flex: 1;
  min-width: 0;
  padding: 7px 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-bg);
  color: var(--c-text);
  font-family: inherit;
  font-size: 12px;
}

.amount-input:focus {
  outline: none;
  border-color: var(--c-primary);
}

.recharge-error {
  margin-bottom: 8px;
  color: var(--c-accent);
  font-size: 11px;
}

.recharge-btn {
  width: 100%;
  padding: 10px 0;
  border: none;
  border-radius: var(--radius-pill);
  background-color: var(--c-primary);
  color: var(--c-card);
  font-family: inherit;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
}

.recharge-btn:disabled {
  opacity: 0.6;
  cursor: default;
}

/* 流水列表 */
.tx-list {
  flex: 1;
  min-height: 80px;
  margin-top: 10px;
  overflow-y: auto;
}

.tx-state {
  padding: 18px 4px;
  color: var(--c-text-sub);
  font-size: 13px;
  text-align: center;
}

.retry-btn {
  display: inline-block;
  margin-left: 8px;
  padding: 4px 12px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-primary);
  font-family: inherit;
  font-size: 11px;
  cursor: pointer;
}

.tx-items {
  list-style: none;
}

.tx-item {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 0;
  border-bottom: 1px solid var(--c-border);
}

.tx-item:last-child {
  border-bottom: none;
}

.tx-main {
  flex: 1;
  min-width: 0;
}

.tx-type {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
}

.tx-channel {
  padding: 1px 7px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  color: var(--c-text-sub);
  font-size: 10px;
  font-weight: 400;
}

.tx-note {
  margin-top: 2px;
  overflow: hidden;
  color: var(--c-text-sub);
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tx-time {
  margin-top: 2px;
  color: var(--c-text-sub);
  font-size: 10px;
}

.tx-amount {
  flex-shrink: 0;
  font-size: 14px;
  font-weight: 700;
}

/* 入账用主色，出账用强调橙红 */
.tx-amount.in {
  color: var(--c-primary);
}

.tx-amount.out {
  color: var(--c-accent);
}
</style>
