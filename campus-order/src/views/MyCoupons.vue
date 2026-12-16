<script setup>
import { computed, onMounted, ref } from 'vue'
import { fetchCoupons, fetchUsedCoupons } from '../api'

const coupons = ref([])
const usedCodes = ref([])
const loading = ref(true)
const loadError = ref('')

/** 距离到期还有几天：null 表示长期有效，负数表示已过期 */
function daysLeft(coupon) {
  if (!coupon?.expireAt) return null
  const end = new Date(`${coupon.expireAt}T23:59:59`)
  const diff = end.getTime() - Date.now()
  return Math.floor(diff / 86400000)
}

function isExpired(coupon) {
  const days = daysLeft(coupon)
  return days !== null && days < 0
}

/** 5 天内到期（含今天）视为临期 */
function isExpiring(coupon) {
  const days = daysLeft(coupon)
  return days !== null && days >= 0 && days <= 5
}

function expireText(coupon) {
  if (!coupon.expireAt) return '长期有效'
  const days = daysLeft(coupon)
  if (days < 0) return `已于 ${coupon.expireAt} 过期`
  if (days === 0) return `今天 ${coupon.expireAt} 到期`
  return `有效期至 ${coupon.expireAt}`
}

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const [listResult, usedResult] = await Promise.allSettled([
      fetchCoupons(),
      fetchUsedCoupons(),
    ])
    if (listResult.status === 'rejected') {
      throw listResult.reason
    }
    coupons.value = listResult.value
    usedCodes.value =
      usedResult.status === 'fulfilled' ? usedResult.value.codes || [] : []
  } catch {
    loadError.value = '优惠券暂时加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

onMounted(load)

// 已使用的券优先归入「已使用」，其余按是否过期分组
const availableCoupons = computed(() =>
  coupons.value.filter(
    (coupon) => !usedCodes.value.includes(coupon.code) && !isExpired(coupon),
  ),
)

const expiredCoupons = computed(() =>
  coupons.value.filter(
    (coupon) => !usedCodes.value.includes(coupon.code) && isExpired(coupon),
  ),
)

const usedCoupons = computed(() =>
  coupons.value.filter((coupon) => usedCodes.value.includes(coupon.code)),
)

const expiringCount = computed(
  () => availableCoupons.value.filter((coupon) => isExpiring(coupon)).length,
)
</script>

<template>
  <section class="coupons-page">
    <RouterLink to="/profile" class="back-link">
      <i class="icon icon-back"></i>
      <span>返回我的</span>
    </RouterLink>

    <div class="head-card">
      <div>
        <h1 class="head-title">我的优惠券</h1>
        <p class="head-sub">每张券限用一次，取消订单后自动退回</p>
      </div>
      <div class="head-count">
        <strong>{{ loading ? '…' : availableCoupons.length }}</strong>
        <span>张可用</span>
      </div>
    </div>

    <p v-if="!loading && expiringCount" class="expire-tip">
      有 {{ expiringCount }} 张券将在 5 天内过期，记得使用
    </p>

    <div v-if="loading" class="state-card">加载中…</div>
    <div v-else-if="loadError" class="state-card">
      <span>{{ loadError }}</span>
      <button type="button" @click="load">重新加载</button>
    </div>

    <template v-else>
      <h2 class="section-title">可使用</h2>
      <div v-if="availableCoupons.length" class="coupon-list">
        <article v-for="coupon in availableCoupons" :key="coupon.code" class="coupon-card">
          <div class="coupon-amount">
            <span class="coupon-yen">¥</span>
            <strong>{{ coupon.amount }}</strong>
          </div>
          <div class="coupon-info">
            <h3 class="coupon-title">{{ coupon.title }}</h3>
            <p class="coupon-rule">满 ¥{{ coupon.threshold }} 可用 · 每单限用一张</p>
            <p class="coupon-expire" :class="{ urgent: isExpiring(coupon) }">
              {{ expireText(coupon) }}
            </p>
          </div>
          <span v-if="isExpiring(coupon)" class="expire-badge">
            {{ daysLeft(coupon) === 0 ? '今天到期' : `${daysLeft(coupon)} 天后到期` }}
          </span>
          <RouterLink v-else to="/menu" class="coupon-action">去点单</RouterLink>
        </article>
      </div>
      <div v-else class="state-card">
        <p>暂无可用优惠券</p>
        <RouterLink to="/menu" class="empty-link">去菜单看看</RouterLink>
      </div>

      <template v-if="expiredCoupons.length">
        <h2 class="section-title used-title">已过期</h2>
        <div class="coupon-list">
          <article
            v-for="coupon in expiredCoupons"
            :key="coupon.code"
            class="coupon-card expired"
          >
            <div class="coupon-amount">
              <span class="coupon-yen">¥</span>
              <strong>{{ coupon.amount }}</strong>
            </div>
            <div class="coupon-info">
              <h3 class="coupon-title">{{ coupon.title }}</h3>
              <p class="coupon-rule">满 ¥{{ coupon.threshold }} 可用</p>
              <p class="coupon-expire">{{ expireText(coupon) }}</p>
            </div>
            <span class="used-stamp">已过期</span>
          </article>
        </div>
      </template>

      <template v-if="usedCoupons.length">
        <h2 class="section-title used-title">已使用</h2>
        <div class="coupon-list">
          <article v-for="coupon in usedCoupons" :key="coupon.code" class="coupon-card used">
            <div class="coupon-amount">
              <span class="coupon-yen">¥</span>
              <strong>{{ coupon.amount }}</strong>
            </div>
            <div class="coupon-info">
              <h3 class="coupon-title">{{ coupon.title }}</h3>
              <p class="coupon-rule">满 ¥{{ coupon.threshold }} 可用</p>
              <p class="coupon-expire">{{ expireText(coupon) }}</p>
            </div>
            <span class="used-stamp">已使用</span>
          </article>
        </div>
      </template>
    </template>
  </section>
</template>

<style scoped>
.coupons-page {
  padding-bottom: 12px;
}

.back-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding-top: 6px;
  color: var(--c-text-sub);
  font-size: 13px;
}

.back-link .icon {
  width: 14px;
  height: 14px;
}

.head-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 12px;
  padding: 18px 16px;
  background: linear-gradient(135deg, var(--c-primary), #2f7a63);
  border-radius: var(--radius-lg);
  color: #fff;
  box-shadow: var(--shadow-card);
}

.head-title {
  font-size: 21px;
  font-weight: 700;
}

.head-sub {
  margin-top: 4px;
  font-size: 11px;
  opacity: 0.82;
}

.head-count {
  flex-shrink: 0;
  text-align: center;
}

.head-count strong {
  display: block;
  font-size: 30px;
  font-weight: 700;
  line-height: 1;
}

.head-count span {
  display: block;
  margin-top: 4px;
  font-size: 10px;
  opacity: 0.82;
}

/* 临期提醒 */
.expire-tip {
  margin-top: 10px;
  padding: 8px 12px;
  border: 1px solid var(--c-accent);
  border-radius: var(--radius-pill);
  color: var(--c-accent);
  font-size: 11px;
  text-align: center;
}

.section-title {
  margin: 16px 2px 8px;
  font-size: 15px;
  font-weight: 700;
}

.section-title.used-title {
  margin-top: 20px;
  color: var(--c-text-sub);
}

.coupon-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.coupon-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-left: 4px solid var(--c-accent);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.coupon-card.used,
.coupon-card.expired {
  border-left-color: var(--c-border);
  opacity: 0.72;
}

.coupon-amount {
  flex-shrink: 0;
  width: 58px;
  color: var(--c-accent);
  text-align: center;
}

.coupon-card.used .coupon-amount,
.coupon-card.expired .coupon-amount {
  color: var(--c-text-sub);
}

.coupon-yen {
  font-size: 13px;
  font-weight: 600;
}

.coupon-amount strong {
  font-size: 30px;
  font-weight: 700;
  line-height: 1;
}

.coupon-info {
  flex: 1;
  min-width: 0;
}

.coupon-title {
  font-size: 14px;
  font-weight: 600;
}

.coupon-rule {
  margin-top: 4px;
  color: var(--c-text-sub);
  font-size: 10px;
}

.coupon-expire {
  margin-top: 3px;
  color: var(--c-text-sub);
  font-size: 10px;
}

.coupon-expire.urgent {
  color: var(--c-accent);
  font-weight: 600;
}

.expire-badge {
  flex-shrink: 0;
  padding: 4px 9px;
  border-radius: var(--radius-pill);
  background-color: var(--c-accent);
  color: #fff;
  font-size: 10px;
  font-weight: 600;
}

.coupon-action {
  flex-shrink: 0;
  padding: 6px 12px;
  border-radius: var(--radius-pill);
  background-color: var(--c-accent);
  color: #fff;
  font-size: 11px;
  font-weight: 600;
}

.used-stamp {
  flex-shrink: 0;
  padding: 4px 9px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  color: var(--c-text-sub);
  font-size: 10px;
}

.state-card {
  margin-top: 12px;
  padding: 20px 14px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  color: var(--c-text-sub);
  font-size: 13px;
  text-align: center;
}

.state-card button {
  margin-left: 8px;
  padding: 4px 10px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: transparent;
  color: var(--c-primary);
  font-size: 11px;
}

.empty-link {
  display: inline-block;
  margin-top: 8px;
  color: var(--c-primary);
  font-size: 12px;
  font-weight: 600;
}
</style>
