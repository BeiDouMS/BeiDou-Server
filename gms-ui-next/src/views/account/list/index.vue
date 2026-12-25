<script setup lang="ts">
import { useUserStore } from '@maple/store/modules/user'
const user = useUserStore()
import { onBeforeUnmount, onDeactivated, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { Plus, Refresh, RefreshRight, Search, View } from '@element-plus/icons-vue'
import { useNativeAction } from '@maple/utils/operation'
import { listAccounts, type Account, type AccountAction, type AccountQuery } from './api'
import AccountDetails from './AccountDetails.vue'
import CreateAccount from './CreateAccount.vue'
import Maintenance from './Maintenance.vue'
import messages from './messages'

defineOptions({ name: 'AccountList' })
const { t } = useI18n({ useScope: 'local', messages })
const allowed = useNativeAction('accounts')
const ranges = [
  { label: 'lastlogin', from: 'lastLoginStart', to: 'lastLoginEnd' },
  { label: 'createdat', from: 'createdAtStart', to: 'createdAtEnd' }
] as const
const filters = ref<Omit<AccountQuery, 'id'> & { id?: string }>({})
const rows = ref<Account[]>([])
const page = ref(1)
const size = ref(10)
const total = ref(0)
const loading = ref(false)
const failed = ref(false)
const selected = ref<Account>()
const creating = ref(false)
const operation = ref<{ account: Account, action: AccountAction }>()

function actions(account: Account): AccountAction[] {
  if (account.id === user.id || account.webadmin) return []
  const available: AccountAction[] = ['edit', 'reset', account.banned ? 'unban' : 'ban', 'remove']
  return available.filter(action => allowed(action, 'game:account:' + action))
}

function open(account: Account, action: AccountAction) {
  if (loading.value || operation.value || !actions(account).includes(action)) return
  operation.value = { account, action }
}
let query: AccountQuery = {}
let pending: AbortController | undefined

async function load(): Promise<void> {
  pending?.abort()
  pending = new AbortController()
  const { signal } = pending
  loading.value = true
  failed.value = false
  try {
    const data = await listAccounts(page.value, size.value, query, signal)
    if (signal.aborted) return
    const lastPage = Math.max(1, Math.ceil(data.totalRow / size.value))
    if (page.value > lastPage) {
      page.value = lastPage
      return load()
    }
    rows.value = data.records
    total.value = data.totalRow
  } catch {
    if (signal.aborted) return
    failed.value = true
    rows.value = []
  } finally {
    if (!signal.aborted) loading.value = false
  }
}

function search() {
  const { id, name } = filters.value
  if (id && (!/^\d+$/.test(id) || Number(id) < 1 || Number(id) > 2147483647)) {
    ElMessage.warning(t('invalidId'))
    return
  }
  const next: AccountQuery = { id: id ? Number(id) : undefined, name: name?.trim() || undefined }
  for (const { from, to } of ranges) {
    const start = filters.value[from]
    const end = filters.value[to]
    if (start && end && start > end) {
      ElMessage.warning(t('invalidRange'))
      return
    }
    next[from] = start || undefined
    next[to] = end || undefined
  }
  // Paging and refreshing should only use the last submitted filters.
  query = next
  page.value = 1
  void load()
}

function reset() {
  filters.value = {}
  search()
}

function changePage(nextPage: number) {
  if (nextPage === page.value) return
  page.value = nextPage
  void load()
}

function changeSize(nextSize: number) {
  size.value = nextSize
  page.value = 1
  void load()
}

onMounted(load)
onBeforeUnmount(() => pending?.abort())
onDeactivated(() => {
  selected.value = undefined
  creating.value = false
  operation.value = undefined
})
</script>

<template>
  <section class="page-panel accounts">
    <el-form class="filters" :model="filters" label-position="top" @submit.prevent="search">
      <el-form-item :label="t('id')">
        <el-input v-model.trim="filters.id" clearable inputmode="numeric" :placeholder="t('idHint')" />
      </el-form-item>
      <el-form-item :label="t('name')">
        <el-input v-model="filters.name" clearable :placeholder="t('nameHint')" />
      </el-form-item>
      <el-form-item v-for="{ label, from, to } in ranges" :key="label" :label="t(label)">
        <div class="dates">
          <el-date-picker v-model="filters[from]" type="date" value-format="YYYY-MM-DD"
            :placeholder="t('start')" :aria-label="t(label) + ' ' + t('start')" />
          <span>–</span>
          <el-date-picker v-model="filters[to]" type="date" value-format="YYYY-MM-DD"
            :placeholder="t('end')" :aria-label="t(label) + ' ' + t('end')" />
        </div>
      </el-form-item>
      <div class="search-actions">
        <el-button type="primary" :icon="Search" native-type="submit">{{ t('search') }}</el-button>
        <el-button :icon="Refresh" @click="reset">{{ t('reset') }}</el-button>
      </div>
    </el-form>

    <div class="toolbar">
      <el-button v-if="allowed('add', 'game:account:add')" type="primary" plain :icon="Plus" @click="creating = true">{{ t('create') }}</el-button>
      <el-button class="refresh" circle :loading="loading" :icon="RefreshRight"
        :title="t('refresh')" :aria-label="t('refresh')" @click="load" />
    </div>

    <el-alert v-if="failed" type="error" :closable="false" show-icon :title="t('loadError')">
      <el-button type="primary" link @click="load">{{ t('retry') }}</el-button>
    </el-alert>
    <template v-else>
      <el-table v-loading="loading" :data="rows" row-key="id" :empty-text="t('empty')" stripe>
        <el-table-column prop="id" :label="t('id')" width="108" />
        <el-table-column prop="name" :label="t('name')" min-width="144" show-overflow-tooltip />
        <el-table-column :label="t('login')" width="124" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.loggedin === 2 ? 'success' : row.loggedin === 1 ? 'warning' : 'info'">
              {{ t(row.loggedin === 2 ? 'online' : row.loggedin === 1 ? 'switching' : 'offline') }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('status')" width="106" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.banned ? 'danger' : 'success'" :title="row.banned ? row.banreason : undefined">
              {{ t(row.banned ? 'banned' : 'normal') }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('gender')" width="92" align="center">
          <template #default="{ row }">
            {{ t(row.gender === 0 ? 'male' : row.gender === 1 ? 'female' : 'unset') }}
          </template>
        </el-table-column>
        <el-table-column prop="lastlogin" :label="t('lastlogin')" min-width="176" />
        <el-table-column prop="createdat" :label="t('createdat')" min-width="176" />
        <el-table-column :label="t('actions')" fixed="right" width="146" align="center">
          <template #default="{ $index }">
            <div class="row-actions">
              <el-button v-if="allowed('query', 'game:character:query')" link type="primary" :icon="View" @click="selected = rows[$index]">{{ t('details') }}</el-button>
              <el-dropdown v-if="actions(rows[$index]).length" trigger="click" :disabled="loading"
                @command="(action: AccountAction) => open(rows[$index], action)">
                <el-button link type="primary" :data-testid="'manage-' + rows[$index].id">{{ t('manage') }} ▾</el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item v-for="action in actions(rows[$index])" :key="action" :command="action"
                      :data-testid="'account-' + action" :divided="action === 'remove'">
                      <span :class="{ danger: action === 'remove' }">{{ t('action.' + action) }}</span>
                    </el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination class="paging" background layout="total, sizes, prev, pager, next" :pager-count="5"
        :total="total" :current-page="page" :page-size="size" :page-sizes="[10, 20, 50, 100]"
        @current-change="changePage" @size-change="changeSize" />
    </template>
    <AccountDetails v-if="selected" :key="selected.id" :account="selected" @closed="selected = undefined" />
    <CreateAccount v-if="creating" @closed="creating = false" @created="load" />
    <Maintenance v-if="operation" :account="operation.account" :action="operation.action"
      @closed="operation = undefined" @changed="load" />
  </section>
</template>

<style scoped>
.accounts { min-width: 0; container-type: inline-size; }
.row-actions { display: flex; align-items: center; justify-content: center; gap: 8px; }
.danger { color: var(--el-color-danger); }
.filters {
  display: grid;
  grid-template-columns: minmax(120px, 1fr) minmax(148px, 1fr) repeat(2, minmax(294px, 2fr)) auto;
  align-items: end;
  gap: 12px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.filters :deep(.el-form-item) { margin-bottom: 0; min-width: 0; }
.filters :deep(.el-form-item__label) { margin-bottom: 4px; }
.dates { display: grid; width: 100%; gap: 6px; grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr); }
.dates :deep(.el-date-editor) { width: 100%; min-width: 0; }
.search-actions { display: flex; }
.toolbar { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin: 14px 0; }
.toolbar .refresh { margin-left: auto; }
.paging { margin-top: 16px; justify-content: flex-end; flex-wrap: wrap; row-gap: 10px; }
@container (max-width: 1160px) {
  .filters { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@container (max-width: 615px) {
  .filters .el-form-item:nth-child(n + 3), .search-actions { grid-column: 1 / -1; }
  .paging { justify-content: center; }
  .paging :deep(.el-pagination__sizes) { margin-right: 0; }
  .paging::before { content: ''; flex-basis: 100%; order: 1; height: 0; }
  .paging :deep(.btn-prev), .paging :deep(.el-pager), .paging :deep(.btn-next) { order: 2; }
  .paging { row-gap: 5px; }
}
@container (max-width: 300px) {
  .dates { grid-template-columns: 1fr; }
  .dates span { display: none; }
}
</style>
