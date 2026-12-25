<script setup lang="ts">
import { computed, ref } from 'vue'
import { integer, rows, usePage, useRead, useTrade, type Page } from './trade'
import TradeIcon from './TradeIcon.vue'
defineOptions({ name: 'TradeCashShop' })
const { t, api, can, busy, invalid, commit } = useTrade('cashshop')
type Category = { id: number; name: string; subId: number; subName: string }
const fields = [
  ['price', '价格', 'Price'], ['count', '数量', 'Quantity'], ['period', '有效期（天）', 'Days'],
  ['priority', '优先级', 'Priority'], ['bonus', '赠品标记', 'Bonus'], ['maplePoint', '抵用券', 'Maple points'],
  ['meso', '金币', 'Mesos'], ['forPremiumUser', '会员限定', 'Premium only'], ['limit', '限购数', 'Limit'],
  ['pbCash', '点券限制', 'PB cash'], ['pbPoint', '抵用券限制', 'PB points'], ['pbGift', '赠送限制', 'PB gift'],
  ['packageSn', '礼包 SN', 'Package SN']
] as const
type Field = typeof fields[number][0]
type Form = { sn: number; itemId: number; commodityGender?: number; clz?: number; onSale: number } & Partial<Record<Field, number>>
type Commodity = Omit<Form, 'commodityGender'> & { itemName?: string; gender?: number; defaultGender?: number; defaultClz?: number; defaultOnSale?: number } &
  Partial<Record<`default${Capitalize<Field>}`, number>>
function original(key: Field) {
  const name = ('default' + key[0].toUpperCase() + key.slice(1)) as `default${Capitalize<Field>}`
  return row.value?.[name] ?? '—'
}
function formOf(item: Commodity): Form {
  const form: Form = { sn: item.sn, itemId: item.itemId, onSale: item.onSale ? 1 : 0, commodityGender: item.gender, clz: item.clz }
  for (const [key] of fields) form[key] = item[key]
  return form
}
const base = '/cashShop/v1/'
const categories = useRead<Category[]>()
const primary = ref<number>()
const secondary = ref<number>()
const itemId = ref<number>()
const state = ref<'all' | 'on' | 'off'>('all')
const main = computed(() => [...new Map(categories.data.value?.filter(c => c.id !== 8).map(c => [c.id, c])).values()])
const children = computed(() => categories.data.value?.filter(c => c.id === primary.value) ?? [])
const selected = ref<Commodity[]>([])
const page = usePage<Commodity>((pageNo, pageSize, signal) => {
  selected.value = []
  return api.post<Page<Commodity>>(base + 'getCommodityByCategory', {
    id: primary.value, subId: secondary.value, itemId: itemId.value, pageNo, pageSize,
    onSale: state.value === 'all' ? undefined : state.value === 'on'
  }, { signal })
}, 10)
function search() {
  if (can('list') && primary.value != null && secondary.value != null) page.reload(1)
}
function chooseMain() {
  secondary.value = children.value[0]?.subId
  page.clear()
  search()
}
function init() {
  if (!can('list')) return
  page.clear()
  void categories.load(async signal => rows(await api.get<Category[]>(base + 'getAllCategoryList', { signal })), () => {
    primary.value = main.value[0]?.id
    chooseMain()
  })
}
const tags = ['NEW', 'SALE', 'HOT', 'EVENT']
const genders = computed(() => [t('男', 'Male'), t('女', 'Female'), t('通用', 'Any')])
const row = ref<Commodity>()
const draft = ref<Form>({ sn: 0, itemId: 0, onSale: 0 })
const open = ref(false)
const batch = ref(false)
const kind = ref<'价格' | '数量' | '有效期'>('价格')
const value = ref<number>()
function edit(item: Commodity) {
  row.value = item
  draft.value = formOf(item)
  open.value = true
}
function save() {
  const data = { ...draft.value }
  if (!integer(data.sn, 1) || !integer(data.itemId, 1)) return invalid()
  if (data.onSale && (!integer(data.price) || !integer(data.count, 1, 32767) ||
      fields.some(([key]) => data[key] != null && !integer(data[key], -2147483648)))) return invalid()
  const message = data.onSale ? t('上架或更新商品', 'List or update') + ' · ' + data.price + ' × ' + data.count
    : t('下架并清除此商品的自定义配置', 'Delist and erase custom settings for this item')
  return commit('publish', 'SN ' + data.sn + ' / ' + data.itemId + ' · ' + message,
    () => api.post(base + (data.onSale ? 'onSale' : 'offSale'), data), () => { open.value = false; page.reload() })
}
function publishBatch() {
  const data = selected.value.map(formOf)
  if (!data.length || !integer(value.value, kind.value === '数量' ? 1 : 0, kind.value === '数量' ? 32767 : 2147483647)
      || data.some(item => !integer(item.sn, 1) || !integer(item.itemId, 1))) return invalid()
  const body = { type: kind.value, value: value.value, data }
  const label = kind.value === '价格' ? t('价格', 'Price') : kind.value === '数量' ? t('数量', 'Quantity') : t('有效期（天）', 'Days')
  return commit('publish', t('全部上架', 'List all') + ' · ' + label + ' = ' + value.value + ' · SN ' + data.map(item => item.sn).join(', '),
    () => api.post(base + 'batchOnSale', body), () => { batch.value = false; page.reload() })
}
init()
</script>

<template>
  <section class="page-panel trade-panel" data-testid="cashshop">
    <form class="trade-bar" @submit.prevent="search">
      <el-select v-model="primary" :placeholder="t('主分类', 'Category')" @change="chooseMain">
        <el-option v-for="c in main" :key="c.id" :value="c.id" :label="c.name || String(c.id)" />
      </el-select>
      <el-select v-model="secondary" :placeholder="t('子分类', 'Subcategory')" @change="search">
        <el-option v-for="c in children" :key="c.subId" :value="c.subId" :label="c.subName || String(c.subId)" />
      </el-select>
      <el-select v-model="state" @change="search">
        <el-option value="all" :label="t('全部商品', 'All listings')" />
        <el-option value="on" :label="t('已上架', 'Listed')" /><el-option value="off" :label="t('已下架', 'Delisted')" />
      </el-select>
      <el-input-number v-model="itemId" :min="1" :controls="false" :precision="0" :placeholder="t('物品 ID', 'Item ID')" />
      <el-button native-type="submit" type="primary" :loading="page.loading.value">{{ t('查询', 'Search') }}</el-button>
      <el-button @click="state = 'all'; itemId = undefined; init()">{{ t('重置', 'Reset') }}</el-button>
      <el-button v-if="can('publish')" :disabled="!selected.length || busy" @click="value = undefined; batch = true">{{ t('批量上架', 'List selected') }} ({{ selected.length }})</el-button>
    </form>
    <el-alert v-if="page.failed.value || categories.failed.value" type="error" :closable="false" :title="t('商城读取失败，请重置后再试', 'Could not read the shop. Reset to retry.')" />
    <el-table v-loading="categories.loading.value || page.loading.value" row-key="sn" :data="page.records.value" stripe border size="small" @selection-change="selected = $event">
      <el-table-column v-if="can('publish')" type="selection" width="42" />
      <el-table-column prop="sn" label="SN" width="115" />
      <el-table-column :label="t('商品', 'Item')" min-width="192">
        <template #default="{ row: item }"><span class="trade-name"><TradeIcon :id="item.itemId" />{{ item.itemName }} · {{ item.itemId }}</span></template>
      </el-table-column>
      <el-table-column v-for="[key, zh, en] in fields.slice(0, 4)" :key="key" :prop="key" :label="t(zh, en)" width="94" />
      <el-table-column :label="t('性别', 'Gender')" width="85"><template #default="{ row: item }">{{ genders[item.gender] ?? '—' }}</template></el-table-column>
      <el-table-column :label="t('标记', 'Tag')" width="78"><template #default="{ row: item }">{{ tags[item.clz] ?? '—' }}</template></el-table-column>
      <el-table-column :label="t('状态', 'Status')" width="94"><template #default="{ row: item }">
        <el-tag :type="item.onSale ? 'success' : 'info'">{{ item.onSale ? t('已上架', 'Listed') : t('已下架', 'Delisted') }}</el-tag>
      </template></el-table-column>
      <el-table-column fixed="right" :label="t('操作', 'Action')" width="90"><template #default="{ row: item }">
        <el-button link type="primary" :disabled="busy" @click="edit(item as Commodity)">{{ can('publish') ? t('编辑', 'Edit') : t('详情', 'Details') }}</el-button>
      </template></el-table-column>
    </el-table>
    <el-pagination small :current-page="page.pageNo.value" :total="page.total.value" :page-size="10" :pager-count="5" layout="total,prev,pager,next" @current-change="page.reload" />
    <el-dialog v-model="open" class="trade-dialog" append-to-body :close-on-click-modal="false" :title="'SN ' + draft.sn + ' · ' + (row?.itemName || draft.itemId)">
      <el-alert v-if="!draft.onSale" type="warning" :closable="false" :title="t('保存下架会清除商品自定义配置。', 'Saving as delisted removes custom settings.')" />
      <el-form class="trade-form" label-position="top" :disabled="busy || !can('publish')">
        <el-form-item :label="t('上架', 'Listed')"><el-switch v-model="draft.onSale" :active-value="1" :inactive-value="0" /></el-form-item>
        <el-form-item :label="t('物品 ID', 'Item ID')"><el-input-number v-model="draft.itemId" disabled /></el-form-item>
        <el-form-item v-for="[key, zh, en] in fields" :key="key" :label="t(zh,en) + ' · ' + t('默认 ', 'Default ') + original(key)">
          <el-input-number v-model="draft[key]" :precision="0" :max="key === 'count' ? 32767 : 2147483647" controls-position="right" />
        </el-form-item>
        <el-form-item :label="t('性别', 'Gender')"><el-select v-model="draft.commodityGender"><el-option v-for="(g,i) in genders" :key="i" :label="g" :value="i" /></el-select></el-form-item>
        <el-form-item :label="t('标记', 'Tag')"><el-select v-model="draft.clz" clearable><el-option v-for="(tag,i) in tags" :key="i" :label="tag" :value="i" /></el-select></el-form-item>
      </el-form>
      <template #footer><el-button :disabled="busy" @click="open = false">{{ t('取消', 'Cancel') }}</el-button>
        <el-button v-if="can('publish')" type="primary" :loading="busy" @click="save">{{ t('保存', 'Save') }}</el-button></template>
    </el-dialog>
    <el-dialog class="trade-dialog" v-model="batch" append-to-body :title="t('批量上架', 'List selected items')" :close-on-click-modal="false">
      <p>SN {{ selected.map(item => item.sn).join(', ') }}</p>
      <el-form class="trade-form" label-position="top" :disabled="busy">
        <el-form-item :label="t('统一修改', 'Field')"><el-select v-model="kind">
          <el-option value="价格" :label="t('价格','Price')" /><el-option value="数量" :label="t('数量','Quantity')" />
          <el-option value="有效期" :label="t('有效期（天）','Days')" />
        </el-select></el-form-item>
        <el-form-item :label="t('新值', 'New value')"><el-input-number v-model="value" :min="kind === '数量' ? 1 : 0" :precision="0" /></el-form-item>
      </el-form>
      <template #footer><el-button :disabled="busy" @click="batch = false">{{ t('取消','Cancel') }}</el-button>
        <el-button v-if="can('publish')" type="primary" :loading="busy" @click="publishBatch">{{ t('上架','List items') }}</el-button></template>
    </el-dialog>
  </section>
</template>
