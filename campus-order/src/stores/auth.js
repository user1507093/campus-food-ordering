import { defineStore } from 'pinia'
import { fetchMe, login as apiLogin, register as apiRegister } from '../api'

const TOKEN_KEY = 'campus-token'
const USER_KEY = 'campus-user'

function loadUser() {
  try {
    const raw = localStorage.getItem(USER_KEY)
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

/**
 * 登录状态（token + 用户信息）
 * token 同时供 api/index.js 自动附加到请求头。
 */
export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem(TOKEN_KEY) || '',
    user: loadUser(),
    account: null,
  }),

  getters: {
    isLoggedIn: (state) => Boolean(state.token),
    isAdmin: (state) => state.user?.role === 'ADMIN',
    displayName: (state) => state.user?.nickname || state.user?.username || '同学',
    avatarText: (state) => (state.user?.nickname || state.user?.username || '客').slice(0, 1),
  },

  actions: {
    setSession(token, user) {
      this.token = token
      this.user = user
      localStorage.setItem(TOKEN_KEY, token)
      localStorage.setItem(USER_KEY, JSON.stringify(user))
    },

    setUser(user) {
      this.user = user
      if (user) {
        localStorage.setItem(USER_KEY, JSON.stringify(user))
      }
    },

    setAccount(account) {
      this.account = account
    },

    async login(username, password) {
      const data = await apiLogin(username, password)
      this.setSession(data.token, data.user)
      return data
    },

    async register(payload) {
      const data = await apiRegister(payload)
      this.setSession(data.token, data.user)
      return data
    },

    /** 应用启动时校验令牌并刷新资料 */
    async refresh() {
      if (!this.token) return
      try {
        const data = await fetchMe()
        this.setUser(data.user)
        this.account = data.account
      } catch (err) {
        if (err.status === 401) {
          this.logout()
        }
      }
    },

    logout() {
      this.token = ''
      this.user = null
      this.account = null
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(USER_KEY)
    },
  },
})
