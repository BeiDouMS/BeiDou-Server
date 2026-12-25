<script setup lang="ts">
import { computed, reactive, ref, onBeforeUnmount } from 'vue'
import { useNativeAction } from '@maple/utils/operation'
import request from '@maple/utils/request'
import { useOperations, commerce, states, amountText, type Page } from './operations'
const native = useNativeAction('orders')
defineOptions({ name: 'Orders' })

interface Order {
  orderNo: string; kind: string; title: string; accountId: number; characterId: number; price: number; amount: number
  status: string; createdAt: string; updatedAt: string; paymentRef?: string; receivedBy?: number; reviewedBy?: number; reason?: string; packageIds?: string
}
type Action = 'receive' | 'review' | 'deliver' | 'audit'
type Summary = { status: string, count: number, amount: number, price: number }
type Event = { actor: string, action: string, detail: string, createdAt: string }
const query = reactive({ orderNo: '', characterId: '', status: '' })
const filter = ref({ ...query })
const page = ref(1)
const list = ref<Page<Order>>({ records: [], totalRow: 0 })
const summary = ref<Summary[]>()
const selected = ref<Order>()
const action = ref<Action>('audit')
const events = ref<Event[]>()
const historyFailed = ref(false)
const form = reactive({ price: undefined as number | undefined, paymentRef: '', reason: '', approve: undefined as boolean | undefined })
const { user, t, label, loading, failed, pending, refresh, submit } = useOperations(async signal => {
  const params = { ...filter.value, characterId: filter.value.characterId || undefined, page: page.value, size: 20 }
  list.value = await request.get<Page<Order>>(commerce + 'orders', { params, signal })
  if (summary.value || reconciling.value) await reconcile()
}, close)
const reconciling = ref(false)
let totals: AbortController | undefined
onBeforeUnmount(() => totals?.abort())
async function reconcile() {
  if (!native('reconcile', 'game:order:reconcile')) return
  totals?.abort()
  const task = totals = new AbortController()
  reconciling.value = true
  try { summary.value = await request.get<Summary[]>(commerce + 'reconciliation', { signal: task.signal }) }
  catch { if (!task.signal.aborted) summary.value = undefined }
  finally { if (task === totals) reconciling.value = false }
}
function search() {
  if (query.characterId && !/^[1-9][0-9]{0,9}$/.test(query.characterId)) return
  filter.value = { ...query }
  page.value = 1
  void refresh()
}
const operation = computed(() => ({
  receive: t('recordPayment'), review: t('reviewPayment'),
  deliver: t('deliver'), audit: t('orderHistory')
})[action.value])
let historyRequest: AbortController | undefined
function close() {
  historyRequest?.abort()
  selected.value = undefined
  events.value = undefined
}
const permitted = (step: Action) => step === 'audit'
  ? native('list', 'game:order:list') : native(step, 'game:order:' + step)
async function open(row: Order, step: Action) {
  if (!permitted(step)) return
  close()
  selected.value = row
  action.value = step
  historyFailed.value = false
  Object.assign(form, { price: undefined, paymentRef: '', reason: '', approve: undefined })
  const task = historyRequest = new AbortController()
  try {
    events.value = await request.get<Event[]>(commerce + 'orders/' + encodeURIComponent(row.orderNo) + '/audit', { signal: task.signal })
  } catch { if (!task.signal.aborted) historyFailed.value = true }
}
const valid = computed(() => {
  const row = selected.value
  if (!permitted(action.value) || !row || !events.value || pending.value || !form.reason.trim()) return false
  if (action.value === 'receive') return row.accountId !== user.id && form.price === row.price && /^[a-z0-9][a-z0-9._:/-]{3,95}$/i.test(form.paymentRef)
  if (action.value === 'review') return row.accountId !== user.id && row.receivedBy !== user.id && form.approve !== undefined
  return action.value === 'deliver'
})
function confirm(row: Order) {
  if (!valid.value) return
  const data = { reason: form.reason.trim(), ...(action.value === 'receive' ? { price: form.price, paymentRef: form.paymentRef } :
    action.value === 'review' ? { approve: form.approve } : {}) }
  const title = action.value === 'review' ? (form.approve ? t('approve') : t('reject')) : operation.value
  void submit(commerce + 'orders/' + encodeURIComponent(row.orderNo) + '/' + action.value, data,
    title + ' · ' + row.orderNo + (row.kind === 'TOPUP' ? ' · ' + amountText(row.price) : '') + '?')
}
const date = (value: string) => value ? new Date(value).toLocaleString() : '—'
</script>

<template>
  <section class="page-panel ops">
    <div class="ops-heading">
      <h2>{{ t('ordersReconciliation') }}</h2>
      <el-button v-if="native('reconcile', 'game:order:reconcile')" :loading="reconciling" @click="summary ? summary = undefined : reconcile()">
        {{ summary ? t('hideTotals') : t('topUpTotals') }}
      </el-button>
    </div>
    <div v-if="summary" class="ops-summary">
      <b>{{ t('allOfflineTopUpsByStatus') }}</b>
      <el-table :data="summary" size="small">
        <el-table-column :label="t('status')" min-width="145"><template #default="{ row }">{{ label(row.status) }}</template></el-table-column>
        <el-table-column :label="t('orders')" prop="count" />
        <el-table-column :label="t('orderValue')" min-width="130"><template #default="{ row }">{{ amountText(row.price) }}</template></el-table-column>
        <el-table-column :label="t('points')" prop="amount" />
      </el-table>
    </div>
    <p class="muted">{{ t('recordVerifiedOfflinePaymentsADifferent') }}</p>
    <form class="filters" @submit.prevent="search">
      <el-input v-model.trim="query.orderNo" clearable maxlength="32" :placeholder="t('orderNumber')" />
      <el-input v-model.trim="query.characterId" clearable maxlength="10" inputmode="numeric" pattern="[1-9][0-9]{0,9}" :placeholder="t('characterID')" />
      <el-select v-model="query.status" clearable :placeholder="t('allStatuses')"><el-option v-for="key in states" :key="key" :value="key" :label="label(key)" /></el-select>
      <el-button native-type="submit" type="primary" :loading="loading">{{ t('search') }}</el-button>
    </form>
    <el-alert v-if="failed" type="error" :closable="false" :title="t('loadFailedSearchToRetry')" />
    <el-table v-else v-loading="loading" :data="list.records" row-key="orderNo" stripe>
      <el-table-column :label="t('orderTime')" min-width="255">
        <template #default="{ row }"><el-button link type="primary" @click="open(row as Order,'audit')">{{ row.orderNo }}</el-button><div class="muted">{{ date(row.createdAt) }}</div></template>
      </el-table-column>
      <el-table-column :label="t('accountPlayer')" width="144"><template #default="{ row }">#{{ row.accountId }} / #{{ row.characterId }}</template></el-table-column>
      <el-table-column :label="t('product')" min-width="158"><template #default="{ row }">{{ row.title }}<div class="muted">{{ label(row.kind) }}</div></template></el-table-column>
      <el-table-column :label="t('valuePoints')" width="150">
        <template #default="{ row }">{{ row.kind === 'TOPUP' ? amountText(row.price) + ' / ' + row.amount : row.amount || row.price }}</template>
      </el-table-column>
      <el-table-column :label="t('status')" min-width="155"><template #default="{ row }"><el-tag :type="row.status === 'DELIVERED' ? 'success' : row.status === 'REVIEW' ? 'warning' : 'info'">{{ label(row.status) }}</el-tag></template></el-table-column>
      <el-table-column :label="t('actions')" min-width="178">
        <template #default="{ row }">
          <el-button link @click="open(row as Order,'audit')">{{ t('history') }}</el-button>
          <el-button v-if="row.status === 'AWAITING_PAYMENT' && native('receive', 'game:order:receive')" link type="primary" :disabled="row.accountId === user.id" @click="open(row as Order,'receive')">{{ t('receive') }}</el-button>
          <el-button v-if="row.status === 'REVIEW' && native('review', 'game:order:review')" link type="primary" :disabled="row.receivedBy === user.id || row.accountId === user.id" @click="open(row as Order,'review')">{{ t('review') }}</el-button>
          <el-button v-if="row.status === 'PENDING_DELIVERY' && native('deliver', 'game:order:deliver')" link type="primary" @click="open(row as Order,'deliver')">{{ t('deliverLabel') }}</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" :page-size="20" :total="list.totalRow" layout="prev,pager,next,total" @current-change="refresh" />
    <el-dialog class="ops-dialog" :model-value="!!selected" :title="operation" :close-on-click-modal="false" @close="close">
      <template v-if="selected">
        <div class="ops-summary">
          <b>{{ selected.title }} · {{ label(selected.status) }}</b> · {{ selected.orderNo }}<br />
          {{ t('character') }} #{{ selected.characterId }}
          <span v-if="selected.kind === 'TOPUP'"> · {{ amountText(selected.price) }} → {{ selected.amount }} {{ t('points') }}</span>
          <div v-if="selected.paymentRef">{{ t('paymentReference') }} {{ selected.paymentRef }} · {{ t('cashier') }} #{{ selected.receivedBy }}</div>
          <div v-if="selected.reviewedBy">{{ t('reviewer') }} #{{ selected.reviewedBy }}</div>
          <div v-if="selected.packageIds">{{ t('parcelIDs') }} {{ selected.packageIds }}</div>
        </div>
        <el-alert v-if="historyFailed" type="error" :title="t('couldNotLoadHistoryReopenTo')" />
        <el-table v-else v-loading="!events" :data="events || []" max-height="200" size="small">
          <el-table-column :label="t('time')" width="165"><template #default="{ row }">{{ date(row.createdAt) }}</template></el-table-column>
          <el-table-column prop="actor" :label="t('actor')" width="95" />
          <el-table-column :label="t('activity')" min-width="155"><template #default="{ row }">{{ row.action }} · {{ row.detail }}</template></el-table-column>
        </el-table>
        <el-form v-if="action !== 'audit'" class="ops-form" label-position="top" :disabled="pending || !events">
          <div v-if="action === 'receive' && events" class="fields">
            <el-form-item :label="t('receivedCNYCents')"><el-input-number v-model="form.price" :precision="0" :min="1" :max="2147483647" /></el-form-item>
            <el-form-item :label="t('uniquePaymentReference')"><el-input v-model.trim="form.paymentRef" maxlength="96" :placeholder="t('hint496LettersDigitsOr_')" /></el-form-item>
          </div>
          <el-radio-group v-if="action === 'review'" v-model="form.approve">
            <el-radio :value="true">{{ t('approveReceipt') }}</el-radio>
            <el-radio :value="false">{{ t('rejectWithReason') }}</el-radio>
          </el-radio-group>
          <el-form-item :label="t('reasonRequired')"><el-input v-model="form.reason" type="textarea" :rows="2" maxlength="240" show-word-limit /></el-form-item>
          <el-button type="primary" :disabled="!valid" :loading="pending" @click="confirm(selected)">{{ operation }}</el-button>
        </el-form>
      </template>
    </el-dialog>
  </section>
</template>
