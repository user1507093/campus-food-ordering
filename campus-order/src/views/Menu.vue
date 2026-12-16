<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { fetchBusinessHours, fetchCategories, fetchDishes } from '../api'
import DishCard from '../components/DishCard.vue'
import { usePolling } from '../composables/usePolling'
import { photoUrl } from '../utils/icons'

const router = useRouter()

// 分类与菜品（经 API 层获取，页面不直接依赖 mock 数据）
const categories = ref([])
const dishes = ref([])

// 营业状态（营业中 / 休息中）
const hours = ref({ open: true, label: '营业中', message: '' })
let hoursTimer = null

// 当前选中的分类（默认"全部"）
const activeCategory = ref('all')

// 搜索关键词
const searchText = ref('')

// 排序：综合 / 销量 / 价格
const sortMode = ref('default')
const sortOptions = [
  { key: 'default', label: '综合' },
  { key: 'sales', label: '销量' },
  { key: 'price', label: '价格' },
]

// 搜索历史（本地保存最近 8 条）
const HISTORY_KEY = 'campus-search-history'
const history = ref(loadHistory())

function loadHistory() {
  try {
    const raw = localStorage.getItem(HISTORY_KEY)
    return raw ? JSON.parse(raw) : []
  } catch {
    return []
  }
}

function recordSearch() {
  const keyword = searchText.value.trim()
  if (!keyword) return
  history.value = [keyword, ...history.value.filter((item) => item !== keyword)].slice(0, 8)
  try {
    localStorage.setItem(HISTORY_KEY, JSON.stringify(history.value))
  } catch {
    /* 存储不可用时忽略 */
  }
}

function useHistory(keyword) {
  searchText.value = keyword
  recordSearch()
}

function clearHistory() {
  history.value = []
  try {
    localStorage.removeItem(HISTORY_KEY)
  } catch {
    /* 忽略 */
  }
}

// 首屏加载态（显示骨架卡片）
const loading = ref(true)

// 加载失败提示（如后端未启动）
const error = ref('')

// 分类 + 菜名双重筛选
const filteredDishes = computed(() => {
  const keyword = searchText.value.trim()
  return dishes.value.filter((dish) => {
    const matchCategory = activeCategory.value === 'all' || dish.category === activeCategory.value
    const matchKeyword = !keyword || dish.name.includes(keyword)
    return matchCategory && matchKeyword
  })
})

async function loadMenu() {
  loading.value = true
  error.value = ''
  try {
    const [dishList, categoryList] = await Promise.all([
      fetchDishes(sortMode.value),
      fetchCategories(),
    ])
    dishes.value = dishList
    categories.value = categoryList
  } catch {
    error.value = '菜单暂时加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

async function changeSort(key) {
  if (sortMode.value === key) return
  sortMode.value = key
  await loadMenu()
}

// 搜索无结果时推荐的热门菜品
const recommendDishes = computed(() =>
  [...dishes.value]
    .filter((dish) => dish.stock == null || dish.stock > 0)
    .sort((a, b) => (b.sales || 0) - (a.sales || 0))
    .slice(0, 3),
)

/** 切换分类后回到菜品列表开头（吸顶工具条下方 96px） */
function chooseCategory(key) {
  activeCategory.value = key
  const grid = document.querySelector('.dish-grid')
  if (!grid) return
  const delta = grid.getBoundingClientRect().top - 96
  window.scrollBy({ top: delta, behavior: 'smooth' })
  const app = document.getElementById('app')
  if (app) app.scrollBy({ top: delta, behavior: 'smooth' })
}

async function loadHours() {
  try {
    hours.value = await fetchBusinessHours()
  } catch {
    /* 营业状态获取失败时不阻塞菜单展示 */
  }
}

onMounted(() => {
  loadMenu()
  loadHours()
  hoursTimer = setInterval(loadHours, 60000)
})

onBeforeUnmount(() => {
  clearInterval(hoursTimer)
})

/** 静默刷新菜品与分类，商家改库存/上架后无需手动刷新 */
async function refreshMenuSilently() {
  if (loading.value) return
  const sort = sortMode.value
  const [dishList, categoryList] = await Promise.all([
    fetchDishes(sort),
    fetchCategories(),
  ])
  if (sort !== sortMode.value) return
  dishes.value = dishList
  categories.value = categoryList
  error.value = ''
  if (
    activeCategory.value !== 'all' &&
    !categoryList.some((category) => category.key === activeCategory.value)
  ) {
    activeCategory.value = 'all'
  }
}

usePolling(refreshMenuSilently, 12000)
</script>

<template>
  <section class="menu-page">
    <!-- 定位行 -->
    <div class="location">
      <i class="icon icon-pin"></i>
      <span>第一食堂</span>
    </div>

    <!-- 营业状态条 -->
    <div class="biz-bar" :class="{ closed: !hours.open }">
      <span class="biz-chip"><i class="biz-dot"></i>{{ hours.label }}</span>
      <span class="biz-msg">{{ hours.message }}</span>
    </div>

    <!-- 页面标题（末尾橙红小点） -->
    <h1 class="page-title">今日菜单<span class="title-dot">.</span></h1>

    <!-- 搜索菜品 -->
    <div class="search-row">
      <i class="icon icon-search"></i>
      <input
        v-model="searchText"
        class="search-input"
        type="text"
        placeholder="搜索菜品，如 番茄"
        @keyup.enter="recordSearch"
        @blur="recordSearch"
      />
      <button v-if="searchText" class="search-clear" type="button" @click="searchText = ''">
        <i class="icon icon-close"></i>
      </button>
    </div>

    <!-- 搜索历史 -->
    <div v-if="!searchText && history.length" class="history-row">
      <span class="history-label">最近搜索</span>
      <button
        v-for="item in history"
        :key="item"
        class="history-chip"
        type="button"
        @click="useHistory(item)"
      >
        {{ item }}
      </button>
      <button class="history-clear" type="button" @click="clearHistory">清空</button>
    </div>

    <!-- 分类筛选 + 排序（吸顶，长列表滚动时保持可切换） -->
    <div class="sticky-tools">
      <div class="filter-row">
        <div class="tabs">
          <span
            v-for="category in categories"
            :key="category.key"
            class="tab"
            :class="{ active: activeCategory === category.key }"
            @click="chooseCategory(category.key)"
          >
            {{ category.label }}
          </span>
        </div>
        <span v-if="!loading && !error" class="dish-count">{{ filteredDishes.length }} 道菜品</span>
      </div>

      <div class="sort-row">
        <span class="sort-label">排序</span>
        <button
          v-for="option in sortOptions"
          :key="option.key"
          class="sort-chip"
          :class="{ active: sortMode === option.key }"
          type="button"
          @click="changeSort(option.key)"
        >
          {{ option.label }}
        </button>
      </div>
    </div>

    <!-- 菜品网格：加载中显示骨架，完成后显示菜品 -->
    <div v-if="error" class="load-error">
      <p>{{ error }}</p>
      <button class="retry-btn" type="button" @click="loadMenu">重新加载</button>
    </div>
    <div v-else-if="loading" class="dish-grid">
      <div v-for="n in 4" :key="n" class="skeleton-card">
        <div class="skeleton-img"></div>
        <div class="skeleton-body">
          <div class="skeleton-line w70"></div>
          <div class="skeleton-line w50"></div>
        </div>
      </div>
    </div>
    <template v-else>
      <div v-if="filteredDishes.length" class="dish-grid">
        <DishCard v-for="dish in filteredDishes" :key="dish.id" :dish="dish" />
      </div>
      <!-- 搜索 / 分类空态：给出推荐菜品，避免死胡同 -->
      <div v-else class="empty-state">
        <i class="icon icon-search empty-icon"></i>
        <p class="empty-title">
          {{ searchText ? `没有找到「${searchText}」` : '该分类暂无菜品' }}
        </p>
        <p class="empty-tip">换个关键词，或看看大家都在点的</p>
        <div class="empty-recos">
          <button
            v-for="dish in recommendDishes"
            :key="dish.id"
            class="reco-item"
            type="button"
            @click="router.push(`/dish/${dish.id}`)"
          >
            <span class="reco-img">
              <img v-if="dish.photo" :src="photoUrl(dish.photo)" :alt="dish.name" />
              <i v-else class="icon icon-dish"></i>
            </span>
            <span class="reco-name">{{ dish.name }}</span>
            <span class="reco-price">¥{{ dish.price }}</span>
          </button>
        </div>
      </div>
    </template>
  </section>
</template>

<style scoped>
.location {
  display: flex;
  align-items: center;
  gap: 4px;
  padding-top: 4px;
  color: var(--c-text-sub);
  font-size: 13px;
}

.location .icon {
  width: 14px;
  height: 14px;
  color: var(--c-primary);
}

/* 营业状态条 */
.biz-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 6px 0 10px;
  padding: 8px 12px;
  border: 1px solid transparent;
  border-radius: var(--radius-pill);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-size: 12px;
}

.biz-bar.closed {
  border-color: var(--c-accent);
  background-color: var(--c-card);
  color: var(--c-accent);
}

.biz-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-weight: 700;
}

.biz-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background-color: currentColor;
}

.biz-msg {
  color: var(--c-text-sub);
  font-size: 11px;
}

/* 吸顶工具条：长列表滚动时仍可切分类 / 排序 */
.sticky-tools {
  position: sticky;
  top: 0;
  z-index: 20;
  margin: 0 -16px 12px;
  padding: 6px 16px 10px;
  background-color: var(--c-bg);
}

/* 搜索 / 分类空态 */
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 36px 16px 24px;
  text-align: center;
}

.empty-icon {
  width: 40px;
  height: 40px;
  color: var(--c-border);
}

.empty-title {
  margin-top: 10px;
  font-size: 15px;
  font-weight: 600;
}

.empty-tip {
  margin-top: 4px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.empty-recos {
  display: flex;
  gap: 8px;
  width: 100%;
  margin-top: 16px;
}

.reco-item {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 10px 8px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  background-color: var(--c-card);
  cursor: pointer;
}

.reco-img {
  width: 56px;
  height: 56px;
  border-radius: var(--radius-card);
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  background-color: var(--c-bubble);
  color: var(--c-primary);
}

.reco-img img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.reco-img .icon {
  width: 26px;
  height: 26px;
  opacity: 0.5;
}

.reco-name {
  font-size: 12px;
  font-weight: 600;
}

.reco-price {
  color: var(--c-accent);
  font-size: 12px;
  font-weight: 700;
}

.page-title {
  display: flex;
  align-items: baseline;
  margin: 6px 0 14px;
  font-size: 32px;
  font-weight: 700;
  letter-spacing: 1px;
}

.title-dot {
  color: var(--c-accent);
}

/* 搜索框 */
.search-row {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 38px;
  margin-bottom: 12px;
  padding: 0 14px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
}

.search-row .icon-search {
  width: 15px;
  height: 15px;
  color: var(--c-text-sub);
  flex-shrink: 0;
}

.search-input {
  flex: 1;
  min-width: 0;
  border: none;
  outline: none;
  background: transparent;
  font-size: 13px;
  color: var(--c-text);
}

.search-input::placeholder {
  color: var(--c-text-sub);
}

.search-clear {
  display: flex;
  padding: 2px;
  border: none;
  background: none;
  cursor: pointer;
}

.search-clear .icon {
  width: 12px;
  height: 12px;
  color: var(--c-text-sub);
}

/* 搜索历史 */
.history-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin: -4px 0 12px;
}

.history-label {
  color: var(--c-text-sub);
  font-size: 11px;
}

.history-chip {
  padding: 3px 10px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-pill-bg);
  color: var(--c-text);
  font-size: 11px;
  cursor: pointer;
}

.history-clear {
  margin-left: auto;
  border: none;
  background: none;
  color: var(--c-text-sub);
  font-size: 11px;
  cursor: pointer;
}

/* 排序 */
.sort-row {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 12px;
}

.sort-label {
  margin-right: 2px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.sort-chip {
  padding: 3px 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-pill-bg);
  color: var(--c-text-sub);
  font-size: 11px;
  cursor: pointer;
}

.sort-chip.active {
  border-color: var(--c-primary);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-weight: 600;
}

/* 骨架屏 */
.skeleton-card {
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  overflow: hidden;
}

.skeleton-img {
  aspect-ratio: 1;
  background-color: var(--c-border);
  opacity: 0.5;
}

.skeleton-body {
  padding: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.skeleton-line {
  height: 10px;
  border-radius: 5px;
  background-color: var(--c-border);
  opacity: 0.5;
}

.skeleton-line.w70 {
  width: 70%;
}

.skeleton-line.w50 {
  width: 50%;
}

.load-error {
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

.filter-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 14px;
}

.tabs {
  display: flex;
  gap: 8px;
  font-size: 14px;
}

.tab {
  padding: 6px 14px;
  background-color: var(--c-pill-bg);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  cursor: pointer;
  white-space: nowrap;
}

.tab.active {
  background-color: var(--c-primary);
  border-color: var(--c-primary);
  color: var(--c-primary-text);
}

.dish-count {
  flex-shrink: 0;
  color: var(--c-text-sub);
  font-size: 12px;
}

.dish-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
}
</style>
