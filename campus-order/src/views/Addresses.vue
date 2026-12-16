<script setup>
import { onMounted, ref } from 'vue'
import {
  createAddress,
  deleteAddress,
  fetchAddresses,
  setDefaultAddress,
  updateAddress,
} from '../api'
import { useCartStore } from '../stores/cart'

const cart = useCartStore()

const addresses = ref([])
const loading = ref(true)
const loadError = ref('')
const formOpen = ref(false)
const editingId = ref(null)
const saving = ref(false)
const confirmDeleteId = ref(null)

const form = ref({
  contactName: '',
  phone: '',
  detail: '',
  isDefault: false,
})

function resetForm() {
  form.value = { contactName: '同学', phone: '', detail: '', isDefault: false }
}

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    addresses.value = await fetchAddresses()
  } catch {
    loadError.value = '地址暂时加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

onMounted(load)

function openCreate() {
  editingId.value = null
  resetForm()
  formOpen.value = true
}

function openEdit(address) {
  editingId.value = address.id
  form.value = {
    contactName: address.contactName || '',
    phone: address.phone || '',
    detail: address.detail || '',
    isDefault: Boolean(address.isDefault),
  }
  formOpen.value = true
}

async function save() {
  if (saving.value) return
  if (!form.value.contactName.trim() || !form.value.detail.trim()) {
    cart.showToast('请填写联系人和地址')
    return
  }
  const phone = form.value.phone.trim()
  if (phone && !/^[\d+\-\s]{6,20}$/.test(phone)) {
    cart.showToast('请输入正确的手机号')
    return
  }
  saving.value = true
  try {
    const payload = {
      contactName: form.value.contactName.trim(),
      phone,
      detail: form.value.detail.trim(),
      isDefault: form.value.isDefault,
    }
    if (editingId.value) {
      await updateAddress(editingId.value, payload)
      cart.showToast('地址已更新')
    } else {
      await createAddress(payload)
      cart.showToast('地址已添加')
    }
    formOpen.value = false
    editingId.value = null
    await load()
  } catch (err) {
    cart.showToast(err.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function makeDefault(address) {
  try {
    await setDefaultAddress(address.id)
    cart.showToast('已设为默认地址')
    await load()
  } catch (err) {
    cart.showToast(err.message || '设置失败')
  }
}

async function remove(address) {
  if (confirmDeleteId.value !== address.id) {
    confirmDeleteId.value = address.id
    cart.showToast('再点一次确认删除')
    setTimeout(() => {
      if (confirmDeleteId.value === address.id) confirmDeleteId.value = null
    }, 5000)
    return
  }
  try {
    await deleteAddress(address.id)
    confirmDeleteId.value = null
    cart.showToast('地址已删除')
    await load()
  } catch (err) {
    cart.showToast(err.message || '删除失败')
  }
}
</script>

<template>
  <section class="address-page">
    <RouterLink to="/profile" class="back-link">
      <i class="icon icon-back"></i>
      <span>返回个人中心</span>
    </RouterLink>

    <div class="title-row">
      <h1 class="page-title">地址簿</h1>
      <button class="add-btn" type="button" @click="openCreate">+ 新增</button>
    </div>
    <p class="page-tip">默认地址会用于配送下单</p>

    <p v-if="loading" class="hint">加载中…</p>

    <div v-else-if="loadError" class="hint">
      <p>{{ loadError }}</p>
      <button class="retry-btn" type="button" @click="load">重新加载</button>
    </div>

    <div v-else-if="addresses.length" class="address-list">
      <article
        v-for="address in addresses"
        :key="address.id"
        class="address-card"
        :class="{ 'is-default': address.isDefault }"
      >
        <div class="address-head">
          <span class="contact">{{ address.contactName }}</span>
          <span v-if="address.phone" class="phone">{{ address.phone }}</span>
          <span v-if="address.isDefault" class="default-badge">默认</span>
        </div>
        <p class="detail">{{ address.detail }}</p>
        <div class="address-actions">
          <button
            v-if="!address.isDefault"
            class="ghost-btn"
            type="button"
            @click="makeDefault(address)"
          >
            设为默认
          </button>
          <button class="ghost-btn" type="button" @click="openEdit(address)">编辑</button>
          <button
            class="ghost-btn danger"
            type="button"
            @click="remove(address)"
          >
            {{ confirmDeleteId === address.id ? '再点一次删除' : '删除' }}
          </button>
        </div>
      </article>
    </div>

    <div v-else class="empty">
      <p class="empty-text">还没有收货地址</p>
      <button class="empty-btn" type="button" @click="openCreate">添加第一个地址</button>
    </div>

    <div v-if="formOpen" class="form-card">
      <h2 class="form-title">{{ editingId ? '编辑地址' : '新增地址' }}</h2>
      <label class="field">
        <span class="field-label">联系人</span>
        <input v-model="form.contactName" type="text" maxlength="50" />
      </label>
      <label class="field">
        <span class="field-label">手机号</span>
        <input v-model="form.phone" type="tel" maxlength="20" placeholder="选填" />
      </label>
      <label class="field">
        <span class="field-label">详细地址</span>
        <input v-model="form.detail" type="text" maxlength="100" placeholder="如：三号宿舍楼下" />
      </label>
      <label class="default-row">
        <input v-model="form.isDefault" type="checkbox" />
        <span>设为默认地址</span>
      </label>
      <div class="form-actions">
        <button class="ghost-btn" type="button" @click="formOpen = false">取消</button>
        <button class="primary-btn" type="button" :disabled="saving" @click="save">
          {{ saving ? '保存中…' : '保存' }}
        </button>
      </div>
    </div>
  </section>
</template>

<style scoped>
.address-page {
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

.title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 8px 0 14px;
}

.page-title {
  font-size: 30px;
  font-weight: 700;
}

/* 标题下的说明文案 */
.page-tip {
  margin: -8px 0 14px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.add-btn {
  padding: 7px 14px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-primary);
  font-size: 12px;
  cursor: pointer;
}

.hint {
  padding: 24px 0;
  text-align: center;
  color: var(--c-text-sub);
  font-size: 13px;
}

.retry-btn {
  margin-top: 10px;
  padding: 7px 18px;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-primary);
  font-size: 12px;
  cursor: pointer;
}

.address-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.address-card {
  padding: 14px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.address-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.contact {
  font-size: 15px;
  font-weight: 600;
}

.phone {
  color: var(--c-text-sub);
  font-size: 12px;
}

.default-badge {
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-size: 11px;
  font-weight: 600;
}

.detail {
  margin-top: 6px;
  color: var(--c-text-sub);
  font-size: 13px;
}

.address-actions {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}

.ghost-btn {
  padding: 7px 12px;
  border: 1px solid var(--c-border);
  border-radius: 8px;
  background-color: var(--c-card);
  color: var(--c-text-sub);
  font-size: 12px;
  cursor: pointer;
}

.ghost-btn.danger {
  color: var(--c-accent);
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

.empty-btn {
  padding: 10px 24px;
  border: none;
  border-radius: var(--radius-pill);
  background-color: var(--c-primary);
  color: #fff;
  font-size: 14px;
  cursor: pointer;
}

.form-card {
  margin-top: 14px;
  padding: 16px;
  background-color: var(--c-card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
}

.form-title {
  margin-bottom: 10px;
  font-size: 16px;
  font-weight: 700;
}

.field {
  display: block;
  margin-bottom: 10px;
}

.field-label {
  display: block;
  margin-bottom: 4px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.field input {
  width: 100%;
  height: 38px;
  padding: 0 12px;
  border: 1px solid var(--c-border);
  border-radius: 8px;
  background-color: var(--c-pill-bg);
  font-size: 13px;
  outline: none;
}

.field input:focus {
  border-color: var(--c-focus);
}

.default-row {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--c-text-sub);
  font-size: 13px;
}

.form-actions {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}

.form-actions .ghost-btn {
  flex: 1;
  padding: 10px 0;
}

.primary-btn {
  flex: 2;
  padding: 10px 0;
  border: none;
  border-radius: 8px;
  background-color: var(--c-primary);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.primary-btn:disabled {
  opacity: 0.6;
}
</style>
