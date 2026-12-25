<script setup lang="ts">
import { ref } from 'vue'
import { integer, usePage, useTrade, type Page } from './trade'
import TradeIcon from './TradeIcon.vue'

defineOptions({ name: 'TradeNpcShop' })
type Shop = { shopId: number; npcId: number; npcName?: string }
type Filters = Partial<Shop> & { itemId?: number; itemName?: string }
type Stock = { id?: number; shopId: number; itemId?: number; itemName?: string; itemDesc?: string; price: number; pitch: number; position: number }
const { api, can, t, busy, invalid, commit } = useTrade('npcshop')
const filter = ref<Filters>({})
const shop = ref<Shop>()
const draft = ref<Stock>({ shopId: 0, price: 0, pitch: 0, position: 1 })
const open = ref(false)
let applied: Filters = {}
const base = '/shop/v1/'
const shops = usePage<Shop>((pageNo, pageSize, signal) =>
  api.post<Page<Shop>>(base + 'getShopList', { ...applied, pageNo, pageSize, onlyTotal: false, notPage: false }, { signal }))
const items = usePage<Stock>((pageNo, pageSize, signal) => api.post<Page<Stock>>(base + 'getShopItemList',
  { shopId: shop.value?.shopId, pageNo, pageSize, onlyTotal: false, notPage: false }, { signal }))
function search() {
  if (!can('list')) return
  applied = { ...filter.value }
  shops.reload(1)
}
function inspect(row: Shop) {
  if (!integer(row.shopId, 1, Number.MAX_SAFE_INTEGER)) return invalid()
  shop.value = row
  items.reload(1)
}
function edit(row?: Stock) {
  if (!shop.value || (row && (!integer(row.id, 1, Number.MAX_SAFE_INTEGER) || shop.value.shopId !== row.shopId))) return invalid()
  draft.value = row ? { ...row } : { shopId: shop.value.shopId, price: 0, pitch: 0, position: 1 }
  open.value = true
}
function save() {
  const { id, shopId, itemId, price, pitch, position } = draft.value
  if (shop.value?.shopId !== shopId || !integer(itemId, 1) || !integer(price) || !integer(pitch) || !integer(position)) return invalid()
  const body = { id, shopId, itemId, price, pitch, position }
  const desc = [id ? t('修改商品', 'Update item') + ' #' + id : t('新增商品', 'Add item'), t('商店', 'Shop') + ' ' + shopId,
    t('物品', 'Item') + ' ' + itemId, t('价格', 'Price') + ' ' + price, t('兑换数量', 'Pitch') + ' ' + pitch, t('位置', 'Position') + ' ' + position]
  return commit('edit', desc.join(' · '), () => id ? api.post(base + 'updateShopItem', body) : api.put(base + 'addShopItem', body),
    () => { open.value = false; items.reload() })
}
function remove(row: Stock) {
  if (!integer(row.id, 1, Number.MAX_SAFE_INTEGER) || row.shopId !== shop.value?.shopId) return invalid()
  return commit('remove', t('从商店移除商品', 'Remove shop item') + ' #' + row.id + ' · ' + row.shopId + ' / ' + row.itemId + ' ' + (row.itemName ?? ''),
    () => api.delete(base + 'deleteShopItem/' + row.id), () => items.reload())
}
search()
</script>

<template>
  <section class="page-panel trade-panel" data-testid="npcshop">
    <template v-if="!shop">
      <form class="trade-bar" @submit.prevent="search">
        <el-input-number v-model="filter.shopId" :placeholder="t('商店 ID', 'Shop ID')" :controls="false" :min="1" :precision="0" />
        <el-input-number v-model="filter.npcId" placeholder="NPC ID" :controls="false" :min="1" :precision="0" />
        <el-input v-model.trim="filter.npcName" :placeholder="t('NPC 名称', 'NPC name')" clearable />
        <el-input-number v-model="filter.itemId" :placeholder="t('物品 ID', 'Item ID')" :controls="false" :min="1" :precision="0" />
        <el-input v-model.trim="filter.itemName" :placeholder="t('物品名称', 'Item name')" clearable />
        <el-button type="primary" native-type="submit">{{ t('查询', 'Search') }}</el-button>
        <el-button @click="filter = {}; search()">{{ t('重置', 'Reset') }}</el-button>
      </form>
      <el-alert v-if="shops.failed.value" type="error" :title="t('商店读取失败，请重新查询', 'Could not read shops. Search again.')" :closable="false" />
      <el-table v-loading="shops.loading.value" :data="shops.records.value" row-key="shopId" size="small" stripe border>
        <el-table-column prop="shopId" :label="t('商店 ID', 'Shop ID')" width="120" />
        <el-table-column prop="npcId" label="NPC ID" width="130" />
        <el-table-column :label="t('NPC 名称', 'NPC name')" min-width="160"><template #default="{ row }">
          <span class="trade-name"><TradeIcon :id="row.npcId" kind="npc" />{{ row.npcName || '—' }}</span>
        </template></el-table-column>
        <el-table-column width="128" :label="t('操作', 'Actions')" fixed="right"><template #default="{ row }">
          <el-button type="primary" link @click="inspect(row as Shop)">{{ t('查看商品', 'View stock') }}</el-button>
        </template></el-table-column>
      </el-table>
      <el-pagination small :current-page="shops.pageNo.value" :page-size="shops.pageSize.value" :page-sizes="[7,14,20,35,70]"
        :total="shops.total.value" layout="total,sizes,prev,pager,next" :pager-count="5" @current-change="shops.reload" @size-change="shops.resize" />
    </template>
    <template v-else>
      <div class="trade-bar">
        <el-button :disabled="busy" @click="shop = undefined; items.clear(); shops.reload()">{{ t('返回商店', 'Back to shops') }}</el-button>
        <h3>#{{ shop.shopId }} · {{ shop.npcName || shop.npcId }}</h3>
        <el-button @click="items.reload()">{{ t('刷新', 'Refresh') }}</el-button>
        <el-button v-if="can('edit')" :disabled="busy" type="primary" @click="edit()">{{ t('新增商品', 'Add item') }}</el-button>
      </div>
      <el-alert v-if="items.failed.value" type="error" :title="t('商品读取失败，请刷新', 'Could not read stock. Refresh to retry.')" :closable="false" />
      <el-table v-loading="items.loading.value" :data="items.records.value" row-key="id" size="small" stripe border>
        <el-table-column prop="id" label="ID" width="86" />
        <el-table-column :label="t('商品', 'Item')" min-width="190"><template #default="{ row }">
          <span class="trade-name"><TradeIcon :id="row.itemId" />{{ row.itemName || '—' }} · {{ row.itemId }}</span>
        </template></el-table-column>
        <el-table-column prop="itemDesc" :label="t('说明', 'Description')" show-overflow-tooltip min-width="140" />
        <el-table-column prop="price" :label="t('价格', 'Price')" width="108" />
        <el-table-column prop="pitch" :label="t('兑换数量', 'Pitch')" width="96" />
        <el-table-column prop="position" :label="t('位置', 'Position')" width="90" />
        <el-table-column v-if="can('edit') || can('remove')" width="120" :label="t('操作', 'Actions')" fixed="right">
          <template #default="{ row }">
            <el-button v-if="can('edit')" :disabled="busy" link type="primary" @click="edit(row as Stock)">{{ t('编辑', 'Edit') }}</el-button>
            <el-button v-if="can('remove')" :disabled="busy" link type="danger" @click="remove(row as Stock)">{{ t('删除', 'Delete') }}</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination small :current-page="items.pageNo.value" :page-size="items.pageSize.value" :page-sizes="[7,14,20,35,70]"
        :total="items.total.value" layout="total,sizes,prev,pager,next" :pager-count="5" @current-change="items.reload" @size-change="items.resize" />
    </template>
    <el-dialog class="trade-dialog" v-model="open" :title="draft.id ? t('编辑商品', 'Edit item') : t('新增商品', 'Add item')" append-to-body :close-on-click-modal="false">
      <el-form class="trade-form" label-position="top" :disabled="busy">
        <el-form-item :label="t('物品 ID', 'Item ID')"><el-input-number v-model="draft.itemId" :min="1" :precision="0" /></el-form-item>
        <el-form-item :label="t('价格', 'Price')"><el-input-number v-model="draft.price" :min="0" :precision="0" /></el-form-item>
        <el-form-item :label="t('兑换数量', 'Pitch')"><el-input-number v-model="draft.pitch" :min="0" :precision="0" /></el-form-item>
        <el-form-item :label="t('位置', 'Position')"><el-input-number v-model="draft.position" :min="0" :precision="0" /></el-form-item>
      </el-form>
      <template #footer><el-button :disabled="busy" @click="open = false">{{ t('取消', 'Cancel') }}</el-button>
        <el-button v-if="can('edit')" type="primary" :loading="busy" @click="save">{{ t('保存', 'Save') }}</el-button></template>
    </el-dialog>
  </section>
</template>
