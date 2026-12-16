<script setup>
const props = defineProps({
  modelValue: { type: Object, required: true },
})

const emit = defineEmits(['update:modelValue'])

const groups = [
  { key: 'sizes', label: '份量', placeholder: '如 标准份 / 大份', priced: true },
  { key: 'spices', label: '辣度', placeholder: '如 不辣 / 微辣', priced: false },
  { key: 'extras', label: '加料', placeholder: '如 加煎蛋 / 加珍珠', priced: true },
]

function listOf(key) {
  return Array.isArray(props.modelValue?.[key]) ? props.modelValue[key] : []
}

function emitList(key, list) {
  emit('update:modelValue', { ...props.modelValue, [key]: list })
}

function changeName(key, index, value) {
  emitList(
    key,
    listOf(key).map((item, i) => (i === index ? { ...item, name: value } : item)),
  )
}

function changeDelta(key, index, value) {
  const delta = Math.max(0, Number(value) || 0)
  emitList(
    key,
    listOf(key).map((item, i) => (i === index ? { ...item, delta } : item)),
  )
}

function addOption(key) {
  const list = listOf(key)
  if (list.length >= 6) return
  emitList(key, [...list, { name: '', delta: 0 }])
}

function removeOption(key, index) {
  const list = listOf(key)
  if (list.length <= 1) return
  emitList(
    key,
    list.filter((_, i) => i !== index),
  )
}
</script>

<template>
  <div class="spec-form">
    <p class="spec-form-tip">第一个选项是默认项；加价 0 表示不额外收费</p>
    <div v-for="group in groups" :key="group.key" class="spec-group">
      <div class="spec-group-head">
        <span class="spec-label">{{ group.label }}</span>
        <button
          class="spec-add"
          type="button"
          :disabled="listOf(group.key).length >= 6"
          @click="addOption(group.key)"
        >
          + 添加
        </button>
      </div>
      <div v-for="(option, index) in listOf(group.key)" :key="index" class="spec-row">
        <input
          class="spec-name"
          type="text"
          maxlength="12"
          :value="option.name"
          :placeholder="group.placeholder"
          @input="changeName(group.key, index, $event.target.value)"
        />
        <label v-if="group.priced" class="spec-delta">
          <span>+¥</span>
          <input
            type="number"
            min="0"
            step="1"
            :value="option.delta"
            @input="changeDelta(group.key, index, $event.target.value)"
          />
        </label>
        <span v-else class="spec-free">口味</span>
        <button
          class="spec-del"
          type="button"
          :disabled="listOf(group.key).length <= 1"
          aria-label="删除这一项"
          @click="removeOption(group.key, index)"
        >
          ×
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.spec-form {
  padding: 10px;
  border: 1px solid var(--c-border);
  border-radius: 10px;
  background-color: var(--c-pill-bg);
}

.spec-form-tip {
  margin-bottom: 8px;
  color: var(--c-text-sub);
  font-size: 10px;
}

.spec-group + .spec-group {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--c-border);
}

.spec-group-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}

.spec-label {
  color: var(--c-text);
  font-size: 12px;
  font-weight: 600;
}

.spec-add {
  padding: 2px 8px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: transparent;
  color: var(--c-primary);
  font-size: 10px;
  cursor: pointer;
}

.spec-add:disabled {
  opacity: 0.4;
}

.spec-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.spec-row + .spec-row {
  margin-top: 6px;
}

.spec-name {
  flex: 1;
  min-width: 0;
  height: 30px;
  padding: 0 8px;
  border: 1px solid var(--c-border);
  border-radius: 7px;
  background-color: var(--c-card);
  color: var(--c-text);
  font-family: inherit;
  font-size: 12px;
  outline: none;
}

.spec-name:focus {
  border-color: var(--c-focus);
}

.spec-delta {
  display: flex;
  align-items: center;
  gap: 2px;
  height: 30px;
  padding: 0 6px;
  border: 1px solid var(--c-border);
  border-radius: 7px;
  background-color: var(--c-card);
  color: var(--c-text-sub);
  font-size: 11px;
}

.spec-delta input {
  width: 34px;
  border: none;
  background: transparent;
  color: var(--c-text);
  font-family: inherit;
  font-size: 12px;
  outline: none;
}

.spec-free {
  flex-shrink: 0;
  color: var(--c-text-sub);
  font-size: 10px;
}

.spec-del {
  flex-shrink: 0;
  width: 26px;
  height: 26px;
  border: 1px solid var(--c-border);
  border-radius: 50%;
  background-color: var(--c-card);
  color: var(--c-accent);
  font-size: 15px;
  line-height: 1;
  cursor: pointer;
}

.spec-del:disabled {
  color: var(--c-border);
  cursor: not-allowed;
}
</style>
