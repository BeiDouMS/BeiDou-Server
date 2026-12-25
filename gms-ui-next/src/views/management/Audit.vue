<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Search, Refresh } from '@element-plus/icons-vue'
import request from '@maple/utils/request'
import { base, permissionName, auditPermissions } from './accessLabels'

defineOptions({ name: 'Audit' })
const { t, locale } = useI18n({ useScope: 'local', messages: {
  'zh-CN': {
    actor: '操作账号', who: '完整账号名', query: '查询', reset: '重置', time: '操作时间', id: '编号',
    action: '权限项', target: '操作或目标', result: '结果', pending: '待确认', all: '全部', success: '成功', rejected: '拒绝', error: '失败',
    empty: '没有匹配的审计记录', retry: '重试', failed: '审计记录加载失败', forbidden: '无权查看操作审计',
    cap: '最多翻阅前 50,000 页，请按操作账号缩小范围。'
  },
  'en-US': {
    actor: 'Operator', who: 'Exact account name', query: 'Search', reset: 'Reset', time: 'Time', id: 'ID',
    action: 'Permission', target: 'Operation or target', result: 'Result', pending: 'Unconfirmed', all: 'All', success: 'Success', rejected: 'Denied', error: 'Failed',
    empty: 'No matching audit entries', retry: 'Retry', failed: 'Could not load the audit log', forbidden: 'Audit access denied',
    cap: 'Only the first 50,000 pages are available. Filter by operator.'
  }
} })
type AuditRow = {
  id: number | string, actor: string, permissionKey: string, operation: string, resultCode: number, occurredAt: string | number
}
import { useNativeAction } from '@maple/utils/operation'
const native = useNativeAction('audit')
const actor = ref('')
const page = ref(1)
const total = ref(0)
const rows = ref<AuditRow[]>([])
const loading = ref(false)
const failed = ref(false)
const permission = ref('')
const status = ref('')
let before: string | undefined
let applied = { actor: '', permission: '', result: '' }
let reader: AbortController | undefined

function time(value: string | number) {
  const date = new Date(value)
  return Number.isNaN(date.valueOf()) ? value : date.toLocaleString(locale.value)
}
function result(code: number) {
  if (code === 0) return 'pending'
  if (code === 20000 || (code >= 200 && code < 300)) return 'success'
  return code === 401 || code === 403 ? 'rejected' : 'error'
}
function search() {
  before = undefined
  applied = { actor: actor.value.trim(), permission: permission.value, result: status.value }
  void load(1)
}
async function load(next: number): Promise<void> {
  if (!native('query', 'system:audit:list')) return
  reader?.abort()
  reader = new AbortController()
  const { signal } = reader
  loading.value = true
  failed.value = false
  page.value = next
  try {
    const data = await request.get<{ records: AuditRow[], totalRow: number, before?: string }>(base + '/audit',
      { params: { ...applied, page: next, before }, signal })
    if (signal.aborted) return
    if (!Array.isArray(data?.records) || !Number.isSafeInteger(data.totalRow) || data.totalRow < 0) throw new Error()
    if (next > 1 && next > Math.ceil(data.totalRow / 20)) return load(1)
    before = data.before
    rows.value = data.records
    total.value = data.totalRow
  } catch {
    if (signal.aborted) return
    rows.value = []
    failed.value = true
  } finally {
    if (!signal.aborted) loading.value = false
  }
}
onMounted(search)
onBeforeUnmount(() => reader?.abort())
</script>

<template>
  <section class="page-panel">
    <el-alert v-if="!native('query', 'system:audit:list')" :title="t('forbidden')" type="error" :closable="false" />
    <template v-else>
      <form @submit.prevent="search">
        <label for="audit-actor">{{ t('actor') }}</label>
        <el-input id="audit-actor" v-model="actor" :placeholder="t('who')" maxlength="64" clearable />
        <el-select v-model="permission" data-testid="audit-permission" clearable filterable :aria-label="t('action')" :placeholder="t('action')">
          <el-option v-for="key in auditPermissions" :key="key" :label="permissionName(key, locale)" :value="key" />
        </el-select>
        <el-select v-model="status" data-testid="audit-result" clearable :aria-label="t('result')" :placeholder="t('result')">
          <el-option v-for="key in ['success','rejected','error','pending']" :key="key" :label="t(key)" :value="key" />
        </el-select>
        <el-button type="primary" :icon="Search" native-type="submit" :loading="loading">{{ t('query') }}</el-button>
        <el-button :icon="Refresh" @click="actor = ''; status = ''; permission = ''; search()">{{ t('reset') }}</el-button>
      </form>
      <el-alert v-if="failed" type="error" :closable="false" :title="t('failed')">
        <el-button type="primary" link @click="load(page)">{{ t('retry') }}</el-button>
      </el-alert>
      <template v-else>
        <el-table v-loading="loading" :data="rows" :empty-text="t('empty')" row-key="id" stripe>
          <el-table-column prop="id" :label="t('id')" width="92" />
          <el-table-column :label="t('time')" width="200">
            <template #default="{ row }">{{ time(row.occurredAt) }}</template>
          </el-table-column>
          <el-table-column prop="actor" :label="t('actor')" min-width="130" show-overflow-tooltip />
          <el-table-column :label="t('action')" min-width="185">
            <template #default="{ row }">{{ permissionName(row.permissionKey, locale) }}<small>{{ row.permissionKey }}</small></template>
          </el-table-column>
          <el-table-column prop="operation" :label="t('target')" min-width="220" show-overflow-tooltip />
          <el-table-column :label="t('result')" width="146" fixed="right">
            <template #default="{ row }">
              <el-tag size="small" :type="result(row.resultCode) === 'success' ? 'success' : row.resultCode === 0 ? 'warning' : 'danger'">
                {{ t(result(row.resultCode)) }} · {{ row.resultCode }}
              </el-tag>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination :page-size="20" :total="Math.min(total, 1000000)" :current-page="page" layout="total, prev, pager, next"
          :pager-count="5" @current-change="load" />
        <small v-if="total > 1000000">{{ t('cap') }}</small>
      </template>
    </template>
  </section>
</template>
<style scoped>
form { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin-bottom: 16px; }
.el-input, .el-select { width: min(218px, 100%); }
.el-button { margin-left: 0; }
.el-pagination { overflow-x: auto; margin-top: 14px; }
small { display: block; font-size: 12px; color: var(--muted); }
</style>
