<script setup lang="ts">
import { computed, onActivated, onBeforeUnmount, onDeactivated, onMounted, ref, watch } from 'vue'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import { Refresh, RefreshRight, Search } from '@element-plus/icons-vue'
import { usePlayerGrantStore } from '@maple/store/modules/playerGrant'
import { integer, players, type Grant, type OnlinePlayer, type PlayerFilters, type Target } from '@maple/api/playerManagement'
import GrantDialog from './GrantDialog.vue'
import messages from './messages'

defineOptions({ name: 'PlayerManagement' })
const { t } = useI18n({ useScope: 'local', messages })
import { useNativeAction } from '@maple/utils/operation'
const native = useNativeAction('players')
const canGrant = computed(() => native('grant', 'system:player:grant'))
const allowed = computed(() => native('list', 'game:player:list'))
const filters = ref({ id: '', name: '', map: '' })
const invalid = ref(false)
const rows = ref<OnlinePlayer[]>([])
const page = ref(1)
const size = ref(20)
const total = ref(0)
const loading = ref(false)
const failed = ref(false)
const target = ref<Target>()
const grants = usePlayerGrantStore()
const { outcome, sending, locked } = storeToRefs(grants)
let applied: PlayerFilters = {}
let active = false
let read: AbortController | undefined

async function load(next = page.value): Promise<void> {
  if (!active || !allowed.value) return
  read?.abort()
  read = new AbortController()
  const { signal } = read
  page.value = next
  loading.value = true
  failed.value = false
  try {
    const data = await players(next, size.value, applied, signal)
    if (signal.aborted) return
    const last = Math.max(1, Math.ceil(data.totalRow / size.value))
    if (next > last) return load(last)
    rows.value = data.records
    total.value = data.totalRow
  } catch {
    if (!signal.aborted) {
      rows.value = []
      total.value = 0
      failed.value = true
    }
  } finally {
    if (!signal.aborted) loading.value = false
  }
}

function search() {
  const { id, name, map } = filters.value
  invalid.value = !!((id && !integer(id, 1)) || (map && !integer(map, 0)))
  if (invalid.value) return
  applied = { id: id ? Number(id) : undefined, name: name.trim() || undefined, map: map ? Number(map) : undefined }
  void load(1)
}
function reset() {
  filters.value = { id: '', name: '', map: '' }
  search()
}
function resize(value: number) {
  size.value = value
  void load(1)
}
function move(value: number) {
  if (page.value !== value) void load(value)
}

function open(value: Target) {
  if (canGrant.value && !loading.value && !locked.value && !target.value) target.value = value
}

async function grant(data: Grant) {
  const current = target.value
  if (!active || !canGrant.value || !current || locked.value || loading.value) return
  if (current.scope === 'all' ? data.playerId !== 0 || data.type > 6 :
    data.playerId <= 0 || data.playerId !== current.player.id || data.worldId !== current.player.world) return
  await grants.send(data)
}

watch(sending, busy => {
  if (busy) return
  target.value = undefined
  if (active && canGrant.value && outcome.value) void load()
}, { flush: 'sync' })

function leave() {
  active = false
  read?.abort()
  target.value = undefined
}
function enter() {
  if (active) return
  void grants.refresh()
  active = true
  void load()
}
onMounted(enter)
onActivated(enter)
onDeactivated(leave)
onBeforeUnmount(leave)
</script>

<template>
  <section class="page-panel players" data-testid="players">
    <el-alert v-if="!allowed" type="error" :closable="false" :title="t('denied')" />
    <template v-else>
      <el-form class="filters" :model="filters" label-position="top" @submit.prevent="search">
        <el-form-item :label="t('id')">
          <el-input id="player-id" v-model.trim="filters.id" inputmode="numeric" clearable />
        </el-form-item>
        <el-form-item :label="t('name')">
          <el-input id="player-name" v-model="filters.name" :placeholder="t('match')" clearable />
        </el-form-item>
        <el-form-item :label="t('map')">
          <el-input id="player-map" v-model.trim="filters.map" inputmode="numeric" clearable />
        </el-form-item>
        <div class="buttons">
          <el-button native-type="submit" type="primary" :icon="Search">{{ t('search') }}</el-button>
          <el-button :icon="RefreshRight" @click="reset">{{ t('reset') }}</el-button>
        </div>
      </el-form>
      <p v-if="invalid" class="error" role="alert">{{ t('badFilters') }}</p>
      <header>
        <h2>{{ t('online') }} <small>{{ t('world', { id: 0 }) }}</small></h2>
        <el-button :icon="Refresh" :loading="loading" @click="grants.refresh(); load(1)">{{ t('refresh') }}</el-button>
        <el-button v-if="canGrant" data-testid="grant-all" :disabled="loading || locked || failed"
          @click="open({ scope: 'all' })">{{ t('everyone') }}</el-button>
      </header>
      <el-alert v-if="canGrant && grants.unreadable" type="error" :closable="false" :title="t('receiptFailed')" />
      <el-alert v-if="outcome && canGrant" data-testid="grant-status" :closable="false" show-icon
        :type="outcome.state === 'unknown' ? 'warning' : 'info'" :title="t(outcome.state)">
        <span>{{ outcome.data.playerId ? outcome.data.player + ' #' + outcome.data.playerId : t('all') }}
          · {{ t('kind' + outcome.data.type) }}
          <template v-if="'id' in outcome.data && outcome.data.id != null"> #{{ outcome.data.id }}</template>
          <template v-if="'quantity' in outcome.data && outcome.data.quantity != null"> · {{ outcome.data.quantity }}</template>
          <template v-if="'rate' in outcome.data && outcome.data.rate != null"> · ×{{ outcome.data.rate }}</template>
        </span>
        <span v-if="outcome.requestId" class="receipt-id">{{ t('receipt') }} {{ outcome.requestId }}</span>
        <el-button v-if="outcome.state === 'unknown'" :loading="grants.checking" size="small" @click="grants.acknowledge">
          {{ t('acknowledgeFailure') }}
        </el-button>
      </el-alert>
      <el-alert v-if="failed" type="error" :closable="false" :title="t('failed')">
        <el-button @click="load()">{{ t('retry') }}</el-button>
      </el-alert>
      <template v-else>
        <el-table v-loading="loading" :data="rows" row-key="id" border :empty-text="t('empty')">
          <el-table-column prop="id" :label="t('id')" min-width="112" />
          <el-table-column prop="name" :label="t('name')" min-width="148" />
          <el-table-column prop="map" :label="t('map')" min-width="114" />
          <el-table-column prop="job" :label="t('job')" min-width="86" />
          <el-table-column prop="jobName" :label="t('jobName')" min-width="142" />
          <el-table-column prop="level" :label="t('level')" width="74" align="center" />
          <el-table-column prop="gm" :label="t('gm')" width="96" align="center" />
          <el-table-column v-if="canGrant" :label="t('actions')" fixed="right" width="98" align="center">
            <template #default="{ row }">
              <el-button link type="primary" :disabled="loading || locked" :data-testid="'grant-' + row.id"
                @click="open({ scope: 'one', player: row as OnlinePlayer })">{{ t('give') }}</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination class="pages" background layout="total, sizes, prev, pager, next, jumper" :pager-count="5"
          :current-page="page" :page-size="size" :page-sizes="[10, 20, 50, 100]" :total="total"
          @current-change="move" @size-change="resize" />
      </template>
      <GrantDialog v-if="target && canGrant" :target="target" :busy="sending"
        @cancel="target = undefined" @approve="grant" />
    </template>
  </section>
</template>

<style scoped>
.receipt-id { display: block; overflow-wrap: anywhere; font-size: 12px; }
.players { container-type: inline-size; }
.filters { display: grid; grid-template-columns: minmax(0,1fr) minmax(0,1.4fr) minmax(0,1fr) auto;
  align-items: end; gap: 10px; padding-bottom: 16px; border-bottom: 1px solid var(--line); }
.filters :deep(.el-form-item) { margin: 0; min-width: 0; }
.filters :deep(.el-form-item__label) { margin-bottom: 4px; }
.buttons, header { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.buttons .el-button, header .el-button { margin: 0; }
header { margin: 14px 0; }
h2 { margin-right: auto; }
small { font-size: 13px; margin-left: 6px; color: var(--muted); font-weight: 400; }
.error { color: var(--el-color-danger); margin-top: 8px; }
.el-alert { margin-bottom: 12px; overflow-wrap: anywhere; }
.el-alert .el-button { margin: 4px 8px; }
.pages { justify-content: flex-end; flex-wrap: wrap; margin-top: 14px; gap: 10px 0; }
@container (max-width: 740px) {
  .filters { grid-template-columns: repeat(2, minmax(0,1fr)); }
  .pages { justify-content: center; }
}
@container (max-width: 520px) {
  .buttons, .filters .el-form-item:nth-child(3) { grid-column: 1 / -1; }
  header h2 { flex-basis: 100%; }
  .pages :deep(.el-pagination__sizes), .pages :deep(.el-pagination__jump) { margin: 0; }
  .pages :deep(.el-pager li), .pages :deep(button) { min-width: 27px; margin: 0 1px; }
}
</style>
