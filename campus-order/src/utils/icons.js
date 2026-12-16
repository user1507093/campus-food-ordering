/**
 * 图标名 → 资源 URL（供 CSS mask 使用）
 * 图标统一放在 src/assets/icons/，参数为不含 .svg 的文件名
 */
export function iconUrl(name) {
  const url = new URL(`../assets/icons/${name}.svg`, import.meta.url).href
  return `url("${url}")`
}

/**
 * 菜品照片名 → 资源 URL（供 <img> 使用）
 * 照片统一放在 src/assets/dishes/，参数为带扩展名的文件名
 */
export function photoUrl(file) {
  if (!file) return ''
  if (/^(https?:)?\/\//.test(file) || file.startsWith('/')) {
    return file
  }
  return new URL(`../assets/dishes/${file}`, import.meta.url).href
}
