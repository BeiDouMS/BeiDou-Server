<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { listBatches, readCodes, removeBatch, type Batch, type Code } from '@maple/api/cdk'
import { useUserStore } from '@maple/store/modules/user'
import CreateBatchDialog from './CreateBatchDialog.vue'
import messages from './messages'

defineOptions({ name: 'CdkManagement' })
const { t } = useI18n({ useScope: 'local', messages })
import { useNativeAction } from '@maple/utils/operation'
const native = useNativeAction('cdk')
const user = useUserStore()
const can = (op: string) => native(op, 'game:cdk:' + op)
const readable = computed(() => can('list'))
const showCodes = computed(() => readable.value && can('codes'))
const allowExport = computed(() => showCodes.value && can('export'))
const term = ref('')
let applied = ''
const page = ref(1)
const total = ref(0)
const rows = shallowRef<Batch[]>([])
const loading = ref(false)
const failed = ref(false)
const creating = ref(false)
const pendingKey = 'bd.cdk.create.' + user.id
const pending = ref(sessionStorage.getItem(pendingKey) || '')
let active = true
let request: AbortController | undefined

async function load(next: number) {
  if (!active || !readable.value) return
  request?.abort()
  request = new AbortController()
  const { signal } = request
  loading.value = true
  failed.value = false
  try {
    const data = await listBatches(applied, next, signal)
    if (signal.aborted) return
    const last = Math.max(1, Math.ceil(data.total / 20))
    if (next > last) { void load(last); return }
    page.value = next
    rows.value = data.rows
    total.value = data.total
  } catch {
    if (!signal.aborted) {
      failed.value = true
      rows.value = []
      total.value = 0
    }
  } finally {
    if (!signal.aborted) loading.value = false
  }
}
function search(reset = false) {
  if (reset) term.value = ''
  applied = term.value.trim()
  void load(1)
}
function started(key: string) {
  pending.value = key
  sessionStorage.setItem(pendingKey, key)
}
function clearPending() {
  if (sessionStorage.getItem(pendingKey) === pending.value) sessionStorage.removeItem(pendingKey)
  pending.value = ''
}
function created(id: string, key: string) {
  if (!active || key !== pending.value) return
  clearPending()
  creating.value = false
  ElMessage.success(t('createdId', { id }))
  search(true)
}

type Operation = 'view' | 'export' | 'remove'
const action = shallowRef<{ kind: Operation; batch: Batch }>()
const confirmation = ref('')
const busy = ref(false)
const problem = ref(false)
const codes = shallowRef<Code[]>()
const detailPage = ref(1)
let reading: AbortController | undefined
function allowed(kind: Operation, row: Batch) {
  return readable.value && (kind === 'view' ? showCodes.value :
    kind === 'export' ? allowExport.value : can('remove') && row.usedCount === 0)
}
function open(kind: Operation, batch: Batch) {
  if (loading.value || action.value || !allowed(kind, batch)) return
  confirmation.value = ''
  problem.value = false
  detailPage.value = 1
  action.value = { kind, batch }
}
function close() {
  reading?.abort()
  codes.value = undefined
  action.value = undefined
  busy.value = false
}
function download(batch: Batch, values: Code[]) {
  const file = new Blob([values.map(row => row.code).join('\r\n') + '\r\n'], { type: 'text/plain;charset=utf-8' })
  const url = URL.createObjectURL(file)
  try {
    const anchor = document.createElement('a')
    anchor.href = url
    anchor.download = 'cdk-' + batch.id + '.txt'
    anchor.click()
  } finally {
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  }
}
async function perform(next = 1) {
  const op = action.value
  if (!op || busy.value || !allowed(op.kind, op.batch)) return
  const { batch, kind } = op
  if (kind === 'remove' && (confirmation.value !== batch.id || problem.value)) return
  busy.value = true
  problem.value = false
  reading = new AbortController()
  const { signal } = reading
  try {
    if (kind === 'remove') {
      await removeBatch(batch.id, confirmation.value)
      if (signal.aborted) return
      close()
      ElMessage.success(t('removed'))
      void load(page.value)
    } else {
      const result = await readCodes(batch, next, kind === 'export', signal)
      if (signal.aborted || !allowed(kind, batch)) return
      if (kind === 'export') {
        download(batch, result)
        close()
      } else {
        codes.value = result
        detailPage.value = next
      }
    }
  } catch {
    if (!signal.aborted) {
      codes.value = undefined
      problem.value = true
    }
  } finally {
    if (!signal.aborted) busy.value = false
  }
}
watch(() => [user.id, user.root, readable.value, showCodes.value, allowExport.value, can('add'), can('remove')], () => {
  if (!readable.value || !can('add')) creating.value = false
  if (action.value && !allowed(action.value.kind, action.value.batch)) close()
})
onMounted(() => load(1))
onBeforeUnmount(() => {
  active = false
  request?.abort()
  close()
})
</script>

<template>
  <section class="page-panel cdk" data-testid="cdk">
    <el-alert v-if="!readable" type="error" :closable="false" :title="t('denied')" />
    <template v-else>
      <header>
        <div><h2>{{ t('title') }}</h2><p>{{ t('summary') }}</p></div>
        <el-button v-if="can('add')" type="primary" :icon="Plus" data-testid="cdk-add"
          :disabled="!!pending" @click="creating = true">{{ t('add') }}</el-button>
      </header>
      <form class="tools" @submit.prevent="search()">
        <el-input id="cdk-filter" v-model="term" clearable maxlength="64" :aria-label="t('name')" :placeholder="t('name')" />
        <el-button native-type="submit" :icon="Search" type="primary">{{ t('search') }}</el-button>
        <el-button @click="search(true)">{{ t('reset') }}</el-button>
        <el-button :icon="Refresh" :loading="loading" @click="load(page)">{{ t('refresh') }}</el-button>
      </form>
      <el-alert v-if="pending && !creating && can('add')" :closable="false" :title="t('pending')" type="warning">
        <div class="request">{{ t('request') }} {{ pending }}</div>
        <el-button :disabled="loading || failed" @click="clearPending">{{ t('checked') }}</el-button>
      </el-alert>
      <el-alert v-if="failed" :closable="false" :title="t('failed')" type="error">
        <el-button @click="load(page)">{{ t('retry') }}</el-button>
      </el-alert>
      <el-table v-else v-loading="loading" border :data="rows" row-key="id" :empty-text="t('empty')">
        <el-table-column prop="id" :label="t('id')" width="90" />
        <el-table-column :label="t('name')" min-width="175">
          <template #default="{ row }">
            <strong>{{ row.batchName }}</strong>
            <div><el-tag size="small" :type="row.enabled ? 'success' : 'info'">{{ t(row.enabled ? 'on' : 'off') }}</el-tag></div>
          </template>
        </el-table-column>
        <el-table-column prop="rechargeAmount" :label="t('amount')" min-width="104" />
        <el-table-column :label="t('bag')" min-width="110">
          <template #default="{ row }">{{ row.giftBagId === '0' ? t('noBag') : '#' + row.giftBagId }}</template>
        </el-table-column>
        <el-table-column prop="totalCount" :label="t('count')" min-width="90" />
        <el-table-column prop="maxExchange" :label="t('max')" min-width="126" />
        <el-table-column :label="t('used')" min-width="146">
          <template #default="{ row }">{{ row.usedCount }} / {{ row.totalCount * row.maxExchange }}</template>
        </el-table-column>
        <el-table-column :label="t('period')" min-width="184">
          <template #default="{ row }">{{ row.exchangeStart || t('from') }}<br />{{ row.exchangeEnd || t('until') }}</template>
        </el-table-column>
        <el-table-column prop="remark" :label="t('remark')" min-width="148" />
        <el-table-column :label="t('created')" min-width="172">
          <template #default="{ row }">{{ row.createBy }}<br />{{ row.createTime }}</template>
        </el-table-column>
        <el-table-column v-if="showCodes || can('remove')" fixed="right" :label="t('actions')" width="165">
          <template #default="{ row }">
            <div class="actions">
              <el-button v-if="showCodes" link type="primary" :disabled="loading" :data-testid="'view-' + row.id"
                @click="open('view', row as Batch)">{{ t('view') }}</el-button>
              <el-button v-if="allowExport" link type="primary" :disabled="loading" :data-testid="'export-' + row.id"
                @click="open('export', row as Batch)">{{ t('export') }}</el-button>
              <el-button v-if="can('remove')" link type="danger" :disabled="loading || row.usedCount !== 0"
                :data-testid="'remove-' + row.id" @click="open('remove', row as Batch)">{{ t('remove') }}</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination v-if="total" class="pages" background layout="total, prev, pager, next" :pager-count="5"
        :current-page="page" :page-size="20" :total="total" :disabled="loading" @current-change="load" />
      <CreateBatchDialog v-if="creating && can('add')" @cancel="creating = false" @started="started" @created="created" />
      <el-dialog v-if="action" :model-value="true" append-to-body :title="t(action.kind)" width="min(94vw,680px)" top="6vh"
        :show-close="!busy || action.kind !== 'remove'" :close-on-click-modal="false"
        :close-on-press-escape="!busy || action.kind !== 'remove'" @close="close">
        <div class="details">
          <h3>#{{ action.batch.id }} · {{ action.batch.batchName }} · {{ t('count') }} {{ action.batch.totalCount }}</h3>
          <p>{{ t(action.kind === 'view' ? 'viewHint' : action.kind === 'remove' ? 'removeHint' : 'exportHint') }}</p>
          <el-alert v-if="problem" :title="t(action.kind === 'remove' ? 'removeFailed' : 'failed')" :closable="false" type="error" />
          <el-input v-if="action.kind === 'remove'" id="cdk-delete-id" v-model="confirmation" :aria-label="t('confirmId')"
            :placeholder="t('confirmId')" :disabled="busy" maxlength="19" />
          <template v-if="codes">
            <el-table v-loading="busy" :data="codes" row-key="id" border max-height="45vh">
              <el-table-column prop="id" label="ID" width="88" />
              <el-table-column :label="t('key')" min-width="222">
                <template #default="{ row }"><code>{{ row.code }}</code></template>
              </el-table-column>
              <el-table-column :label="t('times')" min-width="118">
                <template #default="{ row }">{{ row.exchangeCount }} / {{ row.maxExchange }}</template>
              </el-table-column>
              <el-table-column :label="t('state')" min-width="112">
                <template #default="{ row }">{{ t('code' + row.status) }}</template>
              </el-table-column>
            </el-table>
            <el-pagination class="pages" layout="prev, pager, next" :page-size="20" :pager-count="5" :disabled="busy"
              :current-page="detailPage" :total="action.batch.totalCount" @current-change="perform" />
          </template>
        </div>
        <template #footer>
          <div class="actions">
            <el-button :disabled="busy && action.kind === 'remove'" @click="close">{{ t(codes ? 'close' : 'cancel') }}</el-button>
            <el-button v-if="!codes" :type="action.kind === 'remove' ? 'danger' : 'primary'" :loading="busy"
              :disabled="action.kind === 'remove' && (confirmation !== action.batch.id || problem)"
              data-testid="cdk-action" @click="perform()">
              {{ t(action.kind === 'view' ? 'reveal' : action.kind === 'export' ? 'download' : 'deleteConfirm') }}
            </el-button>
          </div>
        </template>
      </el-dialog>
    </template>
  </section>
</template>

<style scoped>
.cdk { container-type: inline-size; }
header, .tools, .actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
header { justify-content: space-between; padding-bottom: 12px; border-bottom: 1px solid var(--line); }
p { color: var(--muted); font-size: 13px; line-height: 1.55; margin: 5px 0; }
.tools { margin-block: 14px; }
.tools .el-input { max-width: 310px; }
.actions, .pages { justify-content: flex-end; }
.actions { gap: 4px; }
.actions .el-button, .tools .el-button { margin: 0; }
.el-alert { margin-block: 10px; }
.request { overflow-wrap: anywhere; margin-block: 6px; }
.pages { flex-wrap: wrap; margin-top: 14px; gap: 6px 0; }
.details { min-width: 0; overflow-wrap: anywhere; }
.details p { margin: 10px 0; }
code { user-select: all; color: var(--ink); }
@container (max-width: 600px) {
  .tools .el-input { max-width: none; }
  .pages { justify-content: center; }
}
@media (max-width: 540px) {
  .pages :deep(.el-pager li), .pages :deep(button) { min-width: 25px; margin: 0 1px; }
}
</style>
