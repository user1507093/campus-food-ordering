<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { addFavorite, fetchDish, fetchDishReviews, fetchFavoriteIds, removeFavorite } from '../api'
import { useAuthStore } from '../stores/auth'
import { useCartStore } from '../stores/cart'
import Stepper from '../components/Stepper.vue'
import { usePolling } from '../composables/usePolling'
import { iconUrl, photoUrl } from '../utils/icons'
import {
  DEFAULT_SPECS,
  defaultSelection,
  isSupplyNow,
  parseSpecs,
  specDelta,
  specKeyOf,
  specTextOf,
  supplyText,
} from '../utils/spec'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const cart = useCartStore()

const dish = ref(null)
const error = ref('')
const heroError = ref(false)
const quantity = ref(1)
const favorited = ref(false)
const favoriteLoading = ref(false)
const ratingSummary = ref({ average: 0, count: 0, tags: [], reviews: [] })
const reviewsLoaded = ref(false)

// 评价标签聚合（后端按出现次数排序，count 为 0 的不展示）
const reviewTags = computed(() => (ratingSummary.value.tags || []).filter((item) => item.count > 0))

// 规格
const specs = ref(DEFAULT_SPECS)
const selection = ref({ size: '', spice: '', extra: '' })

// 库存：null 视为不限量（兼容历史数据），<=0 视为售罄
const stock = computed(() => (dish.value?.stock == null ? null : dish.value.stock))
const soldOut = computed(() => stock.value !== null && stock.value <= 0)
const lowStock = computed(() => !soldOut.value && stock.value !== null && stock.value <= 5)
const supplyOk = computed(() => isSupplyNow(dish.value))
const supplyTip = computed(() => supplyText(dish.value))
const limit = computed(() => dish.value?.limitPerOrder ?? null)

// 选中规格后的单价
const unitPrice = computed(
  () => (dish.value?.price || 0) + specDelta(selection.value, specs.value),
)

const maxQuantity = computed(() => {
  let cap = Number.POSITIVE_INFINITY
  if (stock.value !== null) cap = Math.min(cap, stock.value)
  if (limit.value !== null) cap = Math.min(cap, limit.value)
  return cap
})

// 加购份数不能超过库存/限购
function increase() {
  if (quantity.value < maxQuantity.value) quantity.value += 1
}

function addToCart() {
  if (!dish.value || soldOut.value || !supplyOk.value) return
  cart.add(dish.value, quantity.value, false, {
    key: specKeyOf(selection.value),
    text: specTextOf(selection.value, specs.value),
    price: unitPrice.value,
  })
}

async function toggleFavorite() {
  if (!auth.isLoggedIn) {
    cart.showToast('请先登录')
    router.push({ path: '/login', query: { redirect: route.fullPath } })
    return
  }
  if (!dish.value || favoriteLoading.value) return
  favoriteLoading.value = true
  try {
    if (favorited.value) {
      await removeFavorite(dish.value.id)
      favorited.value = false
      cart.showToast('已取消收藏')
    } else {
      await addFavorite(dish.value.id)
      favorited.value = true
      cart.showToast('已收藏')
    }
  } catch (err) {
    cart.showToast(err.message || '操作失败')
  } finally {
    favoriteLoading.value = false
  }
}

/** 评价时间只展示到天：YYYY-MM-DD */
function reviewDate(value) {
  if (!value) return ''
  return String(value).replace('T', ' ').slice(0, 10)
}

// 图片加载失败时回退为图标
watch(
  () => dish.value?.photo,
  () => {
    heroError.value = false
  },
)

onMounted(async () => {
  try {
    dish.value = await fetchDish(route.params.id)
    specs.value = parseSpecs(dish.value)
    selection.value = defaultSelection(specs.value)
    try {
      ratingSummary.value = await fetchDishReviews(dish.value.id)
    } catch {
      ratingSummary.value = { average: 0, count: 0, tags: [], reviews: [] }
    } finally {
      reviewsLoaded.value = true
    }
    if (auth.isLoggedIn) {
      try {
        const ids = await fetchFavoriteIds()
        favorited.value = ids.includes(Number(route.params.id))
      } catch {
        favorited.value = false
      }
    }
  } catch {
    error.value = '菜品加载失败，请返回菜单重试'
  }
})

/** 静默刷新库存/规格/评分：商家改库存或规格后无需刷新页面 */
async function refreshDishSilently() {
  if (!dish.value) return
  let fresh
  try {
    fresh = await fetchDish(route.params.id)
  } catch (err) {
    if (err.status === 404) {
      dish.value = null
      error.value = '菜品已下架'
    }
    return
  }

  const nextSpecs = parseSpecs(fresh)
  const current = selection.value
  const stillValid =
    nextSpecs.sizes.some((item) => item.name === current.size) &&
    nextSpecs.spices.some((item) => item.name === current.spice) &&
    nextSpecs.extras.some((item) => item.name === current.extra)

  dish.value = fresh
  specs.value = nextSpecs
  if (!stillValid) {
    selection.value = defaultSelection(nextSpecs)
  }
  if (quantity.value > maxQuantity.value) {
    quantity.value = Math.max(1, maxQuantity.value)
  }
  try {
    ratingSummary.value = await fetchDishReviews(fresh.id)
  } catch {
    /* 评分刷新失败不影响主流程 */
  }
}

usePolling(refreshDishSilently, 12000)
</script>

<template>
  <section class="dish-page">
    <RouterLink to="/menu" class="back-link">
      <i class="icon icon-back"></i>
      <span>返回菜单</span>
    </RouterLink>

    <p v-if="error" class="load-error">{{ error }}</p>

    <template v-else-if="dish">
      <div class="hero">
        <img
          v-if="dish.photo && !heroError"
          class="hero-photo"
          :src="photoUrl(dish.photo)"
          :alt="dish.name"
          @error="heroError = true"
        />
        <i v-else class="hero-icon" :style="{ '--icon': iconUrl(dish.image) }"></i>
      </div>

      <h1 class="name">{{ dish.name }}</h1>
      <p class="desc">{{ dish.desc }}</p>

      <div class="meta-row">
        <span class="meta-tag">第一食堂</span>
        <span class="meta-tag">现点现做</span>
        <span v-if="soldOut" class="meta-tag soldout">已售罄</span>
        <span v-else-if="lowStock" class="meta-tag low">仅剩 {{ stock }} 份</span>
        <span v-if="supplyTip" class="meta-tag" :class="{ low: !supplyOk }">
          供应 {{ supplyTip }}
        </span>
        <span v-if="limit" class="meta-tag">每单限购 {{ limit }} 份</span>
        <button
          class="fav-btn"
          :class="{ active: favorited }"
          type="button"
          :disabled="favoriteLoading"
          @click="toggleFavorite"
        >
          {{ favorited ? '★ 已收藏' : '☆ 收藏' }}
        </button>
      </div>

      <!-- 评价摘要 -->
      <div v-if="ratingSummary.count" class="rating-summary">
        <span class="rating-score">★ {{ ratingSummary.average }}</span>
        <span class="rating-count">{{ ratingSummary.count }} 条评价</span>
      </div>
      <!-- 评价标签聚合 -->
      <div v-if="reviewTags.length" class="review-tags">
        <span v-for="tag in reviewTags" :key="tag.tag" class="review-tag">
          {{ tag.tag }} {{ tag.count }}
        </span>
      </div>
      <div v-if="ratingSummary.reviews.length" class="review-list">
        <div
          v-for="(item, index) in ratingSummary.reviews.slice(0, 2)"
          :key="index"
          class="review-item"
        >
          <div class="review-head">
            <span class="review-nick">{{ item.nickname }}</span>
            <span class="review-stars">{{ '★'.repeat(item.rating) }}</span>
            <span class="review-date">{{ reviewDate(item.createdAt) }}</span>
          </div>
          <p class="review-text">{{ item.comment || '味道不错' }}</p>
          <div v-if="item.tags && item.tags.length" class="review-item-tags">
            <span v-for="tag in item.tags" :key="tag" class="review-item-tag">{{ tag }}</span>
          </div>
        </div>
      </div>
      <p v-else-if="reviewsLoaded" class="review-empty">还没有评价，下单后可以来评价</p>

      <!-- 规格选择 -->
      <div
        v-if="specs.sizes.length > 1 || specs.spices.length > 1 || specs.extras.length > 1"
        class="spec-card"
      >
        <div v-if="specs.sizes.length > 1" class="spec-group">
          <span class="spec-label">份量</span>
          <div class="spec-options">
            <button
              v-for="option in specs.sizes"
              :key="option.name"
              class="spec-btn"
              :class="{ active: selection.size === option.name }"
              type="button"
              @click="selection.size = option.name"
            >
              {{ option.name }}<em v-if="option.delta"> +¥{{ option.delta }}</em>
            </button>
          </div>
        </div>
        <div v-if="specs.spices.length > 1" class="spec-group">
          <span class="spec-label">辣度</span>
          <div class="spec-options">
            <button
              v-for="option in specs.spices"
              :key="option.name"
              class="spec-btn"
              :class="{ active: selection.spice === option.name }"
              type="button"
              @click="selection.spice = option.name"
            >
              {{ option.name }}
            </button>
          </div>
        </div>
        <div v-if="specs.extras.length > 1" class="spec-group">
          <span class="spec-label">加料</span>
          <div class="spec-options">
            <button
              v-for="option in specs.extras"
              :key="option.name"
              class="spec-btn"
              :class="{ active: selection.extra === option.name }"
              type="button"
              @click="selection.extra = option.name"
            >
              {{ option.name }}<em v-if="option.delta"> +¥{{ option.delta }}</em>
            </button>
          </div>
        </div>
      </div>
    </template>

    <p v-else class="loading">加载中…</p>

    <!-- 底部操作条（固定在 TabBar 上方） -->
    <div v-if="dish" class="action-bar">
      <span class="price"><em>¥</em>{{ unitPrice }}</span>
      <div class="action-right">
        <Stepper
          v-if="!soldOut && supplyOk"
          :count="quantity"
          @increase="increase"
          @decrease="quantity = Math.max(1, quantity - 1)"
        />
        <button
          class="cart-btn"
          type="button"
          :disabled="soldOut || !supplyOk"
          @click="addToCart"
        >
          {{ soldOut ? '已售罄' : !supplyOk ? '非供应时段' : '加入购物车' }}
        </button>
      </div>
    </div>
  </section>
</template>

<style scoped>
.dish-page {
  padding-bottom: 150px;
}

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

.hero {
  aspect-ratio: 1;
  margin-top: 12px;
  border-radius: var(--radius-lg);
  overflow: hidden;
  background-color: var(--c-bubble);
  display: flex;
  align-items: center;
  justify-content: center;
}

.hero-photo {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.hero-icon {
  width: 45%;
  height: 45%;
  background-color: var(--c-primary);
  opacity: 0.35;
  -webkit-mask: var(--icon) center / contain no-repeat;
  mask: var(--icon) center / contain no-repeat;
}

.name {
  margin-top: 16px;
  font-size: 26px;
  font-weight: 700;
}

.desc {
  margin-top: 6px;
  color: var(--c-text-sub);
  font-size: 13px;
  line-height: 1.6;
}

.meta-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.fav-btn {
  margin-left: auto;
  padding: 4px 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-text-sub);
  font-size: 12px;
  cursor: pointer;
}

.fav-btn.active {
  border-color: var(--c-focus);
  background-color: var(--c-focus);
  color: #fff;
}

.fav-btn:disabled {
  opacity: 0.6;
}

/* 规格选择 */
.spec-card {
  margin-top: 12px;
  padding: 14px;
  background-color: var(--c-card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
}

.spec-group {
  display: flex;
  gap: 10px;
  margin-bottom: 10px;
}

.spec-group:last-child {
  margin-bottom: 0;
}

.spec-label {
  width: 36px;
  flex-shrink: 0;
  color: var(--c-text-sub);
  font-size: 12px;
  line-height: 28px;
}

.spec-options {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.spec-btn {
  padding: 5px 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-pill-bg);
  color: var(--c-text);
  font-size: 12px;
  cursor: pointer;
}

.spec-btn.active {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-weight: 600;
}

.spec-btn em {
  font-style: normal;
  color: var(--c-accent);
  font-size: 10px;
}

/* 评价摘要 */
.rating-summary {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
}

.rating-score {
  color: var(--c-focus);
  font-size: 16px;
  font-weight: 700;
}

.rating-count {
  color: var(--c-text-sub);
  font-size: 12px;
}

.review-list {
  margin-top: 8px;
  padding: 10px 12px;
  background-color: var(--c-card);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.review-item {
  padding: 4px 0;
  border-bottom: 1px dashed var(--c-border);
}

.review-item:last-child {
  border-bottom: none;
}

.review-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.review-nick {
  color: var(--c-text-sub);
  font-size: 11px;
}

.review-stars {
  color: var(--c-focus);
  font-size: 11px;
}

.review-date {
  margin-left: auto;
  color: var(--c-text-sub);
  font-size: 11px;
}

/* 评价标签聚合 */
.review-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 10px;
}

.review-tag {
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-size: 11px;
}

.review-item-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 6px;
}

.review-item-tag {
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  background-color: var(--c-bubble);
  color: var(--c-text-sub);
  font-size: 10px;
}

.review-empty {
  margin-bottom: 12px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.review-text {
  margin-top: 2px;
  color: var(--c-text);
  font-size: 12px;
  line-height: 1.5;
}

.meta-tag {
  padding: 4px 10px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-pill-bg);
  color: var(--c-text-sub);
  font-size: 12px;
}

.meta-tag.low {
  border-color: var(--c-accent);
  color: var(--c-accent);
}

.meta-tag.soldout {
  border-color: var(--c-border);
  background-color: var(--c-row-bg);
  color: var(--c-text-sub);
  font-weight: 600;
}

.loading,
.load-error {
  padding: 24px 0;
  text-align: center;
  color: var(--c-text-sub);
  font-size: 13px;
}

.action-bar {
  position: fixed;
  bottom: var(--tabbar-h);
  left: 50%;
  transform: translateX(-50%);
  width: 100%;
  max-width: 480px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 16px;
  background-color: var(--c-card);
  border-top: 1px solid var(--c-border);
  z-index: 40;
}

.price {
  color: var(--c-accent);
  font-size: 26px;
  font-weight: 700;
}

.price em {
  font-style: normal;
  font-size: 14px;
  margin-right: 2px;
}

.action-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.cart-btn {
  padding: 10px 20px;
  border: none;
  border-radius: var(--radius-pill);
  background-color: var(--c-primary);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
}

.cart-btn:disabled {
  background-color: var(--c-border);
  color: var(--c-text-sub);
  cursor: not-allowed;
}
</style>
