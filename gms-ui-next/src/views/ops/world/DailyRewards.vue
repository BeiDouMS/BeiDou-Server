<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useWorld } from './world'

type Grant = { itemId: number; qty: number }
type Day = {
  id?: number; day: number; mesos: number; remark?: string; itemId?: number; itemName?: string
  iconItemId?: number; count?: number; grantsJson?: string
}
type Status = { loaded: boolean; dbBacked: boolean; dayCount: number }
const p = defineProps<{ slug: 'dailycheckinconfig' | 'dailygiftconfig' }>()
const checkin = p.slug === 'dailycheckinconfig'
const base = checkin ? '/dailyCheckinConfig/v1/' : '/dailyGiftConfig/v1/'
const { t, can, api, write, writing, query } = useWorld(p.slug)
const { result, loading, load, failed } = query(() => api.get<Day[]>(base + 'list'))
const title = computed(() => checkin ? t('每日签到', 'Daily check-in') : t('每日礼包', 'Daily gifts'))
const status = ref<Status>()
const rows = ref<Day[]>([])
const disabled = computed(() => !can('edit') || loading.value || failed.value || writing.value)
function decode(raw = '[]'): Grant[] | undefined {
  try {
    const items: unknown = JSON.parse(raw)
    if (Array.isArray(items) && items.every(item => item && typeof item === 'object' &&
      Object.keys(item).every(k => k === 'itemId' || k === 'qty') && validInt(item.itemId, 1) && validInt(item.qty, 1))) return items
  } catch { /* Original text stays editable until corrected. */ }
}
function validInt(v: unknown, min = 0) {
  return typeof v === 'number' && Number.isInteger(v) && v >= min && v <= 2147483647
}
watch(result, list => {
  if (!Array.isArray(list)) return
  const days = new Map(list.map(item => [item.day, item]))
  rows.value = Array.from({ length: 28 }, (_, i) => ({ day: i + 1, mesos: 0, remark: '',
    ...(checkin ? { iconItemId: 0, grantsJson: '[]' } : { itemId: 0, count: 0 }), ...days.get(i + 1) }))
})
const editing = ref<Day>()
const grants = ref<Grant[]>([])
const raw = ref('')
function editGrants(day: Day) {
  editing.value = day
  raw.value = day.grantsJson ?? '[]'
  grants.value = decode(raw.value) ?? []
}
function applyGrants() {
  if (!editing.value) return
  const items = decode(raw.value)
  if (!items) return ElMessage.warning(t('请检查道具编号与数量', 'Check item IDs and quantities'))
  editing.value.grantsJson = JSON.stringify(items)
  editing.value = undefined
}
function setRaw() { raw.value = JSON.stringify(grants.value) }
function payload(d: Day) {
  return { day: d.day, mesos: d.mesos, remark: d.remark,
    ...(checkin ? { iconItemId: d.iconItemId, grantsJson: d.grantsJson } : { itemId: d.itemId, count: d.count }) }
}
async function save(day?: Day) {
  if (disabled.value || rows.value.length !== 28) return
  const selected = day ? [day] : rows.value
  const invalid = selected.find(r => !validInt(r.mesos) || (checkin ? !validInt(r.iconItemId) || !decode(r.grantsJson)
    : !validInt(r.itemId) || !validInt(r.count) || (!!r.itemId !== !!r.count)))
  if (invalid) return ElMessage.warning(t('请检查奖励，第 ', 'Invalid rewards for day ') + invalid.day)
  const data = selected.map(payload)
  const message = day ? t('保存第 ', 'Save day ') + day.day : t('确认覆盖全部 28 天奖励？', 'Replace rewards for all 28 days?')
  await write('edit', title.value + ' · ' + message + t('（立即生效）',' (applies immediately)'), () => api.post(base + (day ? 'save' : 'saveBatch'), day ? data[0] : data), async () => {
    status.value = undefined
    if (day) {
      const saved = await api.get<Day[]>(base + 'list')
      const newRow = saved.find(item => item.day === day.day)
      if (newRow) Object.assign(day, newRow)
    } else await load()
  })
}
function reload() {
  void write('publish', t('重载已保存的奖励配置？未保存的修改不会生效。','Reload saved rewards? Pending edits will not be published.'), async () => {
    status.value = await api.post<Status>(base + 'reload', {})
    return status.value.loaded && status.value.dbBacked
  })
}
onMounted(load)
</script>
<template>
  <section class="page-panel world-ops">
    <div class="world-bar"><strong>{{ title }} · 28 {{ t('天','days') }}</strong>
      <el-button :loading="loading" :disabled="writing" @click="load">{{ t('重新读取','Refresh') }}</el-button>
      <el-button v-if="can('publish')" :disabled="writing" @click="reload">{{ t('重载缓存','Reload cache') }}</el-button>
      <el-button v-if="can('edit')" type="primary" :disabled="disabled || rows.length !== 28" @click="save()">{{ t('保存全部','Save all') }}</el-button>
    </div>
    <p class="world-hint">{{ t('保存单天或全部奖励都会立即重载并生效。', 'Saving one day or all rewards immediately reloads the active configuration.') }}</p>
    <p v-if="status" class="world-hint">{{ status.loaded ? t('已加载','Loaded') : t('未加载','Not loaded') }} · {{ status.dayCount }}
      · {{ status.dbBacked ? t('数据库','Database') : t('内置配置','Built-in configuration') }}</p>
    <el-table :data="rows" row-key="day" v-loading="loading" border stripe size="small">
      <el-table-column prop="day" :label="t('天','Day')" width="58" />
      <el-table-column :label="checkin ? t('图标道具 ID','Icon item ID') : t('道具 ID','Item ID')" min-width="152">
        <template #default="{ row }"><el-input-number v-if="checkin" v-model="row.iconItemId" :min="0" :precision="0" :disabled="disabled" />
          <el-input-number v-else v-model="row.itemId" :min="0" :precision="0" :disabled="disabled" />
          <span v-if="row.itemName">{{ row.itemName }}</span>
        </template>
      </el-table-column>
      <el-table-column v-if="!checkin" :label="t('数量','Count')" min-width="150"><template #default="{ row }">
        <el-input-number v-model="row.count" :min="0" :precision="0" :disabled="disabled" />
      </template></el-table-column>
      <el-table-column :label="t('金币','Mesos')" min-width="154"><template #default="{ row }">
        <el-input-number v-model="row.mesos" :min="0" :precision="0" :disabled="disabled" />
      </template></el-table-column>
      <el-table-column v-if="checkin" :label="t('奖励明细','Rewards')" min-width="210">
        <template #default="{ row }">
          <el-button type="primary" link :disabled="disabled" @click="editGrants(row as Day)">{{ t('配置','Edit') }}</el-button>
          {{ decode(row.grantsJson)?.map(i => i.itemId + ' × ' + i.qty).join(' / ') ?? t('格式有误','Invalid data') }}
        </template>
      </el-table-column>
      <el-table-column :label="t('备注','Notes')" min-width="155"><template #default="{ row }">
        <el-input v-model="row.remark" maxlength="128" :disabled="disabled" />
      </template></el-table-column>
      <el-table-column v-if="can('edit')" fixed="right" width="85"><template #default="{ row }">
        <el-button type="primary" link :disabled="disabled" @click="save(row as Day)">{{ t('保存','Save') }}</el-button>
      </template></el-table-column>
    </el-table>
    <el-dialog :model-value="!!editing" width="min(580px,94vw)" :title="t('奖励明细','Reward items')" append-to-body @close="editing = undefined">
      <div class="world-ops">
        <div v-for="(item, i) in grants" :key="i" class="world-bar">
          <el-input-number v-model="item.itemId" :min="1" :precision="0" :aria-label="t('道具 ID','Item ID')" @change="setRaw" />
          × <el-input-number v-model="item.qty" :min="1" :precision="0" :aria-label="t('数量','Quantity')" @change="setRaw" />
          <el-button link type="danger" @click="grants.splice(i, 1); setRaw()">{{ t('移除','Remove') }}</el-button>
        </div>
        <el-button @click="grants.push({ itemId: 1, qty: 1 }); setRaw()">{{ t('添加道具','Add item') }}</el-button>
        <el-divider />
        <el-input v-model="raw" type="textarea" :rows="3" aria-label="JSON" @input="grants = decode(raw) ?? []" />
      </div>
      <template #footer>
        <el-button @click="editing = undefined">{{ t('取消','Cancel') }}</el-button>
        <el-button type="primary" :disabled="disabled" @click="applyGrants">{{ t('应用到表格','Apply to table') }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>
