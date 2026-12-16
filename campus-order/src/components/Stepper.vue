<script setup>
defineProps({
  count: { type: Number, required: true },
})

defineEmits(['increase', 'decrease'])
</script>

<template>
  <div class="stepper">
    <button class="step-btn" type="button" @click="$emit('decrease')">
      <i class="icon icon-minus"></i>
    </button>
    <span class="step-count">{{ count }}</span>
    <button class="step-btn" type="button" @click="$emit('increase')">
      <i class="icon icon-plus"></i>
    </button>
  </div>
</template>

<style scoped>
.stepper {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.step-btn {
  width: 24px;
  height: 24px;
  border: none;
  border-radius: 50%;
  background-color: var(--c-green-light);
  color: var(--c-primary);
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.step-btn .icon {
  width: 12px;
  height: 12px;
}

.step-btn:active {
  transform: scale(0.9);
}

.step-count {
  min-width: 14px;
  text-align: center;
  font-size: 15px;
  font-weight: 600;
}
</style>
