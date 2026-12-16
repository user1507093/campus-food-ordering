<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'

const router = useRouter()

const STORAGE_KEY = 'campus-ai-fab-pos'
const SIZE = 54
const MARGIN = 16
const TABBAR = 59
const GAP = 18

// 坐标用 left/top，挂载后按画布边界计算默认位置（右下角）
const left = ref(0)
const top = ref(0)
const ready = ref(false)
const dragging = ref(false)

let pointerId = null
let start = null
let moved = false

/** 可拖动范围：跟随 480px 画布左右边界，底部避开 TabBar */
function bounds() {
  const app = document.getElementById('app')
  const rect = app ? app.getBoundingClientRect() : { left: 0, right: window.innerWidth }
  const minX = rect.left + MARGIN
  const maxX = Math.max(minX, rect.right - MARGIN - SIZE)
  const minY = 76
  const maxY = Math.max(minY, window.innerHeight - TABBAR - GAP - SIZE)
  return { minX, maxX, minY, maxY }
}

function clampTo(x, y) {
  const b = bounds()
  return {
    x: Math.min(Math.max(x, b.minX), b.maxX),
    y: Math.min(Math.max(y, b.minY), b.maxY),
  }
}

function apply(x, y) {
  const next = clampTo(x, y)
  left.value = next.x
  top.value = next.y
}

function defaultPos() {
  const b = bounds()
  return { x: b.maxX, y: b.maxY }
}

function loadPos() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return defaultPos()
    const saved = JSON.parse(raw)
    if (typeof saved.x !== 'number' || typeof saved.y !== 'number') return defaultPos()
    return { x: saved.x, y: saved.y }
  } catch {
    return defaultPos()
  }
}

function savePos() {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify({ x: left.value, y: top.value }))
  } catch {
    /* 存储不可用时只影响记忆位置 */
  }
}

function onPointerDown(event) {
  if (pointerId !== null) return
  if (event.button !== undefined && event.button !== 0) return
  pointerId = event.pointerId
  start = { px: event.clientX, py: event.clientY, x: left.value, y: top.value }
  moved = false
  dragging.value = true
  window.addEventListener('pointermove', onPointerMove)
  window.addEventListener('pointerup', onPointerUp)
  window.addEventListener('pointercancel', onPointerUp)
}

function onPointerMove(event) {
  if (!start || event.pointerId !== pointerId) return
  const dx = event.clientX - start.px
  const dy = event.clientY - start.py
  if (!moved && Math.hypot(dx, dy) < 5) return
  moved = true
  apply(start.x + dx, start.y + dy)
}

function onPointerUp(event) {
  if (!start || event.pointerId !== pointerId) return
  pointerId = null
  start = null
  dragging.value = false
  window.removeEventListener('pointermove', onPointerMove)
  window.removeEventListener('pointerup', onPointerUp)
  window.removeEventListener('pointercancel', onPointerUp)
  if (!moved) return
  // 松手吸附到最近的左右边缘
  const b = bounds()
  const center = left.value + SIZE / 2
  const mid = (b.minX + b.maxX + SIZE) / 2
  apply(center < mid ? b.minX : b.maxX, top.value)
  savePos()
}

function openAi() {
  if (moved) {
    moved = false
    return
  }
  router.push('/ai')
}

function handleResize() {
  apply(left.value, top.value)
}

onMounted(() => {
  const saved = loadPos()
  apply(saved.x, saved.y)
  ready.value = true
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  window.removeEventListener('pointermove', onPointerMove)
  window.removeEventListener('pointerup', onPointerUp)
  window.removeEventListener('pointercancel', onPointerUp)
})
</script>

<template>
  <Teleport to="body">
    <button
      class="ai-fab"
      :class="{ ready, dragging }"
      :style="{ left: left + 'px', top: top + 'px' }"
      type="button"
      aria-label="AI 点餐，可拖动调整位置"
      @pointerdown="onPointerDown"
      @click="openAi"
    >
      <i class="icon icon-sparkle"></i>
      <span class="ai-fab-label">AI</span>
    </button>
  </Teleport>
</template>

<style scoped>
.ai-fab {
  position: fixed;
  z-index: 45;
  width: 54px;
  height: 54px;
  padding: 0;
  border: none;
  border-radius: 50%;
  background-color: var(--c-primary);
  color: #fff;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 1px;
  box-shadow: 0 6px 18px rgba(21, 79, 62, 0.35);
  cursor: grab;
  /* 拖动时不触发页面滚动 */
  touch-action: none;
  opacity: 0;
  transition:
    opacity 0.2s ease,
    transform 0.12s ease;
}

.ai-fab.ready {
  opacity: 1;
}

.ai-fab .icon {
  width: 21px;
  height: 21px;
}

.ai-fab-label {
  font-size: 9px;
  font-weight: 700;
  letter-spacing: 0.5px;
  line-height: 1;
}

.ai-fab:active {
  transform: scale(0.93);
}

/* 拖动中放大一点、去掉过渡，跟手更自然 */
.ai-fab.dragging {
  transform: scale(1.06);
  transition: none;
  cursor: grabbing;
}
</style>
