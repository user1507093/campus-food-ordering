<script setup>
import { useCartStore } from '../stores/cart'

const cart = useCartStore()
</script>

<template>
  <Transition name="toast">
    <div v-if="cart.toastMsg" class="toast">
      <i class="icon icon-check"></i>
      <span>{{ cart.toastMsg }}</span>
    </div>
  </Transition>
</template>

<style scoped>
.toast {
  position: fixed;
  left: 50%;
  bottom: 96px;
  transform: translateX(-50%);
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 20px;
  background-color: var(--c-primary);
  color: #fff;
  border-radius: var(--radius-pill);
  font-size: 14px;
  box-shadow: var(--shadow-card);
  z-index: 100;
  white-space: nowrap;
}

.toast .icon {
  width: 16px;
  height: 16px;
}

.toast-enter-active,
.toast-leave-active {
  transition:
    opacity 0.2s,
    transform 0.2s;
}

.toast-enter-from,
.toast-leave-to {
  opacity: 0;
  transform: translateX(-50%) translateY(8px);
}
</style>
