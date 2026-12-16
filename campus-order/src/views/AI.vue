<script setup>
import { nextTick, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { askAssistant, askAssistantStream } from '../api'
import ChatDishCard from '../components/ChatDishCard.vue'
import { useCartStore } from '../stores/cart'

let msgId = 0

// 对话消息：{ id, role, text, dish?, order?, streaming? }
const messages = ref([
  {
    id: ++msgId,
    role: 'assistant',
    text: '今天想吃点什么？告诉我菜名、预算或忌口，我帮你推荐。',
  },
])

const input = ref('')
const chatRef = ref(null)
const router = useRouter()
const cart = useCartStore()

/** 推荐问题（点击直接发送） */
const quickQuestions = [
  '预算 20 元吃什么？',
  '来一份 20 元套餐',
  '不吃辣有什么推荐？',
  '帮我点一份鱼香茄子饭',
  '我的订单到哪了？',
]

/** 距离底部小于该值视为"在底部"，内容增高时自动跟随 */
const NEAR_BOTTOM = 200

function isNearBottom() {
  const gap = document.documentElement.scrollHeight - window.scrollY - window.innerHeight
  return gap < NEAR_BOTTOM
}

/**
 * 滚动到底部
 * @param {boolean} force 发送/收到消息时瞬时置底；流式输出时仅在接近底部时跟随
 */
async function scrollToBottom(force = false) {
  await nextTick()
  if (!force && !isNearBottom()) return
  window.scrollTo({
    top: document.documentElement.scrollHeight,
    behavior: force ? 'auto' : 'smooth',
  })
}

// 监听对话区高度变化（新消息、菜品图加载完成），自动贴底
let resizeObserver = null
onMounted(() => {
  resizeObserver = new ResizeObserver(() => scrollToBottom())
  if (chatRef.value) resizeObserver.observe(chatRef.value)
})
onUnmounted(() => resizeObserver?.disconnect())

/** 最近 8 条有效对话作为多轮上下文 */
function buildHistory() {
  return messages.value
    .filter((msg) => msg.text && !msg.streaming)
    .slice(-8)
    .map((msg) => ({ role: msg.role, content: msg.text }))
}

async function send(text) {
  const content = (text ?? input.value).trim()
  if (!content) return

  const history = buildHistory()
  messages.value.push({ id: ++msgId, role: 'user', text: content })
  // 必须是响应式对象，流式追加文本才能触发界面更新
  const reply = reactive({ id: ++msgId, role: 'assistant', text: '', streaming: true })
  messages.value.push(reply)
  input.value = ''
  scrollToBottom(true)

  try {
    const meta = await askAssistantStream(content, history, (delta) => {
      reply.text += delta
      scrollToBottom()
    })
    reply.streaming = false
    if (meta?.dishes?.length) reply.dishes = meta.dishes
    else if (meta?.dish) reply.dishes = [meta.dish]
    if (meta?.order) reply.order = meta.order
    if (!reply.text) reply.text = '我暂时没有想好，换个说法再试试？'
  } catch {
    // 流式失败回退普通请求
    const fallback = await askAssistant(content, history)
    reply.streaming = false
    reply.text = fallback.text || 'AI 暂时联系不上，请稍后再试。'
    if (fallback.dishes?.length) reply.dishes = fallback.dishes
    else if (fallback.dish) reply.dishes = [fallback.dish]
    if (fallback.order) reply.order = fallback.order
  }
  scrollToBottom(true)
}

/** 下单草稿统一成数组：兼容单品与套餐 */
function orderItems(order) {
  if (order?.items?.length) return order.items
  return order?.dish
    ? [{ dish: order.dish, count: order.count || 1, specKey: order.specKey }]
    : []
}

function orderTotal(order) {
  return orderItems(order).reduce((sum, item) => sum + item.dish.price * item.count, 0)
}

/** AI 下单确认：单品或套餐整组加入购物车后进入购物车确认支付 */
function confirmOrder(order) {
  const items = orderItems(order)
  if (!items.length) return
  let added = 0
  for (const item of items) {
    added += cart.add(item.dish, item.count || 1, true, {
      key: item.specKey || 'default',
      text: '',
      price: item.dish.price,
    })
  }
  if (added > 0) {
    cart.showToast(
      items.length > 1
        ? `套餐已加入 ${added} 份，请确认下单并支付`
        : '已加入购物车，请确认下单并支付',
    )
    router.push('/cart')
    return
  }
  cart.showToast('暂时无法加入购物车，请稍后重试')
}
</script>

<template>
  <section class="ai-page">
    <!-- AI 横幅 -->
    <div class="ai-banner">
      <span class="banner-logo"><i class="icon icon-logo"></i></span>
      <div class="banner-text">
        <h2 class="banner-title">AI 点餐助手</h2>
        <p class="banner-sub"><span class="status-dot"></span>在线，随时帮你点餐</p>
      </div>
      <i class="icon icon-sparkle banner-sparkle"></i>
    </div>

    <!-- 对话区 -->
    <div ref="chatRef" class="chat">
      <div class="assistant-label">
        <i class="icon icon-chef"></i>
        <span>点餐助手</span>
      </div>

      <div v-for="msg in messages" :key="msg.id" class="msg-row" :class="msg.role">
        <p class="bubble" :class="msg.role">
          <template v-if="msg.text">{{ msg.text }}</template>
          <span v-else class="thinking">正在输入…</span>
          <span v-if="msg.streaming && msg.text" class="cursor">▍</span>
        </p>
        <div v-if="!msg.order && (msg.dishes?.length || msg.dish)" class="msg-dishes">
          <p v-if="(msg.dishes?.length || 1) > 1" class="msg-dishes-title">
            为你挑了 {{ msg.dishes.length }} 款，点「加入购物车」即可
          </p>
          <ChatDishCard
            v-for="dish in msg.dishes?.length ? msg.dishes : [msg.dish]"
            :key="dish.id"
            :dish="dish"
            class="msg-dish"
          />
        </div>

        <div v-if="msg.order" class="order-confirm">
          <div class="order-head">
            <span class="order-label">
              {{ orderItems(msg.order).length > 1 ? '套餐确认' : '下单确认' }}
            </span>
            <strong class="order-price">¥{{ orderTotal(msg.order) }}</strong>
          </div>
          <p v-for="item in orderItems(msg.order)" :key="item.dish.id" class="order-dish">
            {{ item.dish.name }} × {{ item.count }}
            <span v-if="item.specKey && item.specKey !== 'default'">
              · {{ item.specKey.replaceAll('|', ' · ') }}
            </span>
          </p>
          <button class="order-btn" type="button" @click="confirmOrder(msg.order)">
            {{ orderItems(msg.order).length > 1 ? '全部加入购物车' : '确认下单' }}
          </button>
        </div>
      </div>
    </div>

    <!-- 推荐问题 + 输入区（固定在 TabBar 上方） -->
    <div class="composer">
      <div class="quick-row">
        <button
          v-for="question in quickQuestions"
          :key="question"
          class="quick"
          type="button"
          @click="send(question)"
        >
          <span>{{ question }}</span>
          <i class="icon icon-arrow-ur"></i>
        </button>
      </div>

      <form class="input-row" @submit.prevent="send()">
        <input
          v-model="input"
          class="chat-input"
          type="text"
          placeholder="输入想吃的菜，或问问价格…"
        />
        <button class="send-btn" type="submit">
          <i class="icon icon-send"></i>
        </button>
      </form>
    </div>
  </section>
</template>

<style scoped>
.ai-page {
  /* 留出固定输入区 + 底部 Tab 的空间，保证最后一条消息不被遮挡 */
  padding-bottom: 180px;
}

/* 横幅（通栏） */
.ai-banner {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 0 -16px;
  padding: 20px 16px;
  background-color: var(--c-primary);
  color: #fff;
}

.banner-logo {
  width: 44px;
  height: 44px;
  border-radius: 10px;
  background-color: #fff;
  color: var(--c-primary);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.banner-logo .icon {
  width: 26px;
  height: 26px;
}

.banner-text {
  flex: 1;
}

.banner-title {
  font-size: 18px;
  font-weight: 700;
}

.banner-sub {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 2px;
  font-size: 11px;
  color: var(--c-primary-text);
}

.status-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background-color: var(--c-primary-text);
}

.banner-sparkle {
  width: 24px;
  height: 24px;
  flex-shrink: 0;
}

/* 对话区 */
.chat {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-top: 12px;
}

.assistant-label {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--c-text-sub);
}

.assistant-label .icon {
  width: 14px;
  height: 14px;
  color: var(--c-primary);
}

.msg-row {
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-start;
}

.msg-row.user {
  align-items: flex-end;
}

.bubble {
  max-width: 82%;
  padding: 10px 12px;
  background-color: var(--c-bubble);
  border-radius: 12px;
  border-top-left-radius: 4px;
  font-size: 14px;
  line-height: 1.6;
}

.bubble.user {
  background-color: var(--c-primary);
  color: #fff;
  border-radius: 12px;
  border-top-right-radius: 4px;
}

/* 多候选菜品：纵向排列，便于逐个加购 */
.msg-dishes {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}

.msg-dishes-title {
  color: var(--c-text-sub);
  font-size: 11px;
}

.msg-dish {
  width: 100%;
}

.thinking {
  color: var(--c-text-sub);
}

.cursor {
  display: inline-block;
  margin-left: 1px;
  color: var(--c-primary);
  animation: blink 0.9s steps(2, start) infinite;
}

@keyframes blink {
  to {
    opacity: 0;
  }
}

/* AI 下单确认卡片 */
.order-confirm {
  width: 100%;
  padding: 12px 14px;
  background-color: var(--c-card);
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.order-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
}

.order-label {
  color: var(--c-primary);
  font-size: 12px;
  font-weight: 600;
}

.order-price {
  color: var(--c-accent);
  font-size: 18px;
  font-weight: 700;
}

.order-dish {
  margin-top: 4px;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.5;
}

.order-btn {
  width: 100%;
  margin-top: 10px;
  padding: 9px 0;
  border: none;
  border-radius: 8px;
  background-color: var(--c-primary);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

/* 底部输入区 */
.composer {
  position: fixed;
  bottom: var(--tabbar-h);
  left: 50%;
  transform: translateX(-50%);
  width: 100%;
  max-width: 480px;
  padding: 8px 16px 10px;
  background-color: var(--c-bg);
  border-top: 1px solid var(--c-border);
  z-index: 40;
}

.quick-row {
  display: flex;
  gap: 6px;
  overflow-x: auto;
  padding-bottom: 8px;
}

.quick {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
  padding: 5px 10px;
  background-color: var(--c-pill-bg);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  color: var(--c-text-sub);
  font-size: 12px;
  cursor: pointer;
}

.quick .icon {
  width: 10px;
  height: 10px;
}

.input-row {
  display: flex;
  gap: 8px;
}

.chat-input {
  flex: 1;
  height: 44px;
  padding: 0 12px;
  background-color: #fff;
  border: 1.5px solid var(--c-focus);
  border-radius: 8px;
  font-size: 14px;
  outline: none;
}

.chat-input::placeholder {
  color: var(--c-text-sub);
}

.send-btn {
  width: 44px;
  height: 44px;
  flex-shrink: 0;
  border: none;
  border-radius: 8px;
  background-color: var(--c-primary);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.send-btn .icon {
  width: 16px;
  height: 16px;
}

.send-btn:active {
  transform: scale(0.94);
}
</style>
