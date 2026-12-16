<script setup>
import { computed } from 'vue'
import { formatTime, statusText } from '../utils/order'

const props = defineProps({
  stats: { type: Object, required: true },
  error: { type: String, default: '' },
  categories: { type: Array, default: () => [] },
})

defineEmits(['retry', 'go-refunds', 'go-dishes'])

const val = (value) => (props.error ? '—' : value)
const money = (value) => (props.error ? '—' : `¥${value}`)

const kpis = computed(() => [
  { label: '今日订单', value: val(props.stats.todayOrders), sub: `共 ${val(props.stats.dishCount)} 道菜` },
  { label: '今日营业额', value: money(props.stats.todayRevenue), sub: '不含已取消', accent: true },
  { label: '待处理订单', value: val(props.stats.pendingOrders), sub: '待接单 / 制作 / 出餐' },
  { label: '待退款', value: val(props.stats.pendingRefunds || 0), sub: '顾客退款申请', warn: (props.stats.pendingRefunds || 0) > 0 },
  { label: '在售菜品', value: val(props.stats.onSaleDishes), sub: '有库存且已上架' },
  { label: '今日完成', value: val(props.stats.todayCompleted), sub: '已完成订单' },
  { label: '今日取消', value: val(props.stats.todayCancelled), sub: '已取消订单' },
  { label: '客单价', value: money(props.stats.avgOrderValue), sub: '已支付订单均值', accent: true },
])

const trendMax = computed(() =>
  Math.max(1, ...(props.stats.trend || []).map((item) => Number(item.revenue) || 0)),
)

const trendBars = computed(() =>
  (props.stats.trend || []).map((item) => ({
    ...item,
    height: item.revenue > 0 ? Math.max(8, Math.round((item.revenue / trendMax.value) * 100)) : 2,
  })),
)

const statusMeta = [
  { key: 'PENDING_PAYMENT', label: '待支付', color: '#d9a441' },
  { key: 'CREATED', label: '待接单', color: '#2f6f5e' },
  { key: 'PREPARING', label: '制作中', color: '#5b8def' },
  { key: 'READY', label: '待取餐', color: '#e07a3f' },
  { key: 'COMPLETED', label: '已完成', color: '#8aa79c' },
  { key: 'CANCELLED', label: '已取消', color: '#c3beb2' },
]

const statusItems = computed(() => {
  const counts = props.stats.statusCounts || {}
  const total = statusMeta.reduce((sum, item) => sum + (counts[item.key] || 0), 0)
  return statusMeta.map((item) => {
    const count = counts[item.key] || 0
    return { ...item, count, percent: total ? (count / total) * 100 : 0 }
  })
})

const statusTotal = computed(() =>
  statusItems.value.reduce((sum, item) => sum + item.count, 0),
)

const topMax = computed(() =>
  Math.max(1, ...(props.stats.topDishes || []).map((item) => item.count || 0)),
)

const categoryMax = computed(() =>
  Math.max(1, ...(props.stats.categorySales || []).map((item) => item.count || 0)),
)

const categoryLabel = (key) =>
  props.categories.find((item) => item.categoryKey === key)?.label || '其他'

const hourMax = computed(() =>
  Math.max(1, ...(props.stats.hourlyOrders || []).map((item) => item.count || 0)),
)

const hasAlerts = computed(
  () => (props.stats.pendingRefunds || 0) > 0 || (props.stats.lowStock || []).length > 0,
)

const isEmptyToday = computed(
  () => !props.error && (props.stats.todayOrders || 0) === 0 && statusTotal.value === 0,
)
</script>

<template>
  <div class="dashboard">
    <div v-if="error" class="dash-error">
      <span>{{ error }}</span>
      <button type="button" @click="$emit('retry')">重试</button>
    </div>

    <div class="kpi-grid">
      <div v-for="item in kpis" :key="item.label" class="kpi-card" :class="{ warn: item.warn }">
        <span class="kpi-label">{{ item.label }}</span>
        <strong class="kpi-value" :class="{ accent: item.accent, warn: item.warn }">
          {{ item.value }}
        </strong>
        <span class="kpi-sub">{{ item.sub }}</span>
      </div>
    </div>

    <div v-if="hasAlerts" class="alert-card">
      <div class="alert-head">
        <strong>待处理提醒</strong>
        <span>{{ (stats.pendingRefunds || 0) + (stats.lowStock || []).length }} 项</span>
      </div>
      <p v-if="stats.pendingRefunds" class="alert-line">
        有 {{ stats.pendingRefunds }} 笔退款申请等待处理
        <button type="button" @click="$emit('go-refunds')">去处理</button>
      </p>
      <p v-if="stats.lowStock?.length" class="alert-line">
        库存不足：
        <span v-for="item in stats.lowStock" :key="item.id" class="low-item">
          {{ item.name }}（{{ item.stock }}）
        </span>
        <button type="button" @click="$emit('go-dishes')">去补货</button>
      </p>
    </div>

    <!-- 近 7 日营业额 -->
    <section class="chart-card">
      <header class="chart-head">
        <h3>近 7 日营业额</h3>
        <span>单位：元</span>
      </header>
      <div class="trend-chart">
        <div v-for="item in trendBars" :key="item.date" class="trend-col">
          <span class="trend-value">{{ item.revenue > 0 ? `¥${item.revenue}` : '' }}</span>
          <div class="trend-track">
            <div class="trend-bar" :style="{ height: item.height + '%' }"></div>
          </div>
          <span class="trend-label">{{ item.label }}</span>
        </div>
      </div>
    </section>

    <!-- 订单状态 -->
    <section class="chart-card">
      <header class="chart-head">
        <h3>今日订单状态</h3>
        <span>共 {{ statusTotal }} 单</span>
      </header>
      <div v-if="statusTotal" class="stack-bar">
        <span
          v-for="item in statusItems"
          :key="item.key"
          class="stack-seg"
          :style="{ width: item.percent + '%', backgroundColor: item.color }"
          :title="`${item.label} ${item.count} 单`"
        ></span>
      </div>
      <p v-else class="chart-empty">今天还没有订单</p>
      <div class="legend">
        <span v-for="item in statusItems" :key="item.key" class="legend-item">
          <i :style="{ backgroundColor: item.color }"></i>
          {{ item.label }} {{ item.count }}
        </span>
      </div>
    </section>

    <!-- 热销 Top5 -->
    <section class="chart-card">
      <header class="chart-head">
        <h3>今日热销 Top5</h3>
        <span>按份数</span>
      </header>
      <div v-if="stats.topDishes?.length" class="hbar-list">
        <div v-for="item in stats.topDishes" :key="item.name" class="hbar-row">
          <span class="hbar-name">{{ item.name }}</span>
          <span class="hbar-track">
            <span
              class="hbar-fill"
              :style="{ width: Math.max(6, (item.count / topMax) * 100) + '%' }"
            ></span>
          </span>
          <strong class="hbar-value">{{ item.count }}</strong>
        </div>
      </div>
      <p v-else class="chart-empty">还没有销售数据</p>
    </section>

    <!-- 分类销量 -->
    <section class="chart-card">
      <header class="chart-head">
        <h3>分类销量占比</h3>
        <span>今日</span>
      </header>
      <div v-if="stats.categorySales?.length" class="hbar-list">
        <div v-for="item in stats.categorySales" :key="item.category" class="hbar-row">
          <span class="hbar-name">{{ categoryLabel(item.category) }}</span>
          <span class="hbar-track">
            <span
              class="hbar-fill category"
              :style="{ width: Math.max(6, (item.count / categoryMax) * 100) + '%' }"
            ></span>
          </span>
          <strong class="hbar-value">{{ item.count }}</strong>
        </div>
      </div>
      <p v-else class="chart-empty">今天还没有销量</p>
    </section>

    <!-- 时段分布 -->
    <section class="chart-card">
      <header class="chart-head">
        <h3>今日下单时段</h3>
        <span>08:00 - 21:00</span>
      </header>
      <div class="hour-chart">
        <div v-for="(item, index) in stats.hourlyOrders || []" :key="item.hour" class="hour-col">
          <span class="hour-count">{{ item.count || '' }}</span>
          <div class="hour-track">
            <div
              class="hour-bar"
              :style="{ height: Math.max(3, (item.count / hourMax) * 100) + '%' }"
            ></div>
          </div>
          <span class="hour-label">{{ index % 2 === 0 ? item.hour.slice(0, 2) : '' }}</span>
        </div>
      </div>
    </section>

    <!-- 最近订单 -->
    <section class="chart-card">
      <header class="chart-head">
        <h3>最近订单</h3>
        <span>最新 5 笔</span>
      </header>
      <div v-if="stats.recentOrders?.length" class="recent-list">
        <div v-for="item in stats.recentOrders" :key="item.id" class="recent-row">
          <div class="recent-main">
            <span class="recent-no">{{ item.orderNo || '#' + item.id }}</span>
            <span class="recent-time">{{ formatTime(item.createdAt) }}</span>
          </div>
          <span class="recent-status">{{ statusText(item.status, item.pickupType) }}</span>
          <strong class="recent-price">¥{{ item.totalPrice }}</strong>
        </div>
      </div>
      <p v-else class="chart-empty">今天还没有订单</p>
    </section>

    <p v-if="isEmptyToday" class="dash-tip">今天还没有顾客下单，图表会在有新订单后自动更新。</p>
  </div>
</template>

<style scoped>
.dashboard {
  margin-top: 14px;
}

.dash-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
  padding: 9px 12px;
  border: 1px solid var(--c-border);
  border-radius: 8px;
  background-color: var(--c-card);
  color: var(--c-accent);
  font-size: 12px;
}

.dash-error button {
  padding: 4px 10px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-primary);
  font-size: 11px;
  cursor: pointer;
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
}

.kpi-card {
  padding: 12px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.kpi-card.warn {
  border-color: var(--c-accent);
}

.kpi-label {
  color: var(--c-text-sub);
  font-size: 12px;
}

.kpi-value {
  display: block;
  margin-top: 4px;
  font-size: 24px;
  font-weight: 700;
}

.kpi-value.accent {
  color: var(--c-accent);
}

.kpi-value.warn {
  color: var(--c-accent);
}

.kpi-sub {
  display: block;
  margin-top: 2px;
  color: var(--c-text-sub);
  font-size: 10px;
}

.alert-card {
  margin-top: 10px;
  padding: 12px 14px;
  border: 1px solid var(--c-accent);
  border-radius: var(--radius-card);
  background-color: var(--c-card);
  box-shadow: var(--shadow-card);
}

.alert-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  font-size: 13px;
}

.alert-head span {
  color: var(--c-accent);
  font-size: 11px;
}

.alert-line {
  margin-top: 7px;
  color: var(--c-text);
  font-size: 12px;
  line-height: 1.6;
}

.alert-line button {
  margin-left: 6px;
  padding: 2px 8px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: transparent;
  color: var(--c-primary);
  font-size: 10px;
  cursor: pointer;
}

.low-item {
  margin-right: 4px;
  color: var(--c-text-sub);
}

.chart-card {
  margin-top: 10px;
  padding: 12px 14px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.chart-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 10px;
}

.chart-head h3 {
  font-size: 14px;
  font-weight: 700;
}

.chart-head span {
  color: var(--c-text-sub);
  font-size: 10px;
}

.trend-chart {
  display: flex;
  align-items: flex-end;
  gap: 4px;
  height: 120px;
}

.trend-col {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  height: 100%;
}

.trend-value {
  height: 14px;
  color: var(--c-text-sub);
  font-size: 9px;
  line-height: 14px;
  white-space: nowrap;
}

.trend-track {
  flex: 1;
  width: 100%;
  display: flex;
  align-items: flex-end;
  justify-content: center;
}

.trend-bar {
  width: 60%;
  min-height: 2px;
  border-radius: 4px 4px 0 0;
  background: linear-gradient(180deg, var(--c-primary), #7fb3a2);
  transition: height 0.3s ease;
}

.trend-label {
  margin-top: 4px;
  color: var(--c-text-sub);
  font-size: 9px;
}

.stack-bar {
  display: flex;
  height: 14px;
  overflow: hidden;
  border-radius: var(--radius-pill);
  background-color: var(--c-row-bg);
}

.stack-seg {
  height: 100%;
  transition: width 0.3s ease;
}

.legend {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 12px;
  margin-top: 10px;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--c-text-sub);
  font-size: 10px;
}

.legend-item i {
  width: 8px;
  height: 8px;
  border-radius: 2px;
}

.chart-empty {
  padding: 14px 0;
  color: var(--c-text-sub);
  font-size: 12px;
  text-align: center;
}

.hbar-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.hbar-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.hbar-name {
  width: 88px;
  flex-shrink: 0;
  overflow: hidden;
  color: var(--c-text);
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.hbar-track {
  flex: 1;
  height: 10px;
  overflow: hidden;
  border-radius: var(--radius-pill);
  background-color: var(--c-row-bg);
}

.hbar-fill {
  display: block;
  height: 100%;
  border-radius: var(--radius-pill);
  background: linear-gradient(90deg, var(--c-primary), #8fc0b0);
}

.hbar-fill.category {
  background: linear-gradient(90deg, var(--c-accent), #f0b27a);
}

.hbar-value {
  width: 24px;
  text-align: right;
  color: var(--c-text-sub);
  font-size: 11px;
}

.hour-chart {
  display: flex;
  align-items: flex-end;
  gap: 2px;
  height: 96px;
}

.hour-col {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  height: 100%;
}

.hour-count {
  height: 12px;
  color: var(--c-text-sub);
  font-size: 8px;
  line-height: 12px;
}

.hour-track {
  flex: 1;
  width: 100%;
  display: flex;
  align-items: flex-end;
  justify-content: center;
}

.hour-bar {
  width: 70%;
  min-height: 2px;
  border-radius: 2px 2px 0 0;
  background-color: #9fc3b6;
  transition: height 0.3s ease;
}

.hour-label {
  height: 12px;
  margin-top: 3px;
  color: var(--c-text-sub);
  font-size: 8px;
}

.recent-list {
  display: flex;
  flex-direction: column;
}

.recent-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 0;
  border-bottom: 1px dashed var(--c-border);
}

.recent-row:last-child {
  border-bottom: none;
}

.recent-main {
  flex: 1;
  min-width: 0;
}

.recent-no {
  display: block;
  overflow: hidden;
  color: var(--c-text);
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.recent-time {
  display: block;
  margin-top: 1px;
  color: var(--c-text-sub);
  font-size: 9px;
}

.recent-status {
  flex-shrink: 0;
  color: var(--c-primary);
  font-size: 10px;
}

.recent-price {
  flex-shrink: 0;
  color: var(--c-accent);
  font-size: 12px;
}

.dash-tip {
  margin-top: 10px;
  color: var(--c-text-sub);
  font-size: 11px;
  text-align: center;
}
</style>
