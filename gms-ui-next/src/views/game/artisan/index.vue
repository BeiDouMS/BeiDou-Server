<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { usePermissionStore } from '@maple/store/modules/permission'
import { listCharacters, type Character } from '@maple/views/account/list/api'
import { getRules, getSnapshot, getAudit, simulate, retrySettlement } from './api'
import type { Rules, Snapshot, Settlement, Simulation } from './api'
import messages from './messages'

defineOptions({ name: 'ArtisanAdmin' })
const { t, locale } = useI18n({ useScope: 'local', messages })
import { useNativeAction } from '@maple/utils/operation'
const native = useNativeAction('quests')
const menus = usePermissionStore()
const accountAction = useNativeAction('accounts')
const canList = computed(() => accountAction('query', 'game:character:query') && menus.menus.some(m => m.path === '/account/list'))
const canRetry = computed(() => native('retry', 'game:artisan:retry') && native('artisan', 'game:artisan:list'))
const controller = new AbortController()
const { signal } = controller
onBeforeUnmount(() => controller.abort())

const view = ref<'ledger' | 'rules'>('ledger')
const rules = ref<Rules>()
const loadingRules = ref(false)
async function refreshRules() {
  if (loadingRules.value) return
  loadingRules.value = true
  rules.value = undefined
  try {
    rules.value = await getRules(signal)
  } catch {
    // Display an inline reload action in addition to the translated gateway error.
  } finally {
    loadingRules.value = false
  }
}
onMounted(refreshRules)
const quotas = [
  ['daily', 'dailyLimit'], ['weekly', 'weeklyLimit'], ['boxes', 'boxes'], ['contracts', 'contracts']
] as const
const stock = ['energy', 'credit', 'tickets', 'leaves', 'upgrade', 'forge', 'seal', 'star'] as const
const details = ['today', 'locked', 'learned'] as const
const weaponFields = ['level', 'upgrade', 'forge', 'seal', 'credit', 'energy', 'permille'] as const
const boss = (id: string) => rules.value?.bosses.find(row => row.id === id)
const bossName = (id: string) => boss(id)?.name || id
const weaponRank = (step: number) => 'W' + String(step).padStart(2, '0')
function timestamp(value: string) {
  const date = new Date(value)
  return Number.isNaN(+date) ? value : date.toLocaleString(locale.value, { hour12: false })
}

const kind = ref<'characterId' | 'accountId'>('characterId')
const input = ref('')
const account = ref<number>()
const characters = ref<Character[]>([])
const ledger = ref<Snapshot>()
const events = ref<Settlement[]>([])
const loading = ref(false)
const error = ref('')
const saving = ref(false)
const busy = computed(() => loading.value || saving.value)
const id = computed(() => /^[1-9]\d{0,9}$/.test(input.value) && +input.value <= 2147483647 ? +input.value : 0)
function clearSearch() {
  error.value = ''
  ledger.value = undefined
  events.value = []
  characters.value = []
  account.value = undefined
}
watch(kind, () => { input.value = ''; clearSearch() })
watch(input, clearSearch)
async function search() {
  if (!id.value || busy.value) return
  clearSearch()
  if (kind.value === 'characterId') return inspect(id.value)
  if (!canList.value) return
  loading.value = true
  try {
    characters.value = await listCharacters(id.value, signal)
    account.value = id.value
  } catch {
    error.value = 'error'
  } finally {
    loading.value = false
  }
}
async function inspect(characterId: number) {
  if (busy.value || signal.aborted) return
  error.value = ''
  loading.value = true
  ledger.value = undefined
  events.value = []
  try {
    const [snapshot, rows] = await Promise.all([getSnapshot(characterId, signal), getAudit(characterId, signal)])
    if (snapshot.characterId !== characterId || (account.value && snapshot.accountId !== account.value) ||
      rows.some(row => row.characterId !== characterId || row.accountId !== snapshot.accountId)) {
      error.value = 'idMismatch'
      return
    }
    ledger.value = snapshot
    events.value = rows
  } catch {
    error.value = 'error'
  } finally {
    loading.value = false
  }
}

// The ledger shows only one character. Only the server can identify the first unsettled entry across the account.
const blocked = computed(() => events.value.some(row => row.status === 'PENDING' && row.retryable !== true))
function eligible(row: Settlement) {
  return canRetry.value && rules.value?.enabled === true && !busy.value && row.status === 'PENDING'
    && row.retryable === true && row.characterId === ledger.value?.characterId && row.accountId === ledger.value?.accountId
}
const selected = ref<Settlement>()
const reason = ref('')
const validReason = computed(() => reason.value.trim().length > 0 && reason.value.length <= 80 &&
  !/[\u0000-\u001f\u007f-\u009f]/.test(reason.value))
function review(row: Settlement) {
  if (!eligible(row)) return
  selected.value = row
  reason.value = ''
}
async function confirm() {
  const row = selected.value
  if (!row || !validReason.value || !eligible(row)) return
  saving.value = true
  try {
    const result = await retrySettlement(row.settlementId, reason.value.trim(), signal)
    if (result.status !== 'SETTLED' || result.settlementId !== row.settlementId ||
      result.characterId !== row.characterId || result.accountId !== row.accountId) {
      throw new Error('Unconfirmed settlement')
    }
    ElMessage.success(t('retryDone'))
  } catch {
    if (!signal.aborted) ElMessage.warning(t('uncertain'))
  } finally {
    saving.value = false
    selected.value = undefined
    // A lost response does not prove failure. Reload the authoritative row before allowing a new retry.
    await inspect(row.characterId)
  }
}

const days = ref(5)
const party = ref(false)
const running = ref(false)
const projection = ref<Simulation>()
watch([days, party], () => { projection.value = undefined })
async function calculate() {
  if (running.value) return
  running.value = true
  projection.value = undefined
  try {
    projection.value = await simulate(days.value, party.value, signal)
  } catch {
    // Errors are reported by the shared client.
  } finally {
    running.value = false
  }
}
</script>

<template>
  <div class="artisan" data-testid="artisan">
    <div class="bar">
      <el-radio-group v-model="view" :disabled="busy">
        <el-radio-button value="ledger">{{ t('ledger') }}</el-radio-button>
        <el-radio-button value="rules">{{ t('rules') }}</el-radio-button>
      </el-radio-group>
      <el-tag v-if="rules" :type="rules.enabled ? 'success' : 'warning'">{{ t(rules.enabled ? 'live' : 'paused') }}</el-tag>
      <span v-if="rules" class="hint">{{ t('reset') }} · {{ rules.reset }}</span>
      <span v-else-if="!loadingRules" class="hint">{{ t('rulesError') }}</span>
      <el-button v-if="view === 'rules' || !rules" link type="primary" :loading="loadingRules" @click="refreshRules">{{ t('refresh') }}</el-button>
    </div>

    <template v-if="view === 'ledger'">
      <form class="bar" @submit.prevent="search">
        <el-radio-group v-if="canList" v-model="kind" :disabled="busy">
          <el-radio value="characterId">{{ t('characterId') }}</el-radio>
          <el-radio value="accountId">{{ t('accountId') }}</el-radio>
        </el-radio-group>
        <el-input v-model.trim="input" :aria-label="t(kind)" :placeholder="t(kind)" inputmode="numeric" :disabled="busy" clearable />
        <el-button type="primary" native-type="submit" :loading="loading" :disabled="!id || busy">{{ t('search') }}</el-button>
        <span v-if="input && !id" class="hint">{{ t('badId') }}</span>
      </form>
      <el-alert v-if="error" type="warning" :closable="false" :title="t(error)" />
      <div v-if="account" class="bar">
        <span class="hint">{{ t(characters.length ? 'pick' : 'noCharacters') }}</span>
        <el-button v-for="role in characters" :key="role.id" :disabled="busy"
          :type="ledger?.characterId === role.id ? 'primary' : 'default'" plain @click="inspect(role.id)">
          {{ role.name }} · {{ role.id }}
        </el-button>
      </div>
      <p v-if="!ledger && !account && !loading && !error && kind === 'characterId'" class="hint">{{ t('searchHint') }}</p>
      <template v-if="ledger">
        <div class="bar">
          <h3>{{ ledger.name }} · {{ ledger.characterId }}</h3>
          <span>{{ t('accountId') }} {{ ledger.accountId }}</span>
          <el-tag>{{ t('tier') }} D{{ ledger.tier }}</el-tag>
          <el-tag>{{ t('step') }} {{ weaponRank(ledger.step) }}</el-tag>
          <el-button link type="primary" :disabled="busy" @click="inspect(ledger.characterId)">{{ t('refresh') }}</el-button>
        </div>
        <h4>{{ t('shared') }}</h4>
        <dl class="metrics">
          <div v-for="[key, limit] in quotas" :key="key">
            <dt>{{ t(key) }}</dt><dd>{{ ledger[key] }} / {{ rules?.[limit] ?? '—' }}</dd>
          </div>
          <div v-for="key in stock" :key="key"><dt>{{ t(key) }}</dt><dd>{{ ledger[key] }}</dd></div>
        </dl>
        <div class="bar">
          <h4>{{ t('bosses') }}</h4>
          <span>{{ t('target') }} · {{ ledger.target ? bossName(ledger.target) : t('noTarget') }}</span>
        </div>
        <el-table :data="ledger.bosses" row-key="id" size="small" stripe>
          <el-table-column prop="name" :label="t('boss')" min-width="140" />
          <el-table-column :label="t('miss')" min-width="110">
            <template #default="{ row }">{{ row.miss }} / {{ boss(row.id)?.pity ?? '—' }}</template>
          </el-table-column>
          <el-table-column prop="material" :label="t('material')" />
          <el-table-column prop="papers" :label="t('papers')" />
          <el-table-column v-for="key in details" :key="key" :label="t(key)" min-width="105">
            <template #default="{ row }">{{ t(row[key] ? 'yes' : 'no') }}</template>
          </el-table-column>
        </el-table>
        <div class="bar">
          <h4>{{ t('settlements') }}</h4>
          <el-tag v-if="!canRetry" type="info">{{ t('viewOnly') }}</el-tag>
        </div>
        <p v-if="blocked" class="hint">{{ t('pendingHint') }}</p>
        <el-table :data="events" :empty-text="t('noData')" row-key="settlementId" size="small" stripe>
          <el-table-column :label="t('time')" min-width="168">
            <template #default="{ row }">{{ timestamp(row.createdAt) }}</template>
          </el-table-column>
          <el-table-column :label="t('boss')" min-width="125">
            <template #default="{ row }">{{ bossName(row.boss) }}</template>
          </el-table-column>
          <el-table-column :label="t('status')" min-width="98">
            <template #default="{ row }">
              <el-tag :type="row.status === 'SETTLED' ? 'success' : 'warning'">{{ t(row.status === 'SETTLED' ? 'settled' : 'pending') }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column :label="t('result')" min-width="185">
            <template #default="{ row }">
              {{ row.result || '—' }}
              <div v-if="row.selectedOnEntry" class="hint">{{ t('selectedOnEntry') }}</div>
              <div v-if="row.pityBefore != null && row.pityAfter != null" class="hint">{{ t('pityChange') }} {{ row.pityBefore }} → {{ row.pityAfter }}</div>
              <div v-if="row.operatorId || row.reason" class="hint">{{ t('retryRecorded', { actor: row.operatorId || '—', reason: row.reason || '—' }) }}</div>
            </template>
          </el-table-column>
          <el-table-column prop="settlementId" :label="t('number')" min-width="215" />
          <el-table-column v-if="canRetry" :label="t('action')" width="82" fixed="right">
            <template #default="{ row }">
              <el-button v-if="row.status === 'PENDING'" type="primary" link :disabled="!eligible(row as Settlement)" @click="review(row as Settlement)">{{ t('retry') }}</el-button>
            </template>
          </el-table-column>
        </el-table>
      </template>
    </template>

    <template v-else-if="rules">
      <h4>{{ t('limits') }}</h4>
      <dl class="metrics">
        <div v-for="[key, limit] in quotas" :key="key"><dt>{{ t(key) }}</dt><dd>{{ rules[limit] }}</dd></div>
      </dl>
      <h4>{{ t('simulation') }}</h4>
      <div class="bar">
        <label>{{ t('days') }}</label>
        <el-select v-model="days" :disabled="running" :aria-label="t('days')">
          <el-option v-for="n in 5" :key="n" :value="n" :label="String(n)" />
        </el-select>
        <el-radio-group v-model="party" :disabled="running">
          <el-radio :value="false">{{ t('solo') }}</el-radio>
          <el-radio :value="true">{{ t('party') }}</el-radio>
        </el-radio-group>
        <el-button type="primary" :loading="running" @click="calculate">{{ t('simulate') }}</el-button>
      </div>
      <p class="hint">{{ t('simulationHint') }}</p>
      <template v-if="projection">
        <dl v-for="route in (['weeksD', 'weeksW'] as const)" :key="route" class="metrics">
          <div v-for="(n, i) in projection[route]" :key="i">
            <dt>{{ route === 'weeksD' ? 'D' + (i + 1) : weaponRank(i + 1) }}</dt><dd>{{ n ? t('weeks', { n }) : '—' }}</dd>
          </div>
        </dl>
      </template>
      <h4>{{ t('bosses') }}</h4>
      <el-table :data="rules.bosses" row-key="id" size="small" stripe>
        <el-table-column prop="name" :label="t('boss')" min-width="134" />
        <el-table-column prop="family" :label="t('family')" />
        <el-table-column :label="t('chance')" min-width="110"><template #default="{ row }">{{ row.chance }}%</template></el-table-column>
        <el-table-column prop="pity" :label="t('pity')" min-width="110" />
      </el-table>
      <h4>{{ t('tier') }}</h4>
      <el-table :data="rules.forge" row-key="tier" size="small" stripe>
        <el-table-column :label="t('tier')"><template #default="{ row }">D{{ row.tier }}</template></el-table-column>
        <el-table-column prop="tickets" :label="t('tickets')" />
        <el-table-column prop="leaves" :label="t('leaves')" />
        <el-table-column prop="credit" :label="t('credit')" min-width="110" />
      </el-table>
      <h4>{{ t('step') }}</h4>
      <el-table :data="rules.weapon" row-key="step" size="small" stripe>
        <el-table-column :label="t('step')" min-width="110"><template #default="{ row }">{{ weaponRank(row.step) }}</template></el-table-column>
        <el-table-column v-for="field in weaponFields" :key="field" :label="t(field)" :prop="field" min-width="96" />
      </el-table>
    </template>

    <el-dialog v-if="selected" :model-value="true" :title="t('check')" width="min(480px, 94vw)" append-to-body
      :show-close="!saving" :close-on-click-modal="false" :close-on-press-escape="!saving" @close="selected = undefined">
      <strong>{{ ledger?.name }} · {{ t('characterId') }} {{ selected.characterId }} · {{ t('accountId') }} {{ selected.accountId }}</strong>
      <p>{{ bossName(selected.boss) }} · {{ timestamp(selected.createdAt) }}</p>
      <p class="number">{{ t('number') }} · {{ selected.settlementId }}</p>
      <el-alert :title="t('retryHint')" type="warning" :closable="false" />
      <p>{{ t('reasonHint') }}</p>
      <el-input v-model="reason" :aria-label="t('reason')" :placeholder="t('reason')" :disabled="saving" maxlength="80" show-word-limit />
      <template #footer>
        <el-button :disabled="saving" @click="selected = undefined">{{ t('cancel') }}</el-button>
        <el-button type="primary" :loading="saving" :disabled="!validReason || !eligible(selected)" @click="confirm">{{ t('confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.artisan { font-size: 14px; min-width: 0; line-height: 1.55; color: var(--el-text-color-regular); }
.bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; margin-block: 10px; }
.bar .el-input { width: min(200px, 100%); }
.bar .el-select { width: 85px; }
.bar .el-button + .el-button, .bar .el-radio { margin: 0; }
.bar .el-radio + .el-radio { margin-inline-start: 14px; }
h3, h4 { margin-block: 12px 8px; color: var(--el-text-color-primary); }
.bar h3, .bar h4 { margin: 5px 0; }
.hint { font-size: 13px; color: var(--el-text-color-secondary); }
.metrics { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(126px, 100%), 1fr)); gap: 1px; margin: 8px 0 14px; }
.metrics > div { padding: 9px 12px; background: var(--el-fill-color-lighter); }
.metrics dt { font-size: 12px; }
.metrics dd { margin: 0; font-weight: 600; color: var(--el-text-color-primary); }
.number { overflow-wrap: anywhere; }
</style>
