<template>
  <section class="page-panel party-quest">
    <el-tabs v-model="tab">
      <el-tab-pane name="chains" :label="t('chains')">
        <div class="toolbar">
          <span>{{ t('chainHint') }}</span>
          <el-button :icon="Refresh" size="small" :loading="loading.chains" @click="loadChains">
            {{ t('refresh') }}
          </el-button>
        </div>
        <el-alert v-if="hasReadOnlyRows" type="warning" show-icon :closable="false" :title="t('readonly')" />
        <el-table
          v-loading="loading.chains" :data="chains" row-key="chainKey"
          :empty-text="emptyText('chains')" size="small" stripe
        >
          <el-table-column :label="t('chains')" width="158" fixed>
            <template #default="{ row }">
              <el-button link type="primary" @click="showQuest(row as Chain)">{{ row.nameZh || row.chainKey }}</el-button>
              <div class="secondary">{{ row.chainKey }}</div>
            </template>
          </el-table-column>
          <el-table-column prop="entryMap" :label="t('entry')" width="105">
            <template #default="{ row }">{{ row.entryMap ?? '—' }}</template>
          </el-table-column>
          <el-table-column :label="t('stages')" width="110">
            <template #default="{ row }">
              <el-button link type="primary" @click="showQuest(row as Chain)">
                {{ t('mapCount', { count: row.stageCount }) }}
              </el-button>
            </template>
          </el-table-column>
          <el-table-column :label="t('boss')" min-width="108" show-overflow-tooltip>
            <template #default="{ row }">{{ row.hasBoss ? row.bossMobs.join(', ') : t('noBoss') }}</template>
          </el-table-column>
          <el-table-column prop="timeLimitMin" :label="t('timeLimit')" width="100" align="center" />
          <el-table-column :label="t('rewards')" min-width="145" show-overflow-tooltip>
            <template #default="{ row }">{{ rewardText(row as Chain) }}</template>
          </el-table-column>
          <el-table-column :label="t('limit')" width="96" align="center">
            <template #default="{ row }">{{ row.dailyLimit === 0 ? t('unlimited') : row.dailyLimit }}</template>
          </el-table-column>
          <el-table-column :label="t('state')" width="92" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.enabled ? 'success' : 'info'">
                {{ t(row.enabled ? 'enabled' : 'disabled') }}
              </el-tag>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane name="visits" :label="t('visits')" lazy>
        <el-form :model="filter" label-position="top" class="filters" @submit.prevent="search">
          <el-form-item :label="t('chain')">
            <el-select v-model="filter.chainKey" clearable filterable allow-create default-first-option :placeholder="t('chainHintFilter')">
              <el-option v-for="item in chains" :key="item.chainKey" :value="item.chainKey" :label="item.nameZh + ' · ' + item.chainKey" />
              <el-option v-for="key in auditOnlyKeys" :key="key" :value="key" :label="key" />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('cid')">
            <el-input-number
              v-model="filter.cid" :min="1" :max="2147483647" :precision="0" :controls="false"
              :placeholder="t('all')"
            />
          </el-form-item>
          <el-form-item :label="t('character')">
            <el-input v-model="filter.name" :placeholder="t('nameHint')" clearable />
          </el-form-item>
          <el-form-item :label="t('event')">
            <el-select v-model="filter.eventType" clearable :placeholder="t('all')">
              <el-option v-for="event in eventTypes" :key="event" :value="event" :label="eventLabel(event)" />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :icon="Search" native-type="submit" :loading="loading.visits">{{ t('search') }}</el-button>
            <el-button :icon="Refresh" :disabled="loading.visits" @click="reset">{{ t('reset') }}</el-button>
          </el-form-item>
        </el-form>
        <el-table
          v-loading="loading.visits" :data="visits" row-key="id"
          :empty-text="emptyText('visits')" size="small" stripe
        >
          <el-table-column prop="chainKey" :label="t('chain')" min-width="125" />
          <el-table-column prop="characterId" :label="t('cid')" width="110" />
          <el-table-column prop="characterName" :label="t('character')" min-width="115" />
          <el-table-column :label="t('event')" width="175">
            <template #default="{ row }">{{ eventLabel(row.eventType) }}</template>
          </el-table-column>
          <el-table-column :label="t('duration')" width="110">
            <template #default="{ row }">{{ formatDuration(row.durationMs) }}</template>
          </el-table-column>
          <el-table-column prop="detail" :label="t('detail')" min-width="160" />
          <el-table-column :label="t('at')" width="190">
            <template #default="{ row }">{{ formatTime(row.eventAt) }}</template>
          </el-table-column>
        </el-table>
        <div class="pager">
          <el-button size="small" :disabled="loading.visits || page <= 1" @click="loadVisits(page - 1)">
            {{ t('previous') }}
          </el-button>
          <span>{{ t('page', { page }) }}</span>
          <el-button size="small" :disabled="loading.visits || !hasNext" @click="loadVisits(page + 1)">
            {{ t('next') }}
          </el-button>
        </div>
      </el-tab-pane>

      <el-tab-pane name="targets" :label="t('targets')" lazy>
        <div class="toolbar">
          <span>{{ t('targetHint') }}</span>
          <el-button :icon="Refresh" size="small" :loading="loading.targets" @click="loadTargets">
            {{ t('refresh') }}
          </el-button>
        </div>
        <el-table
          v-loading="loading.targets" :data="targets" row-key="name"
          :empty-text="emptyText('targets')" size="small" stripe
        >
          <el-table-column prop="name" :label="t('name')" min-width="155" />
          <el-table-column :label="t('level')" width="80">
            <template #default="{ row }">{{ row.level || '—' }}</template>
          </el-table-column>
          <el-table-column :label="t('size')" width="104">
            <template #default="{ row }">{{ row.size || '—' }}</template>
          </el-table-column>
          <el-table-column prop="note" :label="t('note')" min-width="180" />
          <el-table-column prop="status" :label="t('status')" min-width="210" />
        </el-table>
      </el-tab-pane>
      <el-tab-pane v-if="native('artisan', 'game:artisan:list')" name="artisan" :label="t('artisan')" lazy>
        <ArtisanAdmin v-if="tab === 'artisan'" />
      </el-tab-pane>
    </el-tabs>

    <el-dialog
      v-model="dialogVisible" :title="selected?.nameZh + ' · ' + selected?.chainKey"
      width="min(550px, 94vw)" top="6vh" :show-close="!saving" :close-on-click-modal="false"
      :close-on-press-escape="!saving" destroy-on-close
    >
      <template v-if="selected">
        <el-descriptions :column="1" size="small" border>
          <el-descriptions-item :label="t('entry')">{{ selected.entryMap ?? '—' }}</el-descriptions-item>
          <el-descriptions-item :label="t('stages')">{{ selected.stageMaps.join(', ') || '—' }}</el-descriptions-item>
          <el-descriptions-item :label="t('boss')">{{ selected.bossMobs.join(', ') || t('noBoss') }}</el-descriptions-item>
          <el-descriptions-item :label="t('npc')">{{ selected.rewardNpc || '—' }}</el-descriptions-item>
          <el-descriptions-item :label="t('rewards')">{{ rewardText(selected) }}</el-descriptions-item>
          <el-descriptions-item v-if="selected.remark" :label="t('remark')">{{ selected.remark }}</el-descriptions-item>
        </el-descriptions>
        <h4>{{ t('settings') }}</h4>
        <el-alert v-if="!editable" type="warning" :closable="false" :title="t('readonly')" />
        <el-form :model="draft" label-position="top" :disabled="!editable || saving" class="settings">
          <el-form-item :label="t('limit')">
            <el-input-number v-model="draft.dailyLimit" :min="0" :max="99" :precision="0" />
            <span class="secondary">{{ t('limitHint') }}</span>
          </el-form-item>
          <el-form-item :label="t('state')"><el-switch v-model="draft.enabled" /></el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button :disabled="saving" @click="dialogVisible = false">{{ t('close') }}</el-button>
        <el-button type="primary" :loading="saving" :disabled="!canSave" @click="save">{{ t('save') }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { useNativeAction } from '@maple/utils/operation'
const native = useNativeAction('quests')
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { Refresh, Search } from '@element-plus/icons-vue'
import { getChains, getTargets, getVisits, setConfig } from './api'
import type { Chain, Target, Visit, VisitFilter } from './api'
import messages from './messages'
import ArtisanAdmin from '../artisan/index.vue'

defineOptions({ name: 'PartyQuest' })
const { t } = useI18n({ useScope: 'local', messages })

type Tab = 'chains' | 'visits' | 'targets'
const tab = ref<Tab | 'artisan'>('chains')
const loading = reactive({ chains: false, visits: false, targets: false })
const failed = reactive({ ...loading })
const chains = ref<Chain[]>([])
const targets = ref<Target[]>([])
const visits = ref<Visit[]>([])
const hasReadOnlyRows = computed(() => chains.value.some(row => typeof row.remark !== 'string'))

function emptyText(view: Tab) {
  return t(failed[view] ? 'failed' : 'empty')
}

async function load(view: Tab, fetchRows: () => Promise<void>) {
  if (loading[view]) return
  loading[view] = true
  failed[view] = false
  try {
    await fetchRows()
  } catch {
    // The shared request client reports the error. Do not present stale results.
    failed[view] = true
    if (view === 'chains') chains.value = []
    if (view === 'targets') targets.value = []
    if (view === 'visits') visits.value = []
  } finally {
    loading[view] = false
  }
}

function loadChains() {
  return load('chains', async () => { chains.value = await getChains() })
}

function loadTargets() {
  return load('targets', async () => { targets.value = await getTargets() })
}

function rewardText(row: Chain) {
  return row.rewardItems.join(', ') || (row.rewardNpc ? t('npcScript') : '—')
}

const dialogVisible = ref(false)
const saving = ref(false)
const selected = ref<Chain>()
const draft = reactive({ dailyLimit: 0, enabled: false })
const editable = computed(() => native('edit', 'game:quest:edit') && typeof selected.value?.remark === 'string')
const canSave = computed(() => editable.value && !saving.value
  && Number.isInteger(draft.dailyLimit) && draft.dailyLimit >= 0 && draft.dailyLimit <= 99
  && (draft.dailyLimit !== selected.value?.dailyLimit || draft.enabled !== selected.value?.enabled))

function showQuest(row: Chain) {
  selected.value = row
  draft.dailyLimit = row.dailyLimit
  draft.enabled = row.enabled
  dialogVisible.value = true
}

async function save() {
  const row = selected.value
  if (!canSave.value || typeof row?.remark !== 'string') return
  saving.value = true
  try {
    const saved = await setConfig({ chainKey: row.chainKey, ...draft, remark: row.remark })
    if (saved !== true) {
      ElMessage.error(t('saveFailed'))
      return
    }
    dialogVisible.value = false
    ElMessage.success(t('saved'))
    await loadChains()
  } catch {
    // Keep the dialog open after the request client reports an error.
  } finally {
    saving.value = false
  }
}

const filter = ref<VisitFilter>({})
const eventTypes = ['ENTER', 'COMPLETE', 'EXIT', 'FAIL']
// Expedition records also contain keys outside the configurable quest list.
const auditOnlyKeys = computed(() => ['SHOWA', 'ARIANT', 'ARIANT1', 'ARIANT2']
  .filter(key => !chains.value.some(row => row.chainKey === key)))
const pageSize = 20
const page = ref(1)
const hasNext = ref(false)
let applied: VisitFilter = {}

function search() {
  if (loading.visits) return
  const { chainKey, cid, name, eventType } = filter.value
  applied = {
    chainKey: chainKey?.trim() || undefined,
    cid: cid || undefined,
    name: name?.trim() || undefined,
    eventType: eventType || undefined
  }
  return loadVisits(1)
}

function reset() {
  filter.value = {}
  return search()
}

function loadVisits(nextPage: number) {
  return load('visits', async () => {
    // The API returns a list without a total. Look ahead by one row.
    hasNext.value = false
    page.value = nextPage
    const rows = await getVisits({ ...applied, offset: (nextPage - 1) * pageSize, limit: pageSize + 1 })
    visits.value = rows.slice(0, pageSize)
    hasNext.value = rows.length > pageSize
  })
}

function eventLabel(value: string) {
  return eventTypes.includes(value) ? t('events.' + value) + ' (' + value + ')' : value
}

function pad(n: number, digits = 2) {
  return String(n).padStart(digits, '0')
}

function formatDuration(ms: number) {
  if (!ms || ms < 0) return '—'
  const parts = [Math.floor(ms / 3600000), Math.floor(ms / 60000) % 60, Math.floor(ms / 1000) % 60]
  return parts.map(n => pad(n)).join(':') + '.' + pad(ms % 1000, 3)
}

function formatTime(value: string | number) {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  const day = [date.getFullYear(), pad(date.getMonth() + 1), pad(date.getDate())].join('-')
  const time = [date.getHours(), date.getMinutes(), date.getSeconds()].map(n => pad(n)).join(':')
  return day + ' ' + time + '.' + pad(date.getMilliseconds(), 3)
}

onMounted(loadChains)
watch(tab, view => {
  if (view === 'visits') search()
  if (view === 'targets') loadTargets()
})
</script>

<style scoped>
.party-quest {
  min-width: 0;
  font-variant-numeric: tabular-nums;
}
.toolbar,
.pager,
.settings {
  display: flex;
  align-items: center;
  gap: 12px;
}
.toolbar {
  justify-content: space-between;
  line-height: 1.6;
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.toolbar,
.el-alert {
  margin-bottom: 12px;
}
.secondary {
  display: block;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}
.settings {
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 8px 24px;
}
.settings .secondary {
  width: 100%;
  margin-top: 4px;
}
.filters {
  display: grid;
  align-items: end;
  grid-template-columns: minmax(210px, 1.6fr) repeat(3, minmax(125px, 1fr)) auto;
  gap: 0 12px;
}
.filters .el-input-number {
  width: 100%;
}
.pager {
  justify-content: flex-end;
  margin-top: 14px;
  color: var(--el-text-color-regular);
  font-size: 13px;
}
:deep(.el-descriptions__label) {
  white-space: nowrap;
}
:deep(.el-descriptions__content) {
  overflow-wrap: anywhere;
}
@media (max-width: 1200px) {
  .filters { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .filters .el-form-item:last-child { grid-column: 1 / -1; }
}
@media (max-width: 540px) {
  .filters { grid-template-columns: minmax(0, 1fr); }
  .toolbar { align-items: flex-start; }
}
</style>
