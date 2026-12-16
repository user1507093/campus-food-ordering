import { createRouter, createWebHistory } from 'vue-router'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path: '/', redirect: '/menu' },
    { path: '/menu', name: 'menu', component: () => import('@/views/Menu.vue') },
    { path: '/dish/:id', name: 'dish', component: () => import('@/views/DishView.vue') },
    { path: '/ai', name: 'ai', component: () => import('@/views/AI.vue') },
    { path: '/cart', name: 'cart', component: () => import('@/views/Cart.vue') },
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/Login.vue'),
      meta: { chrome: false },
    },
    {
      path: '/orders',
      name: 'orders',
      component: () => import('@/views/Orders.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/orders/:id',
      name: 'orderDetail',
      component: () => import('@/views/OrderDetail.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/profile',
      name: 'profile',
      component: () => import('@/views/Profile.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/profile/edit',
      name: 'profileEdit',
      component: () => import('@/views/ProfileEdit.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/coupons',
      name: 'coupons',
      component: () => import('@/views/MyCoupons.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/addresses',
      name: 'addresses',
      component: () => import('@/views/Addresses.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/favorites',
      name: 'favorites',
      component: () => import('@/views/Favorites.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/admin',
      name: 'admin',
      component: () => import('@/views/Admin.vue'),
      meta: { chrome: false, requiresAdmin: true },
    },
  ],
})

router.beforeEach((to) => {
  const token = localStorage.getItem('campus-token')
  let user
  try {
    user = JSON.parse(localStorage.getItem('campus-user') || 'null')
  } catch {
    user = null
  }

  if (to.meta.requiresAuth && !token) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.meta.requiresAdmin) {
    if (!token) {
      return { path: '/login', query: { redirect: to.fullPath, admin: '1' } }
    }
    if (user?.role !== 'ADMIN') {
      return { path: '/login', query: { redirect: to.fullPath, admin: '1' } }
    }
  }
  return true
})

export default router
