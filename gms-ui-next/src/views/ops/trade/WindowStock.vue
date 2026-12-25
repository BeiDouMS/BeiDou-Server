<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { sessionRevision } from '@maple/utils/auth'
import { base, type Category, type Linked, type Link, type Product } from './windowCatalog'
import { useTrade, integer, rows, useRead } from './trade'
import TradeIcon from './TradeIcon.vue'

type Inspection = { serverOk: boolean; clientOk: boolean; clientSkipped: boolean; messages: string[] }
type Choice = { itemId: number; name?: string }
type Import = { categoryId: number; itemIds: number[]; price: number; requireClient: boolean }
const props = defineProps<{ category: Category; stock: Linked[] }>()
const emit = defineEmits<{ selection: [ids: number[]]; reload: []; import: [description: string, data: Import] }>()
const { can, t, api, busy, invalid, commit } = useTrade('windowcashshop')
const page = ref(1)
const size = ref(20)
const sizes = [20,50,100,200]
const table = computed(() => props.stock.slice((page.value - 1) * size.value, page.value * size.value))
const idOf = (row: Linked) => String(row.link.itemId)
const selection = (list: Linked[]) => emit('selection', list.map(row => row.link.itemId))
const editing = ref(false)
const existing = ref(false)
const inspection = useRead<Inspection>()
const requireClient = ref(false)
const draft = ref<Product>({ itemId: 0, price: 0, count: 1, period: 0, gender: 0, enabled: 1 })
const linkSort = ref(0)
const linkEnabled = ref(1)
const incomplete = ref<number>()
const productFields = computed(() => ({
  price: t('价格','Price'), count: t('数量','Quantity'), period: t('有效期（天）','Days'), gender: t('性别编码','Gender code')
}))
function edit(row?: Linked) {
  const src = row?.item
  if (row && (!src || row.link.itemId !== src.itemId)) return invalid()
  draft.value = { itemId: src?.itemId ?? 0, price: src?.price ?? 0, count: src?.count ?? 1, period: src?.period ?? 0,
    gender: src?.gender ?? 0, name: src?.name ?? '', enabled: src?.enabled ?? 1, iconUrl: src?.iconUrl, remark: src?.remark ?? '' }
  existing.value = !!row
  linkSort.value = row?.link.sort ?? props.stock.length
  linkEnabled.value = row?.link.enabled ?? 1
  requireClient.value = false
  inspection.clear()
  editing.value = true
}
watch(() => draft.value.itemId, () => inspection.clear(), { flush: 'sync' })
function checkAsset() {
  if (!integer(draft.value.itemId, 1)) return invalid()
  void inspection.load(signal => api.get<Inspection>(base + 'item/checkAsset/' + draft.value.itemId, { signal }))
}
function save() {
  const data = { ...draft.value, name: draft.value.name?.trim() || undefined }
  const link: Link = { itemId: data.itemId, categoryId: props.category.id, sort: linkSort.value, enabled: linkEnabled.value }
  if (!integer(data.itemId, 1) || !integer(data.price) || !integer(data.count, 1) ||
      !integer(data.gender) || !integer(data.period) || !integer(link.sort)) return invalid()
  const revision = sessionRevision()
  const message = t('保存共享商品并关联到','Save shared product and link to') + ' #' + props.category.id + ' ' + props.category.name +
    ' · #' + data.itemId + ' · ' + t('价格','Price') + ' ' + data.price + ' × ' + data.count +
    t('。相同 ID 的商品会被覆盖，影响其他分类。', '. Overwrites this product in every category.')
  return commit('edit', message, async () => {
    const saved = await api.post<Product>(base + 'item/save', data, { params: { requireClient: requireClient.value } })
    if (revision !== sessionRevision() || !can('edit') || saved?.itemId !== data.itemId) throw new Error('Product not confirmed')
    incomplete.value = data.itemId
    await api.post(base + 'link', link)
    incomplete.value = undefined
  }, () => { editing.value = false; emit('reload') })
}
function updateLink(row: Linked, unlink: boolean) {
  const { itemId, categoryId, sort, enabled } = row.link
  if (!integer(itemId, 1) || categoryId !== props.category.id) return invalid()
  const effect = unlink ? t('解除关联，不删除商品','Unlink without deleting product') : enabled ? t('停用关联','Disable link') : t('启用关联','Enable link')
  const message = props.category.name + ' · #' + itemId + ' · ' + effect
  return commit(unlink ? 'remove' : 'edit', message, () => unlink ? api.post(base + 'unlink', { categoryId, itemId })
    : api.post(base + 'link', { categoryId, itemId, sort, enabled: enabled ? 0 : 1 }), () => emit('reload'))
}

const importing = ref(false)
const options = useRead<Choice[]>()
const minId = ref<number>(1000000)
const maxId = ref<number>(1005000)
const keyword = ref('')
const selected = ref<number[]>([])
const price = ref(0)
const cursor = ref(1)
const limit = ref(20)
const choices = computed(() => options.data.value?.slice((cursor.value - 1) * limit.value, cursor.value * limit.value) ?? [])
const choose = (list: Choice[]) => { selected.value = list.map(c => c.itemId) }
function browse() {
  if (!integer(minId.value, 1, 2147483646) || !integer(maxId.value, minId.value, 2147483646) || maxId.value - minId.value > 20000) {
    return invalid(t('起止 ID 的差值必须在 0 至 20000 之间','ID range must span 0 to 20,000'))
  }
  const query = { minId: minId.value, maxId: maxId.value, keyword: keyword.value.trim() }
  cursor.value = 1
  selected.value = []
  void options.load(async signal => rows(await api.post<Choice[]>(base + 'browseItems', query, { signal })))
}
function importProducts() {
  const itemIds = [...selected.value]
  if (!integer(price.value) || !itemIds.length || itemIds.some(n => !integer(n, 1))) return invalid()
  const message = t('批量导入','Import products') + ' · ' + props.category.name + ' × ' + itemIds.length + ' · ' + t('统一价','Unit price') + ' ' + price.value +
    t('。已有商品也会重设价格、数量、性别和期限并启用。', '. Resets price, quantity, gender and period even for existing products and enables them.')
  emit('import', message, { categoryId: props.category.id, itemIds, price: price.value, requireClient: requireClient.value })
}
</script>

<template>
  <div class="trade-bar">
    <el-button v-if="can('edit')" type="primary" :disabled="busy" @click="edit()">{{ t('新增商品','Add product') }}</el-button>
    <el-button v-if="can('edit')" :disabled="busy" @click="options.clear(); selected=[]; requireClient=false; importing=true">{{ t('批量导入','Bulk import') }}</el-button>
    <span class="trade-sub">{{ t('共计','Total') }} {{ stock.length }} · {{ t('修改后可热重载生效','Reload to apply changes') }}</span>
  </div>
  <el-table :data="table" border stripe :row-key="idOf" @selection-change="selection">
    <el-table-column v-if="can('publish')" type="selection" reserve-selection width="42" />
    <el-table-column :label="t('商品','Product')" min-width="175">
      <template #default="{ row }">
        <span class="trade-name"><TradeIcon :id="row.link.itemId" />{{ row.item?.name || '—' }}</span>
        <div class="trade-sub">#{{ row.link.itemId }} · {{ row.item?.enabled ? t('启用','Enabled') : t('停用','Disabled') }}</div>
      </template>
    </el-table-column>
    <el-table-column :label="t('价格 / 数量','Price / Qty')" min-width="100"><template #default="{row}">{{ row.item?.price }} / {{ row.item?.count }}</template></el-table-column>
    <el-table-column :label="t('天数 / 性别','Days / Gender')" min-width="105"><template #default="{row}">{{ row.item?.period }} / {{ row.item?.gender }}</template></el-table-column>
    <el-table-column :label="t('关联 / 排序','Link / Order')" min-width="108"><template #default="{row}">{{ row.link.enabled ? t('启用','On') : t('停用','Off') }} / {{ row.link.sort }}</template></el-table-column>
    <el-table-column v-if="can('edit') || can('remove')" :label="t('操作','Actions')" min-width="215">
      <template #default="{row}">
        <el-button v-if="can('edit')" link type="primary" :disabled="busy || !row.item" @click="edit(row as Linked)">{{ t('编辑商品','Edit') }}</el-button>
        <el-button v-if="can('edit')" link :disabled="busy" @click="updateLink(row as Linked,false)">{{ row.link.enabled ? t('停用关联','Disable link') : t('启用关联','Enable link') }}</el-button>
        <el-button v-if="can('remove')" link type="danger" :disabled="busy" @click="updateLink(row as Linked,true)">{{ t('解除关联','Unlink') }}</el-button>
      </template>
    </el-table-column>
  </el-table>
  <el-pagination v-model:current-page="page" v-model:page-size="size" :page-sizes="sizes" :total="stock.length" layout="sizes,prev,pager,next" :pager-count="5" small />
  <el-dialog v-model="editing" class="trade-dialog" :title="t('商品设置','Product settings') + ' · ' + category.name" append-to-body
    :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy">
    <el-alert v-if="incomplete && !busy" type="warning" :closable="false" :title="'#' + incomplete + ' ' + t('商品已保存，分类关联结果待核对。请关闭并刷新。','Saved. Link not confirmed. Close and refresh before retrying.')" />
    <el-form :disabled="busy" label-position="top" class="trade-form">
      <el-form-item :label="t('商品 ID','Product ID')"><el-input-number v-model="draft.itemId" :min="1" :controls="false" :disabled="existing" @change="checkAsset" /></el-form-item>
      <el-form-item :label="t('名称（留空自动读取）','Name (auto if empty)')"><el-input v-model="draft.name" /></el-form-item>
      <el-form-item class="full">
        <el-button :loading="inspection.loading.value" @click="checkAsset">{{ t('检查资源','Check assets') }}</el-button>
        <span v-if="inspection.data.value" class="trade-sub">
          {{ t('服务端','Server') }} {{ inspection.data.value.serverOk ? '✓' : '×' }} ·
          {{ t('客户端','Client') }} {{ inspection.data.value.clientSkipped ? t('跳过','Skipped') : inspection.data.value.clientOk ? '✓' : '×' }}
          {{ inspection.data.value.messages?.join(' · ') }}
        </span>
        <span v-if="inspection.failed.value">{{ t('检查失败','Check failed') }}</span>
      </el-form-item>
      <el-form-item v-for="(label,key) in productFields" :key="key" :label="label"><el-input-number v-model="draft[key]" :min="key === 'count' ? 1 : 0" /></el-form-item>
      <el-form-item :label="t('分类内排序','Link order')"><el-input-number v-model="linkSort" :min="0" /></el-form-item>
      <el-form-item :label="t('备注','Notes')"><el-input v-model="draft.remark" /></el-form-item>
      <el-form-item class="full">
        <el-checkbox v-model="draft.enabled" :true-value="1" :false-value="0">{{ t('商品启用','Product enabled') }}</el-checkbox>
        <el-checkbox v-model="linkEnabled" :true-value="1" :false-value="0">{{ t('分类内启用','Link enabled') }}</el-checkbox>
        <el-checkbox v-model="requireClient">{{ t('校验客户端资源（可用时）','Check client assets if available') }}</el-checkbox>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="busy" @click="editing=false">{{ t('取消','Cancel') }}</el-button>
      <el-button v-if="can('edit')" type="primary" :loading="busy" :disabled="!!incomplete || inspection.loading.value" @click="save">{{ t('保存并关联','Save and link') }}</el-button>
    </template>
  </el-dialog>
  <el-dialog v-model="importing" class="trade-dialog wide" :title="t('批量导入','Bulk import') + ' · ' + category.name" append-to-body
    :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy">
    <form class="trade-bar" @submit.prevent="browse">
      <el-input-number v-model="minId" :min="1" :controls="false" :aria-label="t('起始 ID','Min ID')" />
      <el-input-number v-model="maxId" :min="1" :controls="false" :aria-label="t('结束 ID','Max ID')" />
      <el-input v-model="keyword" :placeholder="t('名称或 ID','Name or ID')" clearable />
      <el-button native-type="submit" :loading="options.loading.value" :disabled="busy">{{ t('查询','Search') }}</el-button>
      <span class="trade-sub">{{ t('最多显示 500 项','Up to 500 matches') }}</span>
    </form>
    <el-alert v-if="options.failed.value" :closable="false" type="error" :title="t('查询失败','Search failed')" />
    <el-table v-if="options.data.value" :data="choices" row-key="itemId" border max-height="320" @selection-change="choose">
      <el-table-column type="selection" reserve-selection width="45" />
      <el-table-column label="ID" prop="itemId" width="110" />
      <el-table-column :label="t('商品名称','Product')"><template #default="{row}"><span class="trade-name"><TradeIcon :id="row.itemId" />{{ row.name }}</span></template></el-table-column>
    </el-table>
    <el-pagination v-model:current-page="cursor" v-model:page-size="limit" :page-sizes="sizes" :total="options.data.value?.length || 0" layout="sizes,prev,pager,next" :pager-count="5" small />
    <div class="trade-bar">
      <span>{{ t('统一价','Unit price') }}</span><el-input-number v-model="price" :min="0" :disabled="busy" />
      <el-checkbox v-model="requireClient" :disabled="busy">{{ t('校验客户端资源（可用时）','Check client assets if available') }}</el-checkbox>
    </div>
    <template #footer>
      <el-button :disabled="busy" @click="importing=false">{{ t('取消','Cancel') }}</el-button>
      <el-button v-if="can('edit')" type="primary" :disabled="!selected.length" :loading="busy" @click="importProducts">{{ t('导入所选','Import selected') }} ({{ selected.length }})</el-button>
    </template>
  </el-dialog>
</template>
