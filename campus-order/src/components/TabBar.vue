<script setup>
import { nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useCartStore } from '../stores/cart'

const cart = useCartStore()
const route = useRoute()
const router = useRouter()

function isHomeActive() {
  return route.path === '/menu' || route.path.startsWith('/dish')
}

// 购物车与 AI 点餐都属于点单流程
function isOrderingActive() {
  return route.path === '/cart' || route.path === '/ai'
}

function isOrdersActive() {
  return route.path === '/orders' || route.path.startsWith('/orders/')
}

// 我的相关子页面都保持「我的」高亮
function isProfileActive() {
  return (
    route.path === '/profile' ||
    route.path === '/profile/edit' ||
    route.path === '/coupons' ||
    route.path === '/addresses' ||
    route.path === '/favorites'
  )
}

function scrollToTop() {
  window.scrollTo({ top: 0 })
  const app = document.getElementById('app')
  if (app) app.scrollTop = 0
}

async function go(path) {
  if (route.path === path) {
    scrollToTop()
    return
  }
  // 等新页面渲染完成后再回到顶部，避免打断入场动画
  await router.push(path)
  await nextTick()
  requestAnimationFrame(scrollToTop)
}
</script>

<template>
  <Teleport to="body">
    <nav class="tabbar">
      <button
        type="button"
        class="tab"
        :class="{ active: isHomeActive() }"
        :aria-current="isHomeActive() ? 'page' : undefined"
        @click="go('/menu')"
      >
        <i class="icon icon-home"></i>
        <span>首页</span>
      </button>

      <button
        type="button"
        class="tab"
        :class="{ active: isOrderingActive() }"
        :aria-current="isOrderingActive() ? 'page' : undefined"
        @click="go('/cart')"
      >
        <span class="tab-icon-wrap">
          <i class="icon icon-cart"></i>
          <span v-if="cart.totalCount > 0" class="tab-badge">
            {{ cart.totalCount > 99 ? '99+' : cart.totalCount }}
          </span>
        </span>
        <span>点单</span>
      </button>

      <button
        type="button"
        class="tab"
        :class="{ active: isOrdersActive() }"
        :aria-current="isOrdersActive() ? 'page' : undefined"
        @click="go('/orders')"
      >
        <i class="icon icon-order"></i>
        <span>订单</span>
      </button>

      <button
        type="button"
        class="tab"
        :class="{ active: isProfileActive() }"
        :aria-current="isProfileActive() ? 'page' : undefined"
        @click="go('/profile')"
      >
        <i class="icon icon-user"></i>
        <span>我的</span>
      </button>
    </nav>
  </Teleport>
</template>

<style scoped>
.tabbar {
  position: fixed;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  width: 100%;
  max-width: 480px;
  display: flex;
  padding-bottom: max(env(safe-area-inset-bottom), 2px);
  background-color: #fff;
  border-top: 1px solid var(--c-border);
  border-radius: 0;
  z-index: 50;
}

@media (min-width: 560px) {
  .tabbar {
    border-radius: 0 0 28px 28px;
  }
}

.tab {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  min-height: 56px;
  padding: 7px 0 6px;
  border: none;
  background: none;
  color: var(--c-text-sub);
  font-family: inherit;
  font-size: 11px;
  cursor: pointer;
  touch-action: manipulation;
  transition:
    color 0.15s ease,
    background-color 0.15s ease;
}

.tab:active {
  background-color: var(--c-green-light);
}

.tab .icon {
  width: 23px;
  height: 23px;
}

.tab.active {
  color: var(--c-primary);
  font-weight: 700;
}

.tab-icon-wrap {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
}

.tab-badge {
  position: absolute;
  top: -5px;
  right: -12px;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: var(--radius-pill);
  background-color: var(--c-accent);
  color: #fff;
  font-size: 9px;
  font-weight: 700;
  line-height: 16px;
  text-align: center;
}
</style>
