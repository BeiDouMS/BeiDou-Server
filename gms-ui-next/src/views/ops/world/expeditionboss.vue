<script setup lang="ts">
defineOptions({ name: 'MapleOpsExpeditionboss' })

import { computed, onMounted, ref, watch } from 'vue'
import { useWorld, type Row } from './world'
import BossLog from './BossLog.vue'
import BossDrops from './BossDrops.vue'

type Expedition = {
  type: string; nameZh: string; group: string; dailyLimit: number; limitEnabled: boolean; effectiveDailyLimit: number
  bossMobId?: number; mapId?: number; mapName?: string
}
const { t, api, can, writing, query, write } = useWorld('expeditionboss')
const base = '/expeditionBoss/v1/'
const tab = ref<'types' | 'drops' | 'getUsage' | 'getKillLog' | 'getStats' | 'getEvents' | 'getOps'>('types')
const { result, load, loading, failed } = query(() => api.get<Expedition[]>(base + 'getTypes'))
const missing = query(() => api.get<Row[]>(base + 'getMissingBosses'))
const draft = ref<Record<string, number>>({})
const options = computed(() => (result.value ?? []).map(r => ({ value: r.type, label: label(r) })))
watch(result, data => {
  draft.value = Object.fromEntries((data ?? []).map(row => [row.type, row.dailyLimit]))
})
function label(row: Expedition) {
  return row.nameZh && row.type !== row.nameZh ? t(row.nameZh + ' · ', '') + row.type : row.type
}
function save(row: Expedition) {
  const type = row.type
  const limit = draft.value[type]
  if (failed.value || row.group === 'PQ' || !type || !Number.isSafeInteger(limit) || limit < 0 || limit > 99) return
  const description = [label(row), t('保存日限','Save daily limit'), limit || t('不限','Unlimited')]
  if (!row.limitEnabled) description.push(t('当前总开关关闭，保存后仍不限次','Limit enforcement is disabled'))
  void write('edit', description.join(' · '), () => api.post(base + 'setDailyLimit', { type, limit }), load)
}
function refresh() { void load(); void missing.load() }
onMounted(refresh)
</script>

<template>
  <section class="page-panel world-ops">
    <el-tabs v-model="tab">
      <el-tab-pane name="types" :label="t('远征配置','Expeditions')" />
      <el-tab-pane name="drops" :label="t('掉落分配','Drops')" />
      <el-tab-pane name="getUsage" :label="t('已用次数','Usage')" />
      <el-tab-pane name="getKillLog" :label="t('击杀记录','Kills')" />
      <el-tab-pane name="getStats" :label="t('统计','Statistics')" />
      <el-tab-pane name="getEvents" :label="t('远征事件','Events')" />
      <el-tab-pane name="getOps" :label="t('操作审计','Audit log')" />
    </el-tabs>
    <template v-if="tab === 'types'">
      <div class="world-bar">
        <strong>{{ t('远征首领','Expedition bosses') }}</strong>
        <span class="world-hint">{{ t('日限范围 0 至 99 次，0 表示不限','Daily limit from 0 to 99, 0 means unlimited') }}</span>
        <el-button :loading="loading" :disabled="writing" @click="refresh">{{ t('刷新','Refresh') }}</el-button>
      </div>
      <el-table v-loading="loading" :data="result ?? []" border stripe size="small">
        <el-table-column :label="t('类型','Type')" min-width="208">
          <template #default="{ row }">{{ label(row as Expedition) }}</template>
        </el-table-column>
        <el-table-column :label="t('地图','Map')" min-width="184">
          <template #default="{ row }">{{ row.mapId ?? '—' }} {{ row.mapName }}</template>
        </el-table-column>
        <el-table-column prop="lobbyMapId" :label="t('大厅地图','Lobby ID')" width="105" />
        <el-table-column prop="bossMobId" :label="t('怪物 ID','Mob ID')" width="98" />
        <el-table-column :label="t('人数','Players')" width="90">
          <template #default="{ row }">{{ row.minSize }} – {{ row.maxSize }}</template>
        </el-table-column>
        <el-table-column :label="t('等级','Level')" width="108">
          <template #default="{ row }">{{ row.minLevel }} – {{ row.maxLevel }}</template>
        </el-table-column>
        <el-table-column prop="registrationMinutes" :label="t('报名分钟','Sign-up (min)')" min-width="110" />
        <el-table-column :label="t('生效日限','Effective limit')" min-width="140">
          <template #default="{ row }">
            {{ (row.effectiveDailyLimit ?? row.dailyLimit) || t('不限','Unlimited') }}
            <span v-if="row.limitEnabled === false">{{ t('（总开关关闭）',' (Disabled)') }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="t('配置日限','Configured limit')" fixed="right" :width="can('edit') ? 196 : 120">
          <template #default="{ row }">
            <template v-if="can('edit') && row.group !== 'PQ'">
              <el-input-number v-model="draft[row.type]" :min="0" :max="99" controls-position="right" :precision="0" size="small" :disabled="writing || failed || loading" />
              <el-button link type="primary" :disabled="failed || writing || loading || draft[row.type] == null" @click="save(row as Expedition)">{{ t('保存','Save') }}</el-button>
            </template>
            <span v-else>{{ row.dailyLimit || t('不限','Unlimited') }}</span>
          </template>
        </el-table-column>
      </el-table>
      <template v-if="missing.result.value?.length">
        <h4>{{ t('暂未实现的首领','Unavailable bosses') }}</h4>
        <p v-for="boss in missing.result.value" :key="String(boss.name)" class="world-hint">{{ boss.name }} {{ boss.mobId }} · {{ boss.note }}</p>
      </template>
    </template>
    <BossDrops v-else-if="tab === 'drops'" :bosses="result ?? []" />
    <BossLog v-else :key="tab" :mode="tab" :types="options" />
  </section>
</template>
<style scoped>
.el-input-number { width: 105px; margin-inline-end: 8px; }
</style>
