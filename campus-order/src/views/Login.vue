<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const mode = ref('login')
const submitting = ref(false)
const error = ref('')
const adminHint = computed(() => route.query.admin === '1')

const form = ref({
  username: '',
  password: '',
  nickname: '',
  studentNo: '',
})

function fillDemo(username, password) {
  mode.value = 'login'
  form.value.username = username
  form.value.password = password
  error.value = ''
}

// 一键体验：填入演示账号后直接复用现有登录逻辑提交
async function quickLogin(username, password) {
  if (submitting.value) return
  fillDemo(username, password)
  await handleSubmit()
}

async function handleSubmit() {
  if (submitting.value) return
  if (!form.value.username.trim() || !form.value.password) {
    error.value = '请输入用户名和密码'
    return
  }
  if (mode.value === 'register' && form.value.password.length < 6) {
    error.value = '密码至少 6 位'
    return
  }

  submitting.value = true
  error.value = ''
  try {
    if (mode.value === 'register') {
      await auth.register({
        username: form.value.username.trim(),
        password: form.value.password,
        nickname: form.value.nickname.trim(),
        studentNo: form.value.studentNo.trim(),
      })
    } else {
      await auth.login(form.value.username.trim(), form.value.password)
    }
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    router.replace(redirect || (auth.isAdmin ? '/admin' : '/menu'))
  } catch (err) {
    error.value = err.message || '操作失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <section class="login-page">
    <RouterLink to="/menu" class="back-link">
      <i class="icon icon-back"></i>
      <span>先逛逛菜单</span>
    </RouterLink>

    <div class="brand">
      <span class="logo"><i class="icon icon-logo"></i></span>
      <h1 class="title">校园点餐</h1>
    </div>
    <p class="subtitle">
      {{ adminHint ? '商家后台需要管理员账号登录' : '登录后下单、查看订单、管理地址与收藏' }}
    </p>

    <div class="mode-tabs">
      <button
        class="mode-tab"
        :class="{ active: mode === 'login' }"
        type="button"
        @click="mode = 'login'; error = ''"
      >
        登录
      </button>
      <button
        class="mode-tab"
        :class="{ active: mode === 'register' }"
        type="button"
        @click="mode = 'register'; error = ''"
      >
        注册
      </button>
    </div>

    <div class="form-card">
      <label class="field">
        <span class="field-label">用户名</span>
        <input
          v-model="form.username"
          type="text"
          autocomplete="username"
          placeholder="3~20 个字符"
        />
      </label>
      <label class="field">
        <span class="field-label">密码</span>
        <input
          v-model="form.password"
          type="password"
          :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
          placeholder="至少 6 位"
        />
      </label>

      <template v-if="mode === 'register'">
        <label class="field">
          <span class="field-label">昵称</span>
          <input v-model="form.nickname" type="text" placeholder="选填，默认同用户名" />
        </label>
        <label class="field">
          <span class="field-label">学号</span>
          <input v-model="form.studentNo" type="text" placeholder="选填" />
        </label>
      </template>

      <p v-if="error" class="error">{{ error }}</p>

      <button class="submit-btn" type="button" :disabled="submitting" @click="handleSubmit">
        {{ submitting ? '请稍候…' : mode === 'login' ? '登录' : '注册并登录' }}
      </button>
    </div>

    <div class="demo-card">
      <details class="demo-details" open>
        <summary class="demo-title">课堂演示账号</summary>
        <button class="demo-row" type="button" @click="fillDemo('demo', '123456')">
          <span>顾客 demo</span>
          <span class="demo-pwd">123456</span>
        </button>
        <button class="demo-row" type="button" @click="fillDemo('admin', 'admin123')">
          <span>商家 admin</span>
          <span class="demo-pwd">admin123</span>
        </button>
        <div class="quick-row">
          <button
            class="quick-btn"
            type="button"
            :disabled="submitting"
            @click="quickLogin('demo', '123456')"
          >
            {{ submitting ? '登录中…' : '一键体验顾客' }}
          </button>
          <button
            class="quick-btn"
            type="button"
            :disabled="submitting"
            @click="quickLogin('admin', 'admin123')"
          >
            {{ submitting ? '登录中…' : '一键体验商家' }}
          </button>
        </div>
      </details>
    </div>
  </section>
</template>

<style scoped>
.login-page {
  padding: 8px 0 32px;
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

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 22px;
}

.logo {
  width: 42px;
  height: 42px;
  border-radius: 12px;
  background-color: var(--c-primary);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
}

.logo .icon {
  width: 24px;
  height: 24px;
}

.title {
  font-size: 30px;
  font-weight: 700;
}

.subtitle {
  margin-top: 8px;
  color: var(--c-text-sub);
  font-size: 13px;
  line-height: 1.6;
}

.mode-tabs {
  display: flex;
  gap: 8px;
  margin-top: 18px;
}

.mode-tab {
  flex: 1;
  padding: 9px 0;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-pill);
  background-color: var(--c-pill-bg);
  color: var(--c-text-sub);
  font-size: 14px;
  cursor: pointer;
}

.mode-tab.active {
  border-color: var(--c-primary);
  background-color: var(--c-primary);
  color: #fff;
  font-weight: 600;
}

.form-card {
  margin-top: 12px;
  padding: 16px;
  background-color: var(--c-card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
}

.field {
  display: block;
  margin-bottom: 12px;
}

.field-label {
  display: block;
  margin-bottom: 5px;
  color: var(--c-text-sub);
  font-size: 12px;
}

.field input {
  width: 100%;
  height: 42px;
  padding: 0 12px;
  border: 1px solid var(--c-border);
  border-radius: 9px;
  background-color: var(--c-pill-bg);
  color: var(--c-text);
  font-size: 14px;
  outline: none;
}

.field input:focus {
  border-color: var(--c-focus);
}

.error {
  margin-bottom: 10px;
  color: var(--c-accent);
  font-size: 12px;
}

.submit-btn {
  width: 100%;
  padding: 13px 0;
  border: none;
  border-radius: 10px;
  background-color: var(--c-primary);
  color: #fff;
  font-size: 15px;
  font-weight: 600;
  cursor: pointer;
}

.submit-btn:disabled {
  opacity: 0.6;
}

.demo-card {
  margin-top: 12px;
  padding: 12px 14px;
  border: 1px dashed var(--c-border);
  border-radius: var(--radius-card);
  background-color: var(--c-row-bg);
}

.demo-title {
  color: var(--c-text-sub);
  font-size: 12px;
  cursor: pointer;
}

.demo-details[open] .demo-title {
  margin-bottom: 4px;
}

.demo-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 6px 0;
  border: none;
  background: none;
  color: var(--c-text);
  font-family: inherit;
  font-size: 13px;
  cursor: pointer;
}

.demo-pwd {
  color: var(--c-text-sub);
  font-family: monospace;
}

/* 一键体验按钮：与演示账号行同一张卡片内，双列等宽 */
.quick-row {
  display: flex;
  gap: 8px;
  margin-top: 8px;
}

.quick-btn {
  flex: 1;
  padding: 8px 0;
  border: 1px solid var(--c-primary);
  border-radius: var(--radius-pill);
  background-color: var(--c-card);
  color: var(--c-primary);
  font-family: inherit;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.quick-btn:disabled {
  opacity: 0.6;
  cursor: default;
}
</style>
