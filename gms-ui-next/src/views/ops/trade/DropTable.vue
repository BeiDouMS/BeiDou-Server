<script setup lang="ts">
import { ref } from 'vue'
import { integer, usePage, useTrade, type Page } from './trade'
import TradeIcon from './TradeIcon.vue'

const props = defineProps<{ slug: 'drop' | 'globaldrop' }>()
const global = props.slug === 'globaldrop'
const { t, api, can, invalid, busy, commit } = useTrade(props.slug)
const base = '/drop/v1/'
const suffix = global ? 'GlobalDrop' : 'Drop'
type Filters = { dropperId?: number; dropperName?: string; itemId?: number; itemName?: string; continent?: number; questId?: number }
type Drop = Filters & { id?: number; questName?: string; chance?: number; minimumQuantity?: number; maximumQuantity?: number; comments?: string }
const filter = ref<Filters>({})
let applied: Filters = {}
const { records, pageNo, pageSize, total, loading, failed, reload, resize } = usePage<Drop>(
  (pageNo, pageSize, signal) => api.post<Page<Drop>>(base + 'get' + suffix + 'List', { ...applied, pageNo, pageSize }, { signal }))
function search() {
  if (!can('list')) return
  applied = { ...filter.value }
  reload(1)
}
const draft = ref<Drop>({})
const open = ref(false)
function edit(row?: Drop) {
  if (row && !integer(row.id, 1, Number.MAX_SAFE_INTEGER)) return invalid()
  draft.value = row ? { ...row } : { continent: applied.continent ?? -1, dropperId: applied.dropperId,
    itemId: applied.itemId, minimumQuantity: 1, maximumQuantity: 1, questId: applied.questId ?? 0 }
  open.value = true
}
function describe(row: Drop) {
  return [global ? t('大陆', 'Continent') + ' ' + row.continent : t('怪物', 'Monster') + ' ' + row.dropperId,
    t('物品', 'Item') + ' ' + row.itemId, row.minimumQuantity + '–' + row.maximumQuantity,
    (Number(row.chance) / 10000).toFixed(4) + '%', t('任务', 'Quest') + ' ' + row.questId].join(' · ')
}
function save() {
  const { id, dropperId, continent, itemId, minimumQuantity, maximumQuantity, questId, chance, comments } = draft.value
  if (!(global ? integer(continent, -1) : integer(dropperId, 1)) || !integer(itemId) || !integer(questId) ||
      !integer(minimumQuantity, 1) || !integer(maximumQuantity, minimumQuantity) || !integer(chance, 0, 1000000)) return invalid()
  const body = { id, itemId, minimumQuantity, maximumQuantity, questId, chance, ...(global ? { continent, comments: comments ?? '' } : { dropperId }) }
  const action = id ? t('修改掉落', 'Update drop') + ' #' + id : t('新增掉落', 'Add drop')
  return commit('edit', action + ' · ' + describe(body), () => id ? api.post(base + 'update' + suffix + 'Data', body)
    : api.put(base + 'add' + suffix + 'Data', body), () => { open.value = false; reload() })
}
function remove(row: Drop) {
  if (!integer(row.id, 1, Number.MAX_SAFE_INTEGER)) return invalid()
  return commit('remove', t('删除掉落记录', 'Delete drop') + ' #' + row.id + ' · ' + describe(row),
    () => api.delete(base + 'delete' + suffix + 'Data/' + row.id), () => reload())
}
search()
</script>

<template>
  <section class="page-panel trade-panel" :data-testid="slug">
    <form class="trade-bar" @submit.prevent="search">
      <el-input-number v-if="global" v-model="filter.continent" :controls="false" :min="-1" :precision="0" :placeholder="t('大陆编号', 'Continent')" />
      <template v-else>
        <el-input-number v-model="filter.dropperId" :controls="false" :min="1" :precision="0" :placeholder="t('怪物 ID', 'Monster ID')" />
        <el-input v-model.trim="filter.dropperName" clearable :placeholder="t('怪物名称', 'Monster name')" />
      </template>
      <el-input-number v-model="filter.itemId" :controls="false" :min="0" :precision="0" :placeholder="t('物品 ID', 'Item ID')" />
      <el-input v-model.trim="filter.itemName" clearable :placeholder="t('物品名称', 'Item name')" />
      <el-input-number v-model="filter.questId" :controls="false" :min="0" :precision="0" :placeholder="t('任务 ID', 'Quest ID')" />
      <el-button type="primary" native-type="submit" :loading="loading">{{ t('查询', 'Search') }}</el-button>
      <el-button @click="filter = {}; search()">{{ t('重置', 'Reset') }}</el-button>
      <el-button v-if="can('edit')" :disabled="busy" @click="edit()">{{ t('新增掉落', 'Add drop') }}</el-button>
    </form>
    <div class="trade-sub">{{ t('点击物品或怪物可筛选。物品 0 代表金币，任务 0 表示无任务要求。', 'Select an item or monster to filter. Item 0 means mesos. Quest 0 has no quest requirement.') }}</div>
    <el-alert v-if="failed" :title="t('无法读取掉落，请重新查询', 'Could not load drops. Search again.')" type="error" :closable="false" />
    <el-table v-loading="loading" :data="records" stripe border size="small" row-key="id">
      <el-table-column prop="id" label="ID" width="76" />
      <el-table-column v-if="global" prop="continent" :label="t('大陆', 'Continent')" width="100" />
      <el-table-column v-else :label="t('怪物', 'Monster')" min-width="165">
        <template #default="{ row }"><span class="trade-name"><TradeIcon kind="mob" :id="row.dropperId" />
          <el-link @click="filter.dropperId = row.dropperId; search()">{{ row.dropperName || '—' }} · {{ row.dropperId }}</el-link></span></template>
      </el-table-column>
      <el-table-column :label="t('物品', 'Item')" min-width="190">
        <template #default="{ row }"><span class="trade-name"><TradeIcon :id="row.itemId" />
          <el-link @click="filter.itemId = row.itemId; search()">{{ row.itemId === 0 ? t('金币', 'Mesos') : row.itemName || '—' }} · {{ row.itemId }}</el-link></span></template>
      </el-table-column>
      <el-table-column :label="t('数量', 'Quantity')" width="110"><template #default="{ row }">{{ row.minimumQuantity }} – {{ row.maximumQuantity }}</template></el-table-column>
      <el-table-column :label="t('概率', 'Chance')" width="105"><template #default="{ row }">{{ (row.chance / 10000).toFixed(4) }}%</template></el-table-column>
      <el-table-column :label="t('任务', 'Quest')" min-width="118"><template #default="{ row }">{{ row.questId || '—' }} {{ row.questName }}</template></el-table-column>
      <el-table-column v-if="global" prop="comments" :label="t('备注', 'Notes')" min-width="110" show-overflow-tooltip />
      <el-table-column v-if="can('edit') || can('remove')" :label="t('操作', 'Actions')" width="124" fixed="right">
        <template #default="{ row }">
          <el-button v-if="can('edit')" :disabled="busy" link type="primary" @click="edit(row)">{{ t('编辑', 'Edit') }}</el-button>
          <el-button v-if="can('remove')" :disabled="busy" link type="danger" @click="remove(row)">{{ t('删除', 'Delete') }}</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination small :current-page="pageNo" :page-size="pageSize" :total="total" :pager-count="5" layout="total,sizes,prev,pager,next" @current-change="reload" @size-change="resize" />
    <el-dialog v-model="open" class="trade-dialog" append-to-body :close-on-click-modal="false" :title="draft.id ? t('编辑掉落', 'Edit drop') : t('新增掉落', 'Add drop')">
      <el-form label-position="top" class="trade-form" :disabled="busy">
        <el-form-item v-if="global" :label="t('大陆编号（-1 全部）', 'Continent (−1 for all)')"><el-input-number v-model="draft.continent" :min="-1" :precision="0" /></el-form-item>
        <el-form-item v-else :label="t('怪物 ID', 'Monster ID')"><el-input-number v-model="draft.dropperId" :min="1" :precision="0" /></el-form-item>
        <el-form-item :label="t('物品 ID', 'Item ID')"><el-input-number v-model="draft.itemId" :min="0" :precision="0" /></el-form-item>
        <el-form-item :label="t('最小数量', 'Minimum')"><el-input-number v-model="draft.minimumQuantity" :min="1" :precision="0" /></el-form-item>
        <el-form-item :label="t('最大数量', 'Maximum')"><el-input-number v-model="draft.maximumQuantity" :min="1" :precision="0" /></el-form-item>
        <el-form-item :label="t('任务 ID', 'Quest ID')"><el-input-number v-model="draft.questId" :min="0" :precision="0" /></el-form-item>
        <el-form-item :label="t('概率（百万分之一）', 'Chance per million')">
          <el-input-number v-model="draft.chance" :min="0" :max="1000000" :precision="0" />
          <small v-if="draft.chance != null" class="trade-sub">{{ (draft.chance / 10000).toFixed(4) }}%</small>
        </el-form-item>
        <el-form-item v-if="global" :label="t('备注', 'Notes')" class="full"><el-input v-model="draft.comments" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="busy" @click="open = false">{{ t('取消', 'Cancel') }}</el-button>
        <el-button v-if="can('edit')" type="primary" :loading="busy" @click="save">{{ t('保存', 'Save') }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>
