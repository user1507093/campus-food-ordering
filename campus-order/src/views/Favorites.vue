<script setup>
import { onMounted, ref } from 'vue'
import { fetchFavorites, removeFavorite } from '../api'
import DishCard from '../components/DishCard.vue'
import { useCartStore } from '../stores/cart'

const cart = useCartStore()

const favorites = ref([])
const loading = ref(true)
const error = ref('')
const removingId = ref(null)

async function load() {
  loading.value = true
  error.value = ''
  try {
    favorites.value = await fetchFavorites()
  } catch {
    error.value = '收藏暂时加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

async function unfavorite(dish) {
  if (removingId.value) return
  removingId.value = dish.id
  try {
    await removeFavorite(dish.id)
    favorites.value = favorites.value.filter((item) => item.id !== dish.id)
    cart.showToast('已取消收藏')
  } catch (err) {
    cart.showToast(err.message || '操作失败，请稍后重试')
  } finally {
    removingId.value = null
  }
}

onMounted(load)
</script>

<template>
  <section class="favorites-page">
    <RouterLink to="/profile" class="back-link">
      <i class="icon icon-back"></i>
      <span>返回个人中心</span>
    </RouterLink>

    <h1 class="page-title">我的收藏</h1>

    <p v-if="loading" class="hint">加载中…</p>
    <div v-else-if="error" class="hint">
      <p>{{ error }}</p>
      <button class="retry-btn" type="button" @click="load">重新加载</button>
    </div>

    <div v-else-if="favorites.length" class="dish-grid">
      <div v-for="dish in favorites" :key="dish.id" class="fav-item">
        <DishCard :dish="dish" />
        <button
          class="unfav-btn"
          type="button"
          :disabled="removingId === dish.id"
          @click="unfavorite(dish)"
        >
          {{ removingId === dish.id ? '取消中…' : '取消收藏' }}
        </button>
      </div>
    </div>

    <div v-else class="empty">
      <p class="empty-text">还没有收藏的菜品</p>
      <RouterLink to="/menu" class="empty-link">去菜单看看</RouterLink>
      <p class="tip">在菜品详情页点击「收藏」即可加入这里</p>
    </div>
  </section>
</template>

<style scoped>
.favorites-page {
  padding-bottom: 12px;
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

.page-title {
  margin: 8px 0 14px;
  font-size: 30px;
  font-weight: 700;
}

.hint {
  padding: 24px 0;
  text-align: center;
  color: var(--c-text-sub);
  font-size: 13px;
}

.dish-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
}

.fav-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.unfav-btn {
  padding: 6px 0;
  border: 1px solid var(--c-border);
  border-radius: 8px;
  background-color: var(--c-card);
  color: var(--c-text-sub);
  font-size: 12px;
  cursor: pointer;
}

.unfav-btn:disabled {
  opacity: 0.6;
}

.retry-btn {
  margin-top: 10px;
  padding: 8px 18px;
  border: 1px solid var(--c-primary);
  border-radius: 8px;
  background-color: transparent;
  color: var(--c-primary);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 60px 0;
}

.empty-text {
  color: var(--c-text-sub);
  font-size: 14px;
}

.empty-link {
  padding: 10px 28px;
  border-radius: var(--radius-pill);
  background-color: var(--c-primary);
  color: #fff;
  font-size: 14px;
}

.tip {
  margin-top: 16px;
  text-align: center;
  color: var(--c-text-sub);
  font-size: 11px;
}
</style>
