<script setup>
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useCartStore } from '../stores/cart'
import { iconUrl, photoUrl } from '../utils/icons'
import { isSupplyNow, parseSpecs } from '../utils/spec'

const props = defineProps({
  dish: { type: Object, required: true },
})

const cart = useCartStore()
const router = useRouter()

// 图片加载失败时回退为图标，避免出现破图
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
const lowStock = computed(() => !soldOut.value && stock.value !== null && stock.value <= 5)
const supplyOk = computed(() => isSupplyNow(props.dish))
const unavailable = computed(() => soldOut.value || !supplyOk.value)

// 多规格菜品（份量/辣度/加料有可选项）需要进详情选择，避免直接加默认规格
const multiSpec = computed(() => {
  const specs = parseSpecs(props.dish)
  return specs.sizes.length > 1 || specs.spices.length > 1 || specs.extras.length > 1
})

// 点击卡片进入详情（加号按钮单独处理，不冒泡）
function openDetail() {
  router.push(`/dish/${props.dish.id}`)
}

function addToCart() {
  if (unavailable.value) return
  cart.add(props.dish)
}
</script>

<template>
  <article class="dish-card" @click="openDetail">
    <!-- 菜品图：有实拍图用照片，否则用图标占位 -->
    <div class="dish-img">
      <img
        v-if="props.dish.photo && !photoError"
        class="dish-photo"
        :src="photoUrl(props.dish.photo)"
        :alt="props.dish.name"
        @error="photoError = true"
      />
      <i v-else class="dish-icon" :style="{ '--icon': iconUrl(props.dish.image) }"></i>
      <span v-if="unavailable" class="sold-out-badge">
        {{ soldOut ? '售罄' : '非供应时段' }}
      </span>
    </div>

    <div class="dish-info">
      <h3 class="dish-name">{{ dish.name }}</h3>
      <p class="dish-desc">{{ dish.desc }}</p>
      <p v-if="lowStock" class="stock-hint">仅剩 {{ stock }} 份</p>
      <p v-else-if="dish.sales" class="sales-hint">已售 {{ dish.sales }} 份</p>
      <div class="dish-bottom">
        <span class="dish-price"><em>¥</em>{{ dish.price }}</span>
        <!-- 多规格菜品引导进详情选择规格 -->
        <button
          v-if="multiSpec"
          class="spec-btn"
          type="button"
          :disabled="unavailable"
          @click.stop="openDetail"
        >
          {{ soldOut ? '售罄' : !supplyOk ? '非供应' : '选规格' }}
        </button>
        <button
          v-else
          class="add-btn"
          type="button"
          :disabled="unavailable"
          :aria-label="soldOut ? '已售罄' : !supplyOk ? '非供应时段' : '加入购物车'"
          @click.stop="addToCart"
        >
          <i class="icon icon-plus"></i>
        </button>
      </div>
    </div>
  </article>
</template>

<style scoped>
.dish-card {
  display: flex;
  flex-direction: column;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
  overflow: hidden;
  cursor: pointer;
}

.dish-img {
  position: relative;
  aspect-ratio: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  background-color: var(--c-bubble);
}

.sold-out-badge {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  background-color: rgba(26, 26, 26, 0.45);
  color: #fff;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 2px;
}

.dish-photo {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.dish-icon {
  width: 52%;
  height: 52%;
  background-color: var(--c-primary);
  opacity: 0.35;
  -webkit-mask: var(--icon) center / contain no-repeat;
  mask: var(--icon) center / contain no-repeat;
}

.dish-info {
  padding: 8px 10px 10px;
}

.dish-name {
  font-size: 16px;
  font-weight: 600;
  line-height: 1.4;
}

.dish-desc {
  margin-top: 2px;
  color: var(--c-text-sub);
  font-size: 12px;
  line-height: 1.5;
}

.stock-hint {
  margin-top: 2px;
  color: var(--c-accent);
  font-size: 11px;
}

.sales-hint {
  margin-top: 2px;
  color: var(--c-text-sub);
  font-size: 11px;
}

.dish-bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}

.dish-price {
  color: var(--c-accent);
  font-size: 19px;
  font-weight: 700;
}

.dish-price em {
  font-style: normal;
  font-size: 12px;
  margin-right: 1px;
}

.add-btn {
  width: 30px;
  height: 30px;
  border: none;
  border-radius: 50%;
  background-color: var(--c-primary);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.add-btn .icon {
  width: 14px;
  height: 14px;
}

.add-btn:active {
  transform: scale(0.92);
}

.add-btn:disabled {
  background-color: var(--c-border);
  cursor: not-allowed;
}

.add-btn:disabled:active {
  transform: none;
}

/* 多规格菜肴：文字按钮，点进详情选规格 */
.spec-btn {
  padding: 5px 12px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-primary);
  font-size: 11px;
  font-weight: 600;
  cursor: pointer;
}

.spec-btn:disabled {
  border-color: var(--c-border);
  color: var(--c-text-sub);
  cursor: not-allowed;
}
</style>
