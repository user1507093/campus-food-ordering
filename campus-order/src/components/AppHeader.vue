<script setup>
import { useAuthStore } from '../stores/auth'
import { useCartStore } from '../stores/cart'

const cart = useCartStore()
const auth = useAuthStore()
</script>

<template>
  <header class="app-header">
    <div class="brand">
      <span class="logo"><i class="icon icon-logo"></i></span>
      <span class="brand-name">校园点餐</span>
    </div>

    <div class="header-right">
      <RouterLink
        :to="auth.isLoggedIn ? '/profile' : '/login'"
        class="user-entry"
        :title="auth.isLoggedIn ? '个人中心' : '登录'"
      >
        <span class="avatar">{{ auth.isLoggedIn ? auth.avatarText : '登' }}</span>
        <span class="user-label">{{ auth.isLoggedIn ? auth.displayName : '登录' }}</span>
      </RouterLink>

      <RouterLink to="/cart" class="cart-pill">
        <i class="icon icon-cart"></i>
        <span>购物车</span>
        <span class="badge">{{ cart.totalCount }}</span>
      </RouterLink>
    </div>
  </header>
</template>

<style scoped>
.app-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 8px;
}

.logo {
  width: 34px;
  height: 34px;
  background-color: var(--c-primary);
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
}

.logo .icon {
  width: 20px;
  height: 20px;
}

.brand-name {
  font-size: 18px;
  font-weight: 700;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 6px;
}

.user-entry {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 2px 4px;
  border-radius: var(--radius-pill);
}

.avatar {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background-color: var(--c-green-light);
  color: var(--c-primary);
  font-size: 13px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.user-label {
  max-width: 64px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--c-text-sub);
  font-size: 12px;
}

@media (max-width: 420px) {
  .user-label {
    display: none;
  }
}

.cart-pill {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 14px;
  background-color: var(--c-primary);
  color: #fff;
  border-radius: var(--radius-pill);
  font-size: 13px;
}

.cart-pill .icon {
  width: 16px;
  height: 16px;
}

.badge {
  min-width: 19px;
  height: 19px;
  padding: 0 4px;
  border-radius: 50%;
  background-color: #fff;
  color: var(--c-primary);
  font-size: 11px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}
</style>
