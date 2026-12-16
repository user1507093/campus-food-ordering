<script setup>
import { computed, ref, watch } from 'vue'
import { useCartStore } from '../stores/cart'
import { iconUrl, photoUrl } from '../utils/icons'
import { isSupplyNow } from '../utils/spec'

const props = defineProps({
  dish: { type: Object, required: true },
})

const cart = useCartStore()

// 图片加载失败时回退为图标
const photoError = ref(false)
watch(
  () => props.dish.photo,
  () => {
    photoError.value = false
  },
)

// 库存：null 视为不限量（兼容历史数据），<=0 视为售罄
const stock = computed(() => (props.dish.stock == null ? null : props.dish.stock))
const soldOut = computed(() => stock.value !== null && stock.value <= 0)
const supplyOk = computed(() => isSupplyNow(props.dish))
const unavailable = computed(() => soldOut.value || !supplyOk.value)

function addToCart() {
  if (unavailable.value) return
  cart.add(props.dish)
}
</script>

<template>
  <div class="chat-dish">
    <div class="thumb">
      <img
        v-if="props.dish.photo && !photoError"
        class="thumb-photo"
        :src="photoUrl(props.dish.photo)"
        :alt="props.dish.name"
        @error="photoError = true"
      />
      <i v-else class="thumb-icon" :style="{ '--icon': iconUrl(props.dish.image) }"></i>
    </div>

    <div class="info">
      <h4 class="name">{{ dish.name }}</h4>
      <span class="price"><em>¥</em>{{ dish.price }}</span>
    </div>

    <button class="add-pill" type="button" :disabled="unavailable" @click="addToCart">
      <i v-if="!unavailable" class="icon icon-plus"></i>
      <span>{{ soldOut ? '已售罄' : !supplyOk ? '非供应时段' : '加入购物车' }}</span>
    </button>
  </div>
</template>

<style scoped>
.chat-dish {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.thumb {
  width: 72px;
  height: 72px;
  flex-shrink: 0;
  border-radius: 10px;
  background-color: var(--c-bubble);
  display: flex;
  align-items: center;
  justify-content: center;
}

.thumb-icon {
  width: 54%;
  height: 54%;
  background-color: var(--c-primary);
  opacity: 0.35;
  -webkit-mask: var(--icon) center / contain no-repeat;
  mask: var(--icon) center / contain no-repeat;
}

.thumb-photo {
  width: 100%;
  height: 100%;
  object-fit: cover;
  border-radius: 10px;
  display: block;
}

.info {
  flex: 1;
  min-width: 0;
}

.name {
  font-size: 16px;
  font-weight: 600;
  line-height: 1.4;
}

.price {
  display: inline-block;
  margin-top: 2px;
  color: var(--c-accent);
  font-size: 18px;
  font-weight: 700;
}

.price em {
  font-style: normal;
  font-size: 11px;
  margin-right: 1px;
}

.add-pill {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
  padding: 6px 12px;
  border: none;
  border-radius: var(--radius-pill);
  background-color: var(--c-primary);
  color: #fff;
  font-size: 12px;
  cursor: pointer;
}

.add-pill .icon {
  width: 10px;
  height: 10px;
}

.add-pill:active {
  transform: scale(0.96);
}

.add-pill:disabled {
  background-color: var(--c-border);
  color: var(--c-text-sub);
  cursor: not-allowed;
}

.add-pill:disabled:active {
  transform: none;
}
</style>
