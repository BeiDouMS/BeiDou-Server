<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import GameIcon from '@maple/components/GameIcon.vue'
import { failure, type Hero, type PlayerError } from './api'
import { getCatalog, getOrders, pageSize, retrySlot, submitOrder, type Action, type Catalog, type Order, type Product } from './commerce'
import { usePlayerText } from './liveText'

type Section = 'cdk' | 'gift' | 'exchange' | 'member' | 'charge' | 'history'
const props = defineProps<{ section: Section, accountId: number, character: Hero }>()
defineEmits<{ history: [] }>()
const { t, locale } = usePlayerText()
const kinds = { gift: 'GIFT', exchange: 'EXCHANGE', member: 'MEMBER', charge: 'TOPUP' } as const
const icons = { GIFT: 'gift', EXCHANGE: 'chest', MEMBER: 'star', TOPUP: 'coin', CDK: 'scroll' }
const buttons = { GIFT: 'claim', EXCHANGE: 'redeem', MEMBER: 'join', TOPUP: 'apply' }
const catalog = ref<Catalog>()
const products = computed(() => {
  const tab = props.section
  if (tab === 'history' || tab === 'cdk') return []
  return catalog.value?.products.filter(p => p.kind === kinds[tab] && p.enabled !== false) || []
})
const rows = ref<Order[]>([])
const page = ref(1)
const total = ref(0)
const busy = ref(false)
const saving = ref(false)
const loadError = ref<PlayerError>()
const actionError = ref<PlayerError>()
const receipt = ref<Order>()
const intent = ref<Action>()
const code = ref('')
const invalid = ref(false)
const retrying = ref(false)
let reader: AbortController | undefined
let disposed = false

async function refresh(nextPage = 1) {
  reader?.abort()
  reader = new AbortController()
  const { signal } = reader
  loadError.value = undefined
  busy.value = true
  try {
    if (props.section === 'history') {
      const data = await getOrders(props.character.id, nextPage, signal)
      if (signal.aborted) return
      rows.value = data.records
      total.value = data.totalRow
      page.value = nextPage
    } else if (props.section !== 'cdk') {
      const data = await getCatalog(props.character.id, signal)
      if (!signal.aborted) catalog.value = data
    }
  } catch (error) {
    if (signal.aborted) return
    loadError.value = failure(error)
    rows.value = []
    catalog.value = undefined
  } finally {
    if (!signal.aborted) busy.value = false
  }
}

watch([() => props.section, () => props.character.id], () => {
  page.value = 1
  rows.value = []
  catalog.value = undefined
  actionError.value = undefined
  intent.value = undefined
  receipt.value = undefined
  code.value = ''
  invalid.value = false
  void refresh()
}, { immediate: true })
onBeforeUnmount(() => { disposed = true; reader?.abort() })

function price(item: Product | Order) {
  if (item.kind === 'TOPUP') return (item.price / 100).toFixed(2) + ' ' + t('yuan')
  return item.price ? item.price + ' ' + t('sponsor') : t('free')
}
function insufficient(product: Product) {
  return product.kind !== 'TOPUP' && product.price > (catalog.value?.balance ?? 0)
}
function date(value?: string | null) {
  if (!value) return '—'
  const time = new Date(value)
  return Number.isNaN(time.valueOf()) ? value : time.toLocaleString(locale.value)
}
function start(action: Action) {
  if (saving.value || busy.value || intent.value) return
  if (action.type === 'buy' && insufficient(action.product)) return
  if (action.type === 'redeem') {
    invalid.value = !/^[0-9A-F]{20}$/i.test(action.code)
    if (invalid.value) return
  }
  actionError.value = undefined
  retrying.value = (action.type === 'buy' || action.type === 'redeem') && !!sessionStorage.getItem(
    retrySlot(props.accountId, props.character.id, action.type === 'buy' ? action.product : undefined))
  intent.value = action
}
const summary = computed(() => {
  const request = intent.value
  if (!request) return ''
  if (request.type === 'buy') return request.product.title
  if (request.type === 'redeem') return t('cdk') + ' · •••• ' + request.code.slice(-4)
  return t(request.type === 'cancel' ? 'cancelOrder' : 'deliver') + ' · ' + request.order.orderNo
})
const instruction = computed(() => {
  const request = intent.value
  if (request?.type === 'cancel') return t('cancelHint')
  if (request?.type === 'deliver') return t('delivery')
  if (request?.type === 'buy' && request.product.kind === 'TOPUP') return t('wire')
  return t('offline')
})

async function confirm() {
  const action = intent.value
  if (!action || saving.value) return
  saving.value = true
  actionError.value = undefined
  try {
    const order = await submitOrder(props.accountId, props.character.id, action)
    if (disposed || intent.value !== action) return
    intent.value = undefined
    code.value = ''
    receipt.value = order
    void refresh(page.value)
  } catch (error) {
    if (!disposed && intent.value === action) actionError.value = failure(error)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <section class="commerce">
    <template v-if="section === 'cdk'">
      <form class="parchment voucher" @submit.prevent="start({ type: 'redeem', code: code.trim().toUpperCase() })">
        <GameIcon kind="scroll" width="48" />
        <strong>{{ t('codeHint') }}</strong>
        <el-input v-model="code" autocomplete="off" :aria-label="t('codeHint')" data-testid="player-code"
          :spellcheck="false" @input="invalid = false" />
        <span v-if="invalid" role="alert">{{ t('codeInvalid') }}</span>
        <small>{{ t('noCode') }}</small>
        <el-button type="primary" native-type="submit" :disabled="!code.trim() || saving" data-testid="redeem">{{ t('redeem') }}</el-button>
      </form>
      <p>{{ t('offline') }}</p>
    </template>
    <template v-else>
      <div class="tools">
        <span v-if="busy">{{ t('loading') }}</span>
        <span v-else-if="loadError" role="alert">{{ loadError.detail || t(loadError.key) }}</span>
        <span v-else-if="catalog">{{ t('balance') }} <b>{{ catalog.balance }}</b> · {{ t('total') }} {{ catalog.totalSponsor }}</span>
        <el-button :disabled="busy || saving" @click="refresh(page)">{{ t(loadError ? 'retry' : 'refresh') }}</el-button>
      </div>
      <template v-if="!busy && !loadError">
        <template v-if="section === 'history'">
          <p v-if="!rows.length">{{ t('noHistory') }}</p>
          <article v-for="row in rows" :key="row.orderNo" data-testid="player-order">
            <div class="item">
              <GameIcon :kind="icons[row.kind] || 'scroll'" width="36" />
              <div>
                <strong>{{ row.title }}</strong>
                <p>{{ t('number') }} · {{ row.orderNo }}</p>
                <p v-if="row.packageIds">{{ t('parcels') }} · {{ row.packageIds }}</p>
                <p>{{ t('created') }} · {{ date(row.createdAt) }}</p>
                <p v-if="row.updatedAt !== row.createdAt">{{ t('updated') }} · {{ date(row.updatedAt) }}</p>
                <p v-if="row.reason">{{ t('reason') }} · {{ row.reason }}</p>
              </div>
              <div class="terms">
                <b>{{ t('states.' + row.status) }}</b>
                <span v-if="row.price">{{ price(row) }}</span>
                <el-button v-if="row.status === 'AWAITING_PAYMENT'" :disabled="saving"
                  @click="start({ type: 'cancel', order: row })">{{ t('cancelOrder') }}</el-button>
                <el-button v-if="row.status === 'PENDING_DELIVERY'" type="primary" :disabled="saving"
                  @click="start({ type: 'deliver', order: row })">{{ t('deliver') }}</el-button>
              </div>
            </div>
            <p v-if="row.status === 'AWAITING_PAYMENT'">{{ t('wire') }}</p>
            <p v-else-if="row.status === 'PENDING_DELIVERY'">{{ t('delivery') }}</p>
          </article>
          <el-pagination v-if="total > pageSize" :page-size="pageSize" :total="total" :current-page="page"
            layout="prev, pager, next" :pager-count="5" size="small" @current-change="refresh" />
        </template>
        <template v-else-if="catalog">
          <div v-if="section === 'member'" class="member">
            {{ t('membership') }} · {{ catalog.membershipUntil ? date(catalog.membershipUntil) : t('inactive') }}
            <span v-if="catalog.membershipUntil && Date.parse(catalog.membershipUntil) < Date.now()">{{ t('ended') }}</span>
          </div>
          <p>{{ t(section === 'charge' ? 'wire' : 'offline') }}</p>
          <p v-if="!products.length">{{ t('noProducts') }}</p>
          <article v-for="product in products" :key="product.id">
            <div class="item">
              <GameIcon :kind="icons[product.kind]" width="40" />
              <div>
                <strong>{{ product.title }}</strong>
                <p v-if="product.description">{{ product.description }}</p>
                <p v-if="product.kind === 'MEMBER'">{{ product.durationDays }} {{ t('days') }}</p>
                <p v-if="product.kind === 'TOPUP'">{{ t('receive') }} · {{ product.amount }} {{ t('sponsor') }}</p>
              </div>
              <div class="terms">
                <b>{{ price(product) }}</b>
                <el-button type="primary" :data-testid="'buy-' + product.id" :disabled="saving || insufficient(product)"
                  @click="start({ type: 'buy', product })">{{ t(insufficient(product) ? 'low' : buttons[product.kind]) }}</el-button>
              </div>
            </div>
          </article>
        </template>
      </template>
    </template>
    <el-button v-if="section !== 'history'" link type="primary" class="history" @click="$emit('history')">{{ t('checkHistory') }} ›</el-button>
    <el-dialog v-if="intent" :model-value="true" :title="t('confirmTitle')" append-to-body width="min(425px, 94vw)"
      :close-on-click-modal="false" :show-close="!saving" :close-on-press-escape="!saving" @close="intent = undefined">
      <div class="review">
        <strong>{{ character.name }} · {{ character.worldName || character.world }} · #{{ character.id }}</strong>
        <div>{{ summary }}</div>
        <div v-if="intent.type === 'buy'">{{ t('cost') }} · {{ price(intent.product) }}</div>
        <p>{{ instruction }}</p>
        <p v-if="actionError" role="alert">{{ actionError.uncertain ? t('unknown') : actionError.detail || t(actionError.key) }}</p>
        <p v-else-if="retrying">{{ t('retryHint') }}</p>
      </div>
      <template #footer>
        <el-button :disabled="saving" @click="intent = undefined">{{ t('no') }}</el-button>
        <el-button type="primary" :loading="saving" data-testid="place-order" @click="confirm">
          {{ t(actionError ? 'retry' : 'yes') }}
        </el-button>
      </template>
    </el-dialog>
    <el-dialog v-if="receipt" :model-value="true" :title="t('states.' + receipt.status)" width="min(420px, 94vw)"
      append-to-body @close="receipt = undefined">
      <div class="review">
        <strong>{{ character.name }} · {{ receipt.title }}</strong>
        <div>{{ t('number') }} · <b data-testid="order-no">{{ receipt.orderNo }}</b></div>
        <div>{{ t('status') }} · {{ t('states.' + receipt.status) }}</div>
        <div v-if="receipt.packageIds">{{ t('parcels') }} · {{ receipt.packageIds }}</div>
        <p v-if="receipt.status === 'AWAITING_PAYMENT'">{{ t('wire') }}</p>
        <p v-else-if="receipt.status === 'PENDING_DELIVERY'">{{ t('delivery') }}</p>
        <p v-else-if="receipt.status === 'DELIVERED'">{{ t('delivered') }}</p>
        <p v-if="receipt.reason">{{ receipt.reason }}</p>
      </div>
      <template #footer>
        <el-button data-testid="receipt-close" @click="receipt = undefined">{{ t('close') }}</el-button>
        <el-button v-if="section !== 'history'" type="primary" data-testid="receipt-history" @click="$emit('history')">{{ t('checkHistory') }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.commerce, .review { font-size: 13px; line-height: 1.55; overflow-wrap: anywhere; container-type: inline-size; }
article, .voucher { background: var(--paper); padding: 8px; border-bottom: 1px solid var(--line); }
article:first-of-type { border-top: 1px solid var(--line); }
.tools, .item { display: flex; align-items: center; gap: 8px; }
.item > div { min-width: 0; }
.item .game-icon { flex-shrink: 0; width: 32px; }
.tools { justify-content: space-between; flex-wrap: wrap; background: var(--frame); padding: 4px 8px; margin-bottom: 8px; }
.item .terms { display: grid; text-align: right; gap: 4px; margin-left: auto; min-width: max-content; }
.voucher { display: grid; gap: 8px; justify-items: center; text-align: center; padding: 12px 8px; margin-bottom: 8px; }
.voucher .el-input { max-width: 290px; }
.voucher :deep(input) { text-align: center; font-family: Consolas, monospace; letter-spacing: .04em; }
p, small { color: var(--muted); font-size: 13px; white-space: pre-line; }
article p, .review p { margin-top: 3px; }
.commerce > p, .member { margin-bottom: 8px; }
b { color: var(--accent); }
[role="alert"] { color: var(--el-color-danger); }
.history { margin-top: 8px; }
.el-pagination { overflow-x: auto; margin-top: 8px; }
@container (max-width: 470px) {
  .item { display: grid; grid-template-columns: 32px minmax(0, 1fr); }
  .item .terms { grid-column: 1 / -1; display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; min-width: 0; margin-left: 0; }
}
</style>
