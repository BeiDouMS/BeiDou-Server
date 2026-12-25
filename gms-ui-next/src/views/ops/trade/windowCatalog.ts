import { computed, ref, shallowRef } from 'vue'
import { integer, rows, useRead, useTrade } from './trade'

export const base = '/windowCashShop/v1/'
export type Category = {
  id: number; parentId?: number | null; name: string; sort: number; enabled: number; isHot: number
  clickType: string; clickParam?: string; legacyTab?: number | null; legacyCategory?: number | null
  gateItemId?: number | null; remark?: string
}
export type Product = {
  itemId: number; price: number; count: number; period: number; gender: number
  name?: string; enabled: number; remark?: string; iconUrl?: string
}
export type Link = { itemId: number; categoryId: number; sort: number; enabled: number }
export type Linked = { item: Product | null; link: Link }
type Group = { category: Category; items: Linked[] }
type Draft = Omit<Category, 'id'> & { id?: number }
type Report = Record<string, unknown>

function flatten(categories: Category[]) {
  const sorted = categories.slice().sort((a, b) => (a.legacyTab ?? Infinity) - (b.legacyTab ?? Infinity) ||
    (a.sort || 0) - (b.sort || 0) || a.id - b.id)
  const byId = new Map(sorted.map(c => [c.id, c]))
  const children = new Map<number, Category[]>()
  const roots: Category[] = []
  for (const c of sorted) {
    const parent = c.parentId && byId.get(c.parentId)
    if (!parent || parent.legacyTab !== c.legacyTab) roots.push(c)
    else {
      const bucket = children.get(parent.id) ?? []
      bucket.push(c)
      children.set(parent.id, bucket)
    }
  }
  const visited = new Set<number>()
  const result: { cat: Category; depth: number }[] = []
  function add(cat: Category, depth: number) {
    if (visited.has(cat.id)) return
    visited.add(cat.id)
    result.push({ cat, depth })
    for (const child of children.get(cat.id) || []) add(child, depth + 1)
  }
  for (const cat of [...roots, ...sorted]) add(cat, 0)
  return result
}

export function useCatalog() {
  const op = useTrade('windowcashshop')
  const { t, api, commit, can, invalid } = op
  const read = useRead<{ categories: Category[]; clicks: string[]; groups: Group[] }>()
  const categories = computed(() => read.data.value?.categories ?? [])
  const tree = computed(() => flatten(categories.value))
  const selectedId = ref<number>()
  const selected = computed(() => categories.value.find(c => c.id === selectedId.value))
  const stock = computed(() => read.data.value?.groups.find(g => g.category.id === selectedId.value)?.items ?? [])
  const selectedItems = ref<number[]>([])
  const editing = ref(false)
  const draft = ref<Draft>({ name: '', clickType: 'SHOW_ITEMS', sort: 0, enabled: 1, isHot: 0 })
  const parents = computed(() => {
    const map = new Map(categories.value.map(c => [c.id, c.parentId]))
    return categories.value.filter(c => {
      const seen = new Set<number>()
      let id: number | null | undefined = c.id
      while (id) {
        if (id === draft.value.id || seen.has(id)) return false
        seen.add(id)
        id = map.get(id)
      }
      return true
    })
  })
  function reload() {
    if (!can('list')) return
    selectedItems.value = []
    void read.load(async signal => {
      const [items, clicks, groups] = await Promise.all([
        api.get<Category[]>(base + 'categories', { signal }), api.get<string[]>(base + 'clickTypes', { signal }),
        api.get<Group[]>(base + 'itemsGrouped', { signal })
      ])
      return { categories: rows(items), clicks: rows(clicks), groups: rows(groups) }
    }, () => {
      if (!selected.value) selectedId.value = tree.value[0]?.cat.id
    })
  }
  function edit(cat?: Category) {
    draft.value = cat ? { ...cat } : { name: '', clickType: 'SHOW_ITEMS', sort: categories.value.length, enabled: 1, isHot: 0 }
    editing.value = true
  }
  function save(src: Draft) {
    const { id, name, parentId, sort, clickType, clickParam, enabled, isHot, legacyTab, legacyCategory, gateItemId, remark } = src
    if (!name?.trim() || !clickType || !integer(sort) || (id != null && !integer(id, 1)) ||
        [legacyTab, legacyCategory, gateItemId].some(n => n != null && !integer(n)) ||
        (parentId && (parentId === id || (editing.value && !parents.value.some(c => c.id === parentId))))) return invalid()
    const payload = { id, name: name.trim(), parentId: parentId || null, sort, clickType, clickParam, enabled, isHot,
      legacyTab: legacyTab ?? null, legacyCategory: legacyCategory ?? null, gateItemId: gateItemId ?? null, remark }
    let saved: Category
    return commit('edit', t('保存分类', 'Save category') + ' · ' + name + ' · ' + clickType + ' · ' + (enabled ? t('启用','Enabled') : t('停用','Disabled')),
      async () => {
        saved = await api.post<Category>(base + 'category/save', payload)
        if (!integer(saved?.id, 1) || (id && saved.id !== id)) throw new Error('Category not confirmed')
      }, () => { editing.value = false; selectedId.value = saved.id; reload() })
  }
  function remove(cat: Category) {
    if (!integer(cat.id, 1)) return invalid()
    if (categories.value.some(c => c.parentId === cat.id)) return invalid(t('请先调整子分类。', 'Move child categories first.'))
    return commit('remove', t('删除分类并影响分类内商品关联', 'Delete category and affect its product links') + ' #' + cat.id + ' ' + cat.name,
      () => api.post(base + 'category/delete', cat.id), reload)
  }
  function move(cat: Category, delta: number) {
    const peerIds = tree.value.map(row => row.cat).filter(c => (c.parentId ?? null) === (cat.parentId ?? null) &&
      (c.legacyTab ?? null) === (cat.legacyTab ?? null)).map(c => c.id)
    const i = peerIds.indexOf(cat.id)
    const j = i + delta
    if (i < 0 || j < 0 || j >= peerIds.length) return invalid(t('已在同级边界', 'No further sibling in this direction'))
    peerIds.splice(j, 0, ...peerIds.splice(i, 1))
    return commit('edit', (delta < 0 ? t('上移','Move up') : t('下移','Move down')) + ' · ' + cat.name + ' · ' + t('重排同级分类','Reorder siblings'),
      () => api.post(base + 'reorderCategories', peerIds), reload)
  }
  const report = shallowRef<Report>()
  const reportTitle = ref('')
  const warning = computed(() => Boolean(report.value && (Number(report.value.skipped) > 0 || Number(report.value.failed) > 0 ||
    report.value.catalogReloaded === false || report.value.xyPlaySkipped || report.value.requested === 0)))
  const reportValues = computed(() => {
    const labels: Record<string, string> = {
      mountIds: t('坐骑','Mounts'), saddleIds: t('鞍具','Saddles'), useIds: t('消耗品','Consumables'), itemCount: t('商品数','Products'),
      size: t('目录大小','Size'), buckets: t('分组','Groups'), total: t('共计','Total'), saved: t('保存','Saved'), linked: t('关联','Linked'),
      unlinkedWrong: t('移除错链','Incorrect links removed'), categoriesCreated: t('新增分类','Categories added'),
      itemsCreated: t('新增商品','Products added'), linksCreated: t('新增关联','Links added'), requested: t('请求','Requested'),
      added: t('新增','Added'), skipped: t('跳过','Skipped'), failed: t('失败','Failed'), updated: t('更新','Updated'),
      filesWritten: t('写入文件','Files written'), catalogSize: t('目录大小','Catalog size')
    }
    const result = report.value ?? {}
    const parts = Object.entries(labels).filter(([key]) => typeof result[key] === 'number').map(([key, label]) => label + ' ' + result[key])
    if (typeof result.catalogReloaded === 'boolean') parts.push(result.catalogReloaded ? t('已重载','Reloaded') : t('未重载','Not reloaded'))
    if (result.xyPlaySkipped) parts.push(t('S9 跳过 XY 玩法入口','XY entry skipped on S9'))
    if (typeof result.message === 'string') parts.push(result.message)
    return parts.join(' · ')
  })
  function execute(action: 'edit' | 'publish', path: string, title: string, data: unknown = {}, after?: () => void) {
    let result: Report
    return commit(action, title, async () => {
      result = await api.post<Report>(base + path, data, { timeout: 600000 })
      if (!result || typeof result !== 'object' || Array.isArray(result)) throw new Error('Missing operation report')
    }, () => {
      reportTitle.value = title
      report.value = result
      after?.()
      reload()
    }, false)
  }
  reload()
  return { ...op, read, categories, tree, selectedId, selected, stock, selectedItems, editing, draft, parents,
    reload, edit, save, remove, move, report, reportTitle, warning, reportValues, execute }
}
