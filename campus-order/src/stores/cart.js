import { defineStore } from 'pinia'

const STORAGE_KEY = 'campus-cart'
const ADDRESS_KEY = 'campus-address'
const DEFAULT_ADDRESS = '一号宿舍楼下'

/** 从 sessionStorage 恢复配送地址 */
function loadAddress() {
  try {
    return sessionStorage.getItem(ADDRESS_KEY) || DEFAULT_ADDRESS
  } catch {
    return DEFAULT_ADDRESS
  }
}

/** 旧购物车数据补齐规格字段 */
function normalizeItem(item) {
  return {
    ...item,
    key: item.key || `${item.dishId}::default`,
    specKey: item.specKey || 'default',
    specText: item.specText || '',
    limit: item.limit ?? null,
  }
}

/** 从 sessionStorage 恢复购物车（整页刷新不丢失） */
function loadItems() {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY)
    const parsed = raw ? JSON.parse(raw) : []
    return Array.isArray(parsed) ? parsed.map(normalizeItem) : []
  } catch {
    /* 存储不可用或数据损坏时回退为空车 */
    return []
  }
}

/**
 * 购物车 store（全局唯一购物车数据源）
 * 同一菜品不同规格按 key = dishId::规格键 分行。
 */
export const useCartStore = defineStore('cart', {
  state: () => ({
    // items: [{ key, dishId, name, price, basePrice, image, photo, count, stock, limit, specKey, specText }]
    items: loadItems(),
    // 配送地址（购物车页可切换）
    address: loadAddress(),
    toastMsg: '',
    toastTimer: null,
  }),

  getters: {
    totalCount: (state) => state.items.reduce((sum, item) => sum + item.count, 0),
    totalPrice: (state) => state.items.reduce((sum, item) => sum + item.price * item.count, 0),
  },

  actions: {
    persist() {
      try {
        sessionStorage.setItem(STORAGE_KEY, JSON.stringify(this.items))
      } catch {
        /* 存储不可用时忽略 */
      }
    },

    /**
     * 加入购物车
     * spec: { key, text, price }，不传则为默认规格
     * 返回实际加入份数（受库存与限购限制）
     */
    add(dish, count = 1, silent = false, spec = {}) {
      const stock = dish.stock == null ? null : dish.stock
      if (stock !== null && stock <= 0) {
        if (!silent) this.showToast(`${dish.name}已售罄`)
        return 0
      }

      const limit = dish.limitPerOrder == null ? null : dish.limitPerOrder
      const key = `${dish.id}::${spec.key || 'default'}`
      const dishTotal = this.items
        .filter((item) => item.dishId === dish.id)
        .reduce((sum, item) => sum + item.count, 0)

      let cap = Number.POSITIVE_INFINITY
      if (stock !== null) cap = Math.min(cap, stock)
      if (limit !== null) cap = Math.min(cap, limit)

      const finalTotal = Math.min(dishTotal + count, cap)
      const added = finalTotal - dishTotal
      if (added <= 0) {
        if (!silent) {
          if (limit !== null && dishTotal >= limit) {
            this.showToast(`该菜品每单限购 ${limit} 份`)
          } else if (stock !== null) {
            this.showToast(`库存仅剩 ${stock} 份`)
          } else {
            this.showToast('无法加入购物车')
          }
        }
        return 0
      }

      let item = this.items.find((entry) => entry.key === key)
      if (!item) {
        item = {
          key,
          dishId: dish.id,
          name: dish.name,
          price: spec.price ?? dish.price,
          basePrice: dish.price,
          image: dish.image,
          photo: dish.photo,
          count: 0,
          stock,
          limit,
          specKey: spec.key || 'default',
          specText: spec.text || '',
        }
        this.items.push(item)
      }
      item.count += added
      item.price = spec.price ?? dish.price
      item.stock = stock
      item.limit = limit
      item.specText = spec.text ?? item.specText
      item.photo = item.photo || dish.photo
      this.persist()

      if (!silent) {
        const suffix = spec.text ? `（${spec.text}）` : ''
        if (added < count) {
          this.showToast(`${dish.name}${suffix} 已加入 ${added} 份，受库存/限购限制`)
        } else {
          this.showToast(
            added > 1
              ? `${dish.name}${suffix} × ${added} 已加入购物车`
              : `${dish.name}${suffix}已加入购物车`,
          )
        }
      }
      return added
    },

    increase(key) {
      const item = this.items.find((entry) => entry.key === key)
      if (!item) return
      const dishTotal = this.items
        .filter((entry) => entry.dishId === item.dishId)
        .reduce((sum, entry) => sum + entry.count, 0)
      if (item.limit != null && dishTotal >= item.limit) {
        this.showToast(`该菜品每单限购 ${item.limit} 份`)
        return
      }
      if (item.stock != null && dishTotal >= item.stock) {
        this.showToast(`库存仅剩 ${item.stock} 份`)
        return
      }
      item.count += 1
      this.persist()
    },

    decrease(key) {
      const item = this.items.find((entry) => entry.key === key)
      if (!item) return
      item.count -= 1
      if (item.count <= 0) {
        this.items = this.items.filter((entry) => entry.key !== key)
      }
      this.persist()
    },

    remove(key) {
      this.items = this.items.filter((entry) => entry.key !== key)
      this.persist()
    },

    clear() {
      this.items = []
      this.persist()
    },

    setAddress(address) {
      this.address = address
      try {
        sessionStorage.setItem(ADDRESS_KEY, address)
      } catch {
        /* 存储不可用时仅内存生效 */
      }
    },

    showToast(msg) {
      this.toastMsg = msg
      if (this.toastTimer) clearTimeout(this.toastTimer)
      this.toastTimer = setTimeout(() => {
        this.toastMsg = ''
      }, 2000)
    },
  },
})
