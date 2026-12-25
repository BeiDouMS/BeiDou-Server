<script setup lang="ts">
defineOptions({ name: 'MapleOpsWildboss' })

import { computed, onActivated, onBeforeUnmount, onDeactivated, onMounted, ref, watch } from 'vue'
import { useWorld } from './world'
import { duration, latest, path, stamp, type Boss, type Definition, type Matrix, type Status } from './wild'
import BossLog from './BossLog.vue'
import WildAction from './WildAction.vue'

const { t, can, api, query } = useWorld('wildboss')
const tab = ref('live')
const selected = ref(0)
const manager = query(() => api.get<boolean>(path + 'enabled'))
const defs = query(() => api.get<Definition[]>(path + 'getDefList'))
const { result: matrix, load, loading, failed } = query(() => api.get<Matrix>(path + 'getMatrix', { params: { worldId: selected.value } }))
const options = computed(() => (defs.result.value ?? []).map(d => ({ value: d.defKey, label: d.name })))
const categories = computed(() => Array.from(new Set((matrix.value?.rows ?? []).map(row => row.category))))
const search = ref('')
const category = ref('')
const status = ref<Status>()
const page = ref(1)
const names = computed(() => ({ DEAD: t('死亡','Dead'), ALIVE: t('存活','Alive'), DISABLED: t('禁用','Disabled') }))
const visible = computed(() => (matrix.value?.rows ?? []).filter(row =>
  (!category.value || row.category === category.value) &&
  (!status.value || Object.values(row.cells).some(c => c.status === status.value)) &&
  [row.name, row.defKey, row.mapId, row.mobId].join(' ').toLowerCase().includes(search.value.toLowerCase())))
watch([search, category, status, selected], () => { page.value = 1 })
watch(matrix, data => { if (data) selected.value = data.worldId })
const disabled = computed(() => loading.value || failed.value || !matrix.value || matrix.value.worldId !== selected.value ||
  !manager.result.value || manager.failed.value || manager.loading.value)
const iconBase = String(import.meta.env.VITE_API_BASE || '/api').replace(/\/$/, '') + '/game-assets/mob/'
const missing = ref(new Set<number>())
const auto = ref(true)
const now = ref(Date.now())
const action = ref<{ boss?: Boss; channelId?: number; batch?: Status }>()
const poll = () => { void load(); void manager.load() }
function refresh() { poll(); void defs.load() }
function open(boss?: Boss, channelId?: number, batch?: Status) {
  if (failed.value || loading.value || !matrix.value || (batch && disabled.value)) return
  action.value = { boss, channelId, batch }
}
function close(refreshData: boolean) {
  action.value = undefined
  if (refreshData) poll()
}
let timer: number | undefined
let nextPoll = 0
function start() {
  if (timer !== undefined) return
  nextPoll = Date.now() + 60000
  timer = window.setInterval(() => {
    if (document.hidden || tab.value !== 'live' || action.value) return
    now.value = Date.now()
    if (auto.value && !loading.value && now.value >= nextPoll) {
      nextPoll = now.value + 60000
      poll()
    }
  }, 1000)
}
function stop() { window.clearInterval(timer); timer = undefined }
onMounted(() => { refresh(); start() })
onActivated(start)
onDeactivated(stop)
onBeforeUnmount(stop)
</script>

<template>
  <section class="page-panel world-ops">
    <div class="world-bar">
      <strong>{{ t('野外首领','Field bosses') }}</strong>
      <el-checkbox v-model="auto">{{ t('每分钟刷新状态','Refresh status every minute') }}</el-checkbox>
      <el-button :loading="loading" :disabled="!!action" @click="refresh">{{ t('刷新状态','Refresh status') }}</el-button>
    </div>
    <el-alert v-if="manager.result.value === false" type="warning" :closable="false" :title="t('野外首领管理器已关闭','Field boss manager is disabled')" />
    <el-tabs v-model="tab">
      <el-tab-pane name="live" :label="t('实时状态','Live status')" />
      <el-tab-pane name="kills" :label="t('击杀记录','Kills')" />
      <el-tab-pane name="defs" :label="t('首领定义','Definitions')" />
    </el-tabs>
    <template v-if="tab === 'live'">
      <div class="world-bar">
        <el-select v-model="selected" :aria-label="t('大区','World')" :disabled="loading" @change="load">
          <el-option v-for="w in matrix?.worlds" :key="w" :value="w" :label="'W' + w + ' ' + (matrix?.worldNames?.[w] || '')" />
        </el-select>
        <el-input v-model.trim="search" :placeholder="t('首领、地图或编号','Boss, map or ID')" clearable />
        <el-select v-model="category" :placeholder="t('分类','Category')" clearable>
          <el-option v-for="cat in categories" :key="cat" :value="cat" :label="cat" />
        </el-select>
        <el-select v-model="status" :placeholder="t('含频道状态','Has status')" clearable>
          <el-option v-for="(name,key) in names" :key="key" :value="key" :label="name" />
        </el-select>
        <span>{{ t('间隔倍率','Time rate') }} ×{{ matrix?.timeRate ?? '—' }}</span>
      </div>
      <div v-if="can('publish')" class="world-bar">
        <el-button type="primary" :disabled="disabled" @click="open(undefined,undefined,'DEAD')">{{ t('批量复活','Batch respawn') }}</el-button>
        <el-button plain type="danger" :disabled="disabled" @click="open(undefined,undefined,'ALIVE')">{{ t('批量禁用线路','Disable channels') }}</el-button>
        <span class="world-hint">{{ t('批量范围为当前大区筛选结果的全部页，可逐项确认。','Batch scope includes all filtered pages in this world. Review targets before applying.') }}</span>
      </div>
      <el-table v-loading="loading" :data="failed ? [] : visible.slice((page-1)*50,page*50)" size="small" border stripe>
        <el-table-column :label="t('首领','Boss')" min-width="196">
          <template #default="{ row }">
            <div class="boss">
              <img v-if="row.mobId > 0 && !missing.has(row.mobId)" :key="row.mobId" :src="iconBase + row.mobId + '.png'" loading="lazy" alt="" @error="missing.add(row.mobId)" />
              <span><b class="world-name">{{ row.name }}</b>Lv.{{ row.level }} · {{ row.category }} · {{ row.mobId }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="mapId" :label="t('地图','Map')" width="108" />
        <el-table-column :label="t('生命上限','Max HP')" width="124">
          <template #default="{ row }">{{ row.maxHp?.toLocaleString() }}</template>
        </el-table-column>
        <el-table-column :label="t('基础 / 实际间隔','Base / actual interval')" min-width="154">
          <template #default="{ row }">{{ duration(row.baseIntervalSec) }} / {{ duration(row.effectiveIntervalSec) }}</template>
        </el-table-column>
        <el-table-column :label="t('频道状态与复活倒计时','Channels and respawn countdown')" min-width="282">
          <template #default="{ row }">
            <div class="channels">
              <template v-for="ch in matrix?.channels" :key="ch">
                <el-button v-if="row.cells[ch]" size="small" plain
                  :type="row.cells[ch].status === 'ALIVE' ? 'success' : row.cells[ch].status === 'DEAD' ? 'primary' : 'info'"
                  :title="'HP ' + row.cells[ch].hp + '/' + row.cells[ch].maxHp" @click="open(row as Boss,ch)">
                  {{ ch }} · {{ names[row.cells[ch].status as Status] }}
                  <span v-if="row.cells[ch].status === 'DEAD' && row.cells[ch].nextSpawnAt"> {{ duration((row.cells[ch].nextSpawnAt - now)/1000) }}</span>
                </el-button>
              </template>
            </div>
          </template>
        </el-table-column>
        <el-table-column :label="t('最近击杀','Last kill')" min-width="172">
          <template #default="{ row }">{{ latest(row as Boss)?.lastKillerName }} {{ stamp(latest(row as Boss)?.lastKillAt ?? 0) }}</template>
        </el-table-column>
        <el-table-column fixed="right" :label="t('操作','Actions')" width="110">
          <template #default="{ row }">
            <el-button link type="primary" :disabled="loading" @click="open(row as Boss)">{{ t('频道详情','Channels') }}</el-button>
            <el-button v-if="can('publish')" link type="primary" :disabled="disabled" @click="open(row as Boss,undefined,'DEAD')">{{ t('选择复活','Respawn') }}</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination v-if="visible.length > 50" v-model:current-page="page" :page-size="50" :total="visible.length" layout="total,prev,pager,next" />
    </template>
    <BossLog v-if="tab === 'kills'" mode="getKillList" :types="options" />
    <el-table v-if="tab === 'defs'" v-loading="defs.loading.value" :data="defs.result.value ?? []" border stripe size="small">
      <el-table-column prop="name" :label="t('名称','Name')" min-width="155" />
      <el-table-column prop="defKey" :label="t('标识','Key')" min-width="170" />
      <el-table-column prop="category" :label="t('分类','Category')" min-width="122" />
      <el-table-column prop="mobId" :label="t('怪物 ID','Mob ID')" min-width="96" />
      <el-table-column prop="mapId" :label="t('地图','Map')" min-width="106" />
      <el-table-column prop="baseIntervalSec" :label="t('基础间隔（秒）','Base interval (s)')" min-width="140" />
      <el-table-column prop="spawnStrategy" :label="t('刷新策略','Strategy')" min-width="140" />
      <el-table-column :label="t('公告','Announce')" min-width="96"><template #default="{ row }">{{ row.announce ? t('是','Yes') : t('否','No') }}</template></el-table-column>
    </el-table>
    <WildAction v-if="action && matrix" :matrix="matrix" :bosses="action.boss ? [action.boss] : visible"
      :batch="action.batch" :channel-id="action.channelId" :names="names" :disabled="disabled" @close="close" />
  </section>
</template>
<style scoped>
.boss,.channels { display:flex; align-items:center; gap:5px; }
.channels { flex-wrap:wrap; }
.channels .el-button,.el-table .el-button + .el-button { margin:0; }
.boss img { width:30px; height:32px; object-fit:contain; }
</style>
