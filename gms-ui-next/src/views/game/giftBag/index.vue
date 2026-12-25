<script setup lang="ts">
import { computed, onActivated, onBeforeUnmount, onDeactivated, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import { canChange, changeBag, listBags, type BagAction, type Change, type GiftBag } from '@maple/api/giftBag'
import { sessionRevision } from '@maple/utils/auth'
import BagDialog from './BagDialog.vue'
import messages from './messages'

defineOptions({ name: 'GiftBagManagement' })
const { t } = useI18n({ useScope: 'local', messages })
import { useNativeAction } from '@maple/utils/operation'
const native = useNativeAction('gifts')
const can = (action: BagAction['kind']) => {
  const op = action === 'create' ? 'add' : action === 'view' ? 'list' : action
  return native(op, 'game:gift:' + op)
}
const allowed = computed(() => can('view'))
const rows = ref<GiftBag[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const search = ref('')
const status = ref<0 | 1 | undefined>()
const draft = ref<BagAction>()
const loading = ref(false)
const pending = ref(false)
const failed = ref(false)
const uncertain = ref(false)
const disabled = computed(() => loading.value || pending.value || failed.value)
let query: { search: string; enabled?: 0 | 1 } = { search: '' }
let active = false
let read: AbortController | undefined

async function load(next = page.value): Promise<void> {
  if (!active || !allowed.value || pending.value) return
  read?.abort()
  read = new AbortController()
  const { signal } = read
  loading.value = true
  failed.value = false
  page.value = next
  try {
    const result = await listBags({ ...query, page: next, size: size.value }, signal)
    if (signal.aborted) return
    const last = Math.max(1, Math.ceil(result.totalRow / size.value))
    if (next > last) return load(last)
    rows.value = result.records
    total.value = result.totalRow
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
function filter(reset = false) {
  if (reset) {
    search.value = ''
    status.value = undefined
  }
  query = { search: search.value.trim(), enabled: status.value }
  void load(1)
}
function move(value: number) {
  if (page.value !== value) void load(value)
}
function resize(value: number) {
  size.value = value
  void load(1)
}
function open(action: BagAction) {
  if (draft.value || disabled.value || !allowed.value || !can(action.kind) ||
      (action.kind !== 'create' && !canChange(action.row, action.kind))) return
  draft.value = action
}
async function submit(change: Change) {
  const current = draft.value
  if (!active || disabled.value || !current || !allowed.value || !can(change.kind) || change.kind !== current.kind) return
  if (current.kind !== 'create' && (change.kind === 'create' || current.row.id !== change.data.id ||
    current.row.revision !== change.data.revision || !canChange(current.row, change.kind))) return
  const session = sessionRevision()
  pending.value = true
  uncertain.value = false
  try {
    const id = await changeBag(change)
    if (active && session === sessionRevision()) ElMessage.success(t('saved', { id }))
  } catch {
    // A lost acknowledgement must not cause automatic resubmission.
    if (session === sessionRevision()) uncertain.value = true
  } finally {
    pending.value = false
    if (session === sessionRevision()) {
      draft.value = undefined
      if (active) {
        if (change.kind === 'create' && !uncertain.value) filter(true)
        else void load()
      }
    }
  }
}
function enter() {
  if (active) return
  active = true
  void load()
}
function leave() {
  active = false
  read?.abort()
  draft.value = undefined
}
onMounted(enter)
onActivated(enter)
onDeactivated(leave)
onBeforeUnmount(leave)
</script>

<template>
  <section class="page-panel bags" data-testid="bags">
    <el-alert v-if="!allowed" :title="t('denied')" type="error" :closable="false" />
    <template v-else>
      <el-form class="filters" label-position="top" :disabled="pending" @submit.prevent="filter()">
        <el-form-item :label="t('lookup')">
          <el-input id="bag-search" v-model="search" maxlength="64" clearable />
        </el-form-item>
        <el-form-item :label="t('status')">
          <el-select v-model="status" data-testid="bag-status" clearable :placeholder="t('all')">
            <el-option :value="1" :label="t('on')" /><el-option :value="0" :label="t('off')" />
          </el-select>
        </el-form-item>
        <div class="actions">
          <el-button native-type="submit" type="primary" :icon="Search">{{ t('find') }}</el-button>
          <el-button @click="filter(true)">{{ t('reset') }}</el-button>
        </div>
      </el-form>
      <header>
        <h2>{{ t('catalogue') }} <small>{{ total }}</small></h2>
        <el-button :icon="Refresh" :loading="loading" :disabled="pending" @click="load()">{{ t('refresh') }}</el-button>
        <el-button v-if="can('create')" type="primary" data-testid="bag-create" :disabled="disabled"
          :icon="Plus" @click="open({ kind: 'create' })">{{ t('create') }}</el-button>
      </header>
      <el-alert v-if="uncertain" type="warning" :title="t('uncertain')" @close="uncertain = false" />
      <el-alert v-if="failed" :title="t('failed')" type="error" :closable="false">
        <el-button size="small" @click="load()">{{ t('retry') }}</el-button>
      </el-alert>
      <template v-else>
        <el-table v-loading="loading" :data="rows" row-key="id" border :empty-text="t('empty')">
          <el-table-column prop="id" label="ID" min-width="78" />
          <el-table-column :label="t('name')" min-width="170">
            <template #default="{ row }">
              <el-button link type="primary" class="name" :disabled="disabled" :data-testid="'bag-view-' + row.id"
                @click="open({ kind: 'view', row: row as GiftBag })">{{ row.name || '#' + row.id }}</el-button>
              <p v-if="row.remark" class="hint">{{ row.remark }}</p>
            </template>
          </el-table-column>
          <el-table-column :label="t('status')" min-width="94">
            <template #default="{ row }">
              <el-tag :type="row.enabled ? 'success' : 'info'" size="small">{{ t(row.enabled ? 'on' : 'off') }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column :label="t('validity')" min-width="164">
            <template #default="{ row }">
              <span v-if="row.exchangeMode === 1">{{ t('permanent') }}</span>
              <template v-else>{{ row.exchangeStart || '—' }}<br />{{ row.exchangeEnd || '—' }}</template>
            </template>
          </el-table-column>
          <el-table-column prop="sponsorPrice" :label="t('points')" min-width="96" />
          <el-table-column :label="t('links')" min-width="197">
            <template #default="{ row }">
              {{ t('linked', { c: row.batches, p: row.products, n: row.published }) }}
            </template>
          </el-table-column>
          <el-table-column v-if="can('edit') || can('toggle') || can('remove')" :label="t('actions')" min-width="192">
            <template #default="{ row }">
              <div class="actions">
                <el-button v-if="can('edit')" link type="primary" :disabled="disabled" :data-testid="'bag-edit-' + row.id"
                  @click="open({ kind: 'edit', row: row as GiftBag })">{{ t('edit') }}</el-button>
                <el-button v-if="can('toggle')" link type="primary" :data-testid="'bag-toggle-' + row.id"
                  :disabled="disabled || !canChange(row as GiftBag, 'toggle')"
                  @click="open({ kind: 'toggle', row: row as GiftBag })">{{ t(row.enabled ? 'disable' : 'enable') }}</el-button>
                <el-button v-if="can('remove')" link type="danger" :data-testid="'bag-remove-' + row.id"
                  :disabled="disabled || !canChange(row as GiftBag, 'remove')"
                  @click="open({ kind: 'remove', row: row as GiftBag })">{{ t('remove') }}</el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
        <p class="hint">{{ t('linkRules') }}</p>
        <el-pagination class="pages" background layout="total, sizes, prev, pager, next, jumper" :pager-count="5"
          :current-page="page" :page-size="size" :page-sizes="[10, 20, 50, 100]" :total="total" :disabled="pending"
          @current-change="move" @size-change="resize" />
      </template>
      <BagDialog v-if="draft && can(draft.kind)" :action="draft" :busy="pending"
        @close="draft = undefined" @approve="submit" />
    </template>
  </section>
</template>

<style scoped>
.bags { container-type: inline-size; }
.filters { display: grid; grid-template-columns: minmax(0,1fr) minmax(132px,220px) auto; gap: 12px;
  align-items: end; border-bottom: 1px solid var(--line); padding-bottom: 14px; }
.filters :deep(.el-form-item) { margin: 0; min-width: 0; }
.filters :deep(.el-form-item__label) { margin-bottom: 4px; }
header, .actions { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
header { margin: 14px 0; }
header .el-button, .actions .el-button { margin: 0; }
h2 { margin-right: auto; }
small, .hint { color: var(--muted); font-weight: 400; font-size: 12px; }
.hint { margin-top: 8px; overflow-wrap: anywhere; }
.name { white-space: normal; text-align: left; max-width: 100%; }
.name :deep(span) { display: block; overflow-wrap: anywhere; }
.el-alert { margin-bottom: 12px; }
.pages { justify-content: flex-end; flex-wrap: wrap; margin-top: 14px; gap: 10px 0; }
@container (max-width: 650px) {
  .filters { grid-template-columns: minmax(0,1fr) minmax(0,1fr); }
  .filters .actions, header h2 { grid-column: 1 / -1; flex-basis: 100%; }
  .pages { justify-content: center; }
  .pages :deep(.el-pagination__sizes), .pages :deep(.el-pagination__jump) { margin: 0; }
  .pages :deep(.el-pager li), .pages :deep(button) { min-width: 27px; margin: 0 1px; }
}
</style>
