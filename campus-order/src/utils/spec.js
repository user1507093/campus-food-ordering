/** 菜品规格工具：解析、默认选择、规格键、价格与供应时段 */

export const DEFAULT_SPECS = {
  sizes: [{ name: '标准份', delta: 0 }],
  spices: [{ name: '不辣', delta: 0 }],
  extras: [{ name: '不加料', delta: 0 }],
}

/** 深拷贝一份规格，避免编辑时改动默认值 */
export function cloneSpecs(specs) {
  return JSON.parse(JSON.stringify(specs || DEFAULT_SPECS))
}

/**
 * 把可视化规格表单转成后端需要的 JSON 字符串。
 * 名称为空、重名或加价为负时抛出带中文提示的错误。
 */
export function buildSpecsPayload(specs) {
  const groups = [
    ['sizes', '份量'],
    ['spices', '辣度'],
    ['extras', '加料'],
  ]
  const result = {}
  for (const [key, label] of groups) {
    const list = (specs?.[key] || []).map((item) => ({
      name: String(item.name || '').trim(),
      delta: key === 'spices' ? 0 : Math.max(0, Number(item.delta) || 0),
    }))
    if (!list.length) {
      throw new Error(`${label}至少保留一个选项`)
    }
    const names = new Set()
    for (const item of list) {
      if (!item.name) {
        throw new Error(`请填写${label}名称`)
      }
      if (names.has(item.name)) {
        throw new Error(`${label}名称不能重复：${item.name}`)
      }
      names.add(item.name)
    }
    result[key] = list
  }
  return JSON.stringify(result)
}

export function parseSpecs(dish) {
  if (!dish?.specs) return DEFAULT_SPECS
  try {
    const parsed = typeof dish.specs === 'string' ? JSON.parse(dish.specs) : dish.specs
    return {
      sizes: Array.isArray(parsed.sizes) && parsed.sizes.length ? parsed.sizes : DEFAULT_SPECS.sizes,
      spices: Array.isArray(parsed.spices) && parsed.spices.length ? parsed.spices : DEFAULT_SPECS.spices,
      extras: Array.isArray(parsed.extras) && parsed.extras.length ? parsed.extras : DEFAULT_SPECS.extras,
    }
  } catch {
    return DEFAULT_SPECS
  }
}

export function defaultSelection(specs) {
  return {
    size: specs.sizes[0]?.name || '',
    spice: specs.spices[0]?.name || '',
    extra: specs.extras[0]?.name || '',
  }
}

export function selectionFromKey(specKey, specs) {
  const defaults = defaultSelection(specs)
  if (!specKey || specKey === 'default') return defaults
  const parts = specKey.split('|')
  return {
    size: parts[0] || defaults.size,
    spice: parts[1] || defaults.spice,
    extra: parts[2] || defaults.extra,
  }
}

/** 规格键：份量|辣度|加料，全部默认时为 default */
export function specKeyOf(selection) {
  const parts = [selection.size, selection.spice, selection.extra].filter(Boolean)
  return parts.length ? parts.join('|') : 'default'
}

/** 规格展示文案：只展示非首个选项，例如 大份 · 微辣 · 加煎蛋 */
export function specTextOf(selection, specs) {
  const parts = []
  if (selection.size && selection.size !== specs.sizes[0]?.name) parts.push(selection.size)
  if (selection.spice && selection.spice !== specs.spices[0]?.name) parts.push(selection.spice)
  if (selection.extra && selection.extra !== specs.extras[0]?.name) parts.push(selection.extra)
  return parts.join(' · ')
}

export function specDelta(selection, specs) {
  const groups = [
    [specs.sizes, selection.size],
    [specs.spices, selection.spice],
    [specs.extras, selection.extra],
  ]
  let delta = 0
  for (const [options, name] of groups) {
    const option = options.find((item) => item.name === name)
    delta += option?.delta || 0
  }
  return delta
}

export function specPrice(dish, selection) {
  return (dish?.price || 0) + specDelta(selection, parseSpecs(dish))
}

/** 供应时段文案，例如 10:30-13:30 */
export function supplyText(dish) {
  return dish?.supplyStart && dish?.supplyEnd ? `${dish.supplyStart}-${dish.supplyEnd}` : ''
}

/** 当前时间是否在供应时段内 */
export function isSupplyNow(dish) {
  if (!dish?.supplyStart || !dish?.supplyEnd) return true
  const toMinutes = (text) => {
    const [hour, minute] = text.split(':').map(Number)
    return hour * 60 + minute
  }
  const start = toMinutes(dish.supplyStart)
  const end = toMinutes(dish.supplyEnd)
  if (start === end) return true
  const now = new Date()
  const current = now.getHours() * 60 + now.getMinutes()
  if (start < end) return current >= start && current <= end
  return current >= start || current <= end
}
