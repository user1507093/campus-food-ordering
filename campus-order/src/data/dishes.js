/**
 * 菜品数据（阶段 0-4 的 mock 数据源；阶段 5 起由 src/api 提供）
 *
 * dish 结构（开发文档 5.1）：
 * { id, name, desc, price, category, image, photo }
 * - category: 'rice' 米饭 | 'noodle' 面食 | 'side' 小菜
 * - image: 图标文件名（src/assets/icons/ 下，不含 .svg），无照片时的占位
 * - photo: 实拍图文件名（src/assets/dishes/ 下，含扩展名），优先展示
 */
export const dishes = [
  {
    id: 1,
    name: '鱼香茄子饭',
    desc: '鱼香茄子 · 清蒸米饭',
    price: 12,
    category: 'rice',
    image: '正餐',
    photo: 'yuxiang.jpg',
  },
  {
    id: 2,
    name: '番茄鸡蛋面',
    desc: '鲜番茄 · 鸡蛋 · 手工面',
    price: 10,
    category: 'noodle',
    image: '菜谱-1',
    photo: 'fanqie.jpg',
  },
  {
    id: 3,
    name: '照烧鸡腿饭',
    desc: '照烧鸡腿 · 西兰花 · 米饭',
    price: 16,
    category: 'rice',
    image: '菜谱-2',
    photo: 'jitui.jpg',
  },
  {
    id: 4,
    name: '蒜蓉小青菜',
    desc: '时令青菜 · 新鲜蒜蓉',
    price: 5,
    category: 'side',
    image: '零食',
    photo: 'qingcai.jpg',
  },
]

/** 分类筛选（顺序即参考图顺序） */
export const categories = [
  { key: 'all', label: '全部' },
  { key: 'rice', label: '米饭' },
  { key: 'noodle', label: '面食' },
  { key: 'side', label: '小菜' },
]
