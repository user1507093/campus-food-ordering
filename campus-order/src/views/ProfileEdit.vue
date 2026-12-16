<script setup>
import { onMounted, ref } from 'vue'
import { fetchProfile, updateProfile } from '../api'
import { useAuthStore } from '../stores/auth'
import { useCartStore } from '../stores/cart'

const auth = useAuthStore()
const cart = useCartStore()

const form = ref({ nickname: '', phone: '', studentNo: '' })
const loading = ref(true)
const loadError = ref('')
const saving = ref(false)

function fillForm() {
  form.value = {
    nickname: auth.user?.nickname || '',
    phone: auth.user?.phone || '',
    studentNo: auth.user?.studentNo || '',
  }
}

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const data = await fetchProfile()
    auth.setUser(data.user)
    auth.setAccount(data.account)
    fillForm()
  } catch {
    loadError.value = '资料暂时加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

onMounted(load)

async function save() {
  if (saving.value) return
  const phone = form.value.phone.trim()
  if (phone && !/^[\d+\-\s]{6,20}$/.test(phone)) {
    cart.showToast('请输入正确的手机号')
    return
  }
  saving.value = true
  try {
    const data = await updateProfile({
      nickname: form.value.nickname.trim(),
      phone,
      studentNo: form.value.studentNo.trim(),
    })
    auth.setUser(data.user)
    auth.setAccount(data.account)
    fillForm()
    cart.showToast('资料已保存')
  } catch (err) {
    cart.showToast(err.message || '保存失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <section class="edit-page">
    <RouterLink to="/profile" class="back-link">
      <i class="icon icon-back"></i>
      <span>返回我的</span>
    </RouterLink>

    <div class="head-card">
      <span class="avatar">{{ auth.avatarText }}</span>
      <div>
        <h1 class="nickname">{{ auth.displayName }}</h1>
        <p class="username">@{{ auth.user?.username }}</p>
      </div>
    </div>

    <div class="form-card">
      <h2 class="section-title">个人资料</h2>
      <p v-if="loading" class="hint">加载中…</p>
      <div v-else-if="loadError" class="load-error">
        <p>{{ loadError }}</p>
        <button class="retry-btn" type="button" @click="load">重新加载</button>
      </div>
      <template v-else>
        <label class="field">
          <span class="field-label">昵称</span>
          <input v-model="form.nickname" type="text" maxlength="50" />
        </label>
        <label class="field">
          <span class="field-label">手机号</span>
          <input v-model="form.phone" type="tel" maxlength="20" placeholder="选填" />
        </label>
        <label class="field">
          <span class="field-label">学号</span>
          <input v-model="form.studentNo" type="text" maxlength="30" placeholder="选填" />
        </label>
        <button class="save-btn" type="button" :disabled="saving" @click="save">
          {{ saving ? '保存中…' : '保存资料' }}
        </button>
      </template>
    </div>
  </section>
</template>

<style scoped>
.edit-page {
  padding-bottom: 12px;
}

.back-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding-top: 6px;
  color: var(--c-text-sub);
  font-size: 13px;
}

.back-link .icon {
  width: 14px;
  height: 14px;
}

.head-card {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 12px;
  padding: 16px;
  background: linear-gradient(135deg, var(--c-primary), #2f7a63);
  border-radius: var(--radius-lg);
  color: #fff;
  box-shadow: var(--shadow-card);
}

.avatar {
  width: 48px;
  height: 48px;
  flex-shrink: 0;
  border-radius: 50%;
  background-color: var(--c-green-light);
  color: var(--c-primary);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  font-weight: 700;
}

.nickname {
  font-size: 19px;
  font-weight: 700;
}

.username {
  margin-top: 2px;
  font-size: 12px;
  opacity: 0.82;
}

.form-card {
  margin-top: 12px;
  padding: 16px;
  background-color: var(--c-card);
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
}

.section-title {
  margin-bottom: 12px;
  font-size: 16px;
  font-weight: 700;
}

.hint {
  padding: 12px 0;
  color: var(--c-text-sub);
  font-size: 13px;
}

.load-error {
  padding: 8px 0;
  color: var(--c-text-sub);
  font-size: 13px;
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

.field {
  display: block;
  margin-bottom: 12px;
}

.field-label {
  display: block;
  margin-bottom: 4px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.field input {
  width: 100%;
  height: 40px;
  padding: 0 12px;
  border: 1px solid var(--c-border);
  border-radius: 8px;
  background-color: var(--c-pill-bg);
  color: var(--c-text);
  font-size: 13px;
  outline: none;
}

.field input:focus {
  border-color: var(--c-focus);
}

.save-btn {
  width: 100%;
  padding: 11px 0;
  border: none;
  border-radius: 9px;
  background-color: var(--c-primary);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
}

.save-btn:disabled {
  opacity: 0.6;
}
</style>
