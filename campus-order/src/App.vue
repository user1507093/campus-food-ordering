<script setup>
import { computed, onBeforeUnmount, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppHeader from './components/AppHeader.vue'
import AiFab from './components/AiFab.vue'
import TabBar from './components/TabBar.vue'
import Toast from './components/Toast.vue'
import { useAuthStore } from './stores/auth'
import { useCartStore } from './stores/cart'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const cart = useCartStore()

// 商家后台等独立页面不显示顾客顶栏与 TabBar
const showChrome = computed(() => route.meta.chrome !== false)

// AI 悬浮球：购物车、订单详情、AI 页与商家后台不显示，避免遮挡底部操作
const showAiFab = computed(() => {
  if (!showChrome.value) return false
  if (route.path === '/ai' || route.path === '/cart') return false
  if (/^\/orders\/\d+/.test(route.path)) return false
  return true
})

// 切换页面回到顶部（桌面预览时 #app 是滚动容器）
watch(
  () => route.path,
  () => {
    window.scrollTo({ top: 0 })
    const app = document.getElementById('app')
    if (app) app.scrollTop = 0
  },
)

// 令牌失效：退出登录并回到登录页
function handleAuthExpired() {
  if (!auth.isLoggedIn) return
  auth.logout()
  cart.showToast('登录已过期，请重新登录')
  if (route.path !== '/login') {
    router.push({ path: '/login', query: { redirect: route.fullPath } })
  }
}

onMounted(() => {
  auth.refresh()
  window.addEventListener('auth:expired', handleAuthExpired)
})

onBeforeUnmount(() => {
  window.removeEventListener('auth:expired', handleAuthExpired)
})
</script>

<template>
  <AppHeader v-if="showChrome" />
  <main class="page" :class="{ 'page-plain': !showChrome }">
    <RouterView v-slot="{ Component }">
      <component :is="Component" :key="route.path" class="page-view" />
    </RouterView>
  </main>
  <TabBar v-if="showChrome" />
  <AiFab v-if="showAiFab" />
  <Toast />
</template>

<style scoped>
.page {
  padding: 0 16px 140px;
  min-height: calc(100vh - 58px);
}

.page-plain {
  padding-bottom: 24px;
  min-height: 100vh;
}

/* 页面切换淡入：用 animation 而不是 transition。
   异步组件 + 切换时重置滚动会打断 transition，导致新页面停在 opacity:0（看起来像点击无反应）。 */
.page-view {
  animation: page-fade 0.18s ease;
}

@keyframes page-fade {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}
</style>
