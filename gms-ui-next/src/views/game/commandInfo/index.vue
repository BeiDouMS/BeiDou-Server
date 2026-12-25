<template>
  <section class="page-panel">
    <form @submit.prevent="apply">
      <el-input v-model="syntax" :placeholder="t('syntax')" :aria-label="t('syntax')" clearable />
      <el-select v-model="level" :placeholder="t('level')" :aria-label="t('level')" clearable>
        <el-option v-for="n in [0,1,2,3,4,5,6]" :key="n" :value="n" :label="String(n)" />
      </el-select>
      <el-select v-model="enabled" :placeholder="t('status')" :aria-label="t('status')" clearable>
        <el-option :label="t('on')" :value="true" /><el-option :label="t('off')" :value="false" />
      </el-select>
      <el-button native-type="submit" type="primary" :icon="Search" :loading="loading">{{ t('search') }}</el-button>
      <el-button :icon="Refresh" @click="reset">{{ t('reset') }}</el-button>
    </form>
    <el-table v-loading="loading" :data="rows" :empty-text="failed ? t('failed') : t('empty')" stripe>
      <el-table-column prop="syntax" :label="t('syntax')" min-width="150" />
      <el-table-column prop="description" :label="t('description')" min-width="235" />
      <el-table-column prop="clazz" :label="t('clazz')" min-width="160" show-overflow-tooltip />
      <el-table-column prop="level" :label="t('level')" width="120" align="center" />
      <el-table-column prop="defaultLevel" :label="t('original')" width="140" align="center" />
      <el-table-column :label="t('status')" width="104" align="center">
        <template #default="{ row }"><el-tag :type="row.enabled ? 'success' : 'info'">{{ t(row.enabled ? 'on' : 'off') }}</el-tag></template>
      </el-table-column>
      <el-table-column v-if="canEdit" fixed="right" :label="t('actions')" width="92" align="center">
        <template #default="{ row }">
          <el-button link type="primary" :disabled="loading || saving || !valid(row as Command)" @click="open(row as Command)">
            {{ t('edit') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination v-if="!failed" layout="total, sizes, prev, pager, next" :pager-count="5" :page-sizes="[10,20,50,100]"
      :page-size="size" :current-page="page" :total="total" @size-change="changeSize" @current-change="load" />
    <el-dialog :model-value="!!draft" :title="t(review ? 'check' : 'title')" width="min(470px, 94vw)"
      append-to-body destroy-on-close :close-on-click-modal="false" :show-close="!saving"
      :close-on-press-escape="!saving" @close="close">
      <div v-if="draft" class="command-editor">
        <dl>
          <dt>{{ t('syntax') }}</dt><dd><strong>{{ draft.row.syntax }}</strong></dd>
          <dt>{{ t('clazz') }}</dt><dd>{{ draft.row.clazz }}</dd>
          <dt>{{ t('original') }}</dt><dd>{{ draft.row.defaultLevel }}</dd>
          <dt>{{ t('description') }}</dt><dd>{{ draft.row.description || '—' }}</dd>
          <dt>{{ t('level') }}</dt>
          <dd v-if="review">{{ draft.row.level }} → {{ draft.level }}</dd>
          <dd v-else>
            <el-select v-model="draft.level" :aria-label="t('level')" data-testid="command-level">
              <el-option v-for="n in [0,1,2,3,4,5,6]" :key="n" :value="n" :label="String(n)" />
            </el-select>
          </dd>
          <dt>{{ t('status') }}</dt>
          <dd v-if="review">{{ t(draft.row.enabled ? 'on' : 'off') }} → {{ t(draft.enabled ? 'on' : 'off') }}</dd>
          <dd v-else>
            <el-switch v-model="draft.enabled" :aria-label="t('status')" />
            {{ t(draft.enabled ? 'on' : 'off') }}
          </dd>
        </dl>
        <p>{{ t('impact') }}</p>
        <p v-if="expanded" class="warning" role="alert">{{ t(draft.level === 0 ? 'players' : 'lower') }}</p>
        <el-checkbox v-if="review && expanded" v-model="accepted" :disabled="saving">{{ t('accept') }}</el-checkbox>
      </div>
      <template #footer>
        <el-button :disabled="saving" @click="close">{{ t('cancel') }}</el-button>
        <el-button v-if="review" :disabled="saving" @click="review = false">{{ t('back') }}</el-button>
        <el-button v-if="review" type="primary" :disabled="!changed || (expanded && !accepted)" :loading="saving" @click="save">
          {{ t('save') }}
        </el-button>
        <el-button v-else type="primary" :disabled="!changed" @click="check">{{ t('check') }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>
<script setup lang="ts">
import { computed, onActivated, onBeforeUnmount, onDeactivated, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { Search, Refresh } from '@element-plus/icons-vue'
import { useUserStore } from '@maple/store/modules/user'
import { useNativeAction } from '@maple/utils/operation'
import request from '@maple/utils/request'

defineOptions({ name: 'CommandInfo' })
const { t } = useI18n({ useScope: 'local', messages: {
  'zh-CN': { syntax: '指令名称', description: '说明', clazz: '实现类', level: '权限等级', original: '默认等级', status: '启用状态',
    on: '启用', off: '停用', search: '查询', reset: '重置', failed: '加载失败，请重新查询', empty: '暂无指令',
    actions: '操作', edit: '编辑', title: '编辑 GM 指令', check: '核对变更', cancel: '取消', back: '返回', save: '确认生效',
    impact: '保存后立即影响游戏内后续调用。等级为最低使用权限，0 代表普通玩家。仅修改当前指令名称对应的配置。',
    players: '此操作会向普通玩家开放该指令，请核对它对角色、资产和服务器的影响。',
    lower: '此操作将扩大可用此指令的人员范围。', accept: '我已核对新增的使用权限',
    saved: '指令配置已生效', verify: '未确认保存结果。请核对最新配置后再操作。' },
  'en-US': { syntax: 'Command', description: 'Description', clazz: 'Class', level: 'Access level', original: 'Default level', status: 'Status',
    on: 'Enabled', off: 'Disabled', search: 'Search', reset: 'Reset', failed: 'Load failed. Retry search.', empty: 'No commands found',
    actions: 'Actions', edit: 'Edit', title: 'Edit GM command', check: 'Review changes', cancel: 'Cancel', back: 'Back', save: 'Apply changes',
    impact: 'The new minimum level applies to future uses of this command name only. Level 0 allows regular players.',
    players: 'Regular players will be able to use this command. Check its effects on characters, assets and the server.',
    lower: 'More people will be able to use this command.', accept: 'I reviewed the expanded access',
    saved: 'Command settings applied.', verify: 'Save not confirmed. Check the latest settings before trying again.' }
} })
type Command = { id: number, syntax: string, description?: string, clazz: string, level: number, defaultLevel: number, enabled: boolean }
const user = useUserStore()
const allowed = useNativeAction('commands')
const canEdit = computed(() => user.root && allowed('edit', 'game:command:edit'))
const draft = ref<{ row: Command, level: number, enabled: boolean }>()
const review = ref(false)
const accepted = ref(false)
const saving = ref(false)
const changed = computed(() => !!draft.value && canEdit.value && (draft.value.level !== draft.value.row.level ||
  draft.value.enabled !== draft.value.row.enabled))
const expanded = computed(() => !!draft.value?.enabled && (!draft.value.row.enabled ||
  draft.value.level < draft.value.row.level || draft.value.level < draft.value.row.defaultLevel))
const rows = ref<Command[]>([])
const page = ref(1)
const total = ref(0)
const syntax = ref('')
const enabled = ref<boolean>()
const level = ref<number>()
const size = ref(20)
const loading = ref(false)
const failed = ref(false)
let query: { syntax?: string, enabled?: boolean, level?: number, levelList?: number[] } = {}
let seq = 0
let active = true
const validLevel = (n: number) => Number.isInteger(n) && n >= 0 && n <= 6
function valid(row: Command) {
  return Number.isSafeInteger(row.id) && row.id > 0 && !!row.syntax && !!row.clazz &&
    validLevel(row.level) && validLevel(row.defaultLevel) && typeof row.enabled === 'boolean'
}
function open(row: Command) {
  if (!active || !canEdit.value || loading.value || saving.value || !valid(row)) return
  review.value = accepted.value = false
  draft.value = { row: { ...row }, level: row.level, enabled: row.enabled }
}
function close() {
  if (!saving.value) draft.value = undefined
}
function check() {
  if (!changed.value || saving.value) return
  accepted.value = false
  review.value = true
}
async function save() {
  const edit = draft.value
  if (!edit || !active || !changed.value || !review.value || saving.value || !validLevel(edit.level) ||
      (expanded.value && !accepted.value)) return
  const { id, syntax, clazz, defaultLevel, level: expectedLevel, enabled: expectedEnabled } = edit.row
  const data = { id, syntax, clazz, defaultLevel, expectedLevel, expectedEnabled, level: edit.level, enabled: edit.enabled }
  saving.value = true
  try {
    const result = await request.post<Command>('/command/v1/updateCommand', data)
    if (result?.id !== id || result.syntax !== syntax || result.clazz !== clazz || result.defaultLevel !== defaultLevel ||
        result.enabled !== data.enabled || result.level !== data.level) throw new Error('Unexpected command response')
    if (active && draft.value === edit) ElMessage.success(t('saved'))
  } catch {
    if (active && draft.value === edit) ElMessage.warning(t('verify'))
  } finally {
    saving.value = false
    draft.value = undefined
    if (active && canEdit.value) void load(page.value)
  }
}
watch([canEdit, () => user.id], () => { draft.value = undefined })
function reset() {
  syntax.value = ''
  enabled.value = undefined
  level.value = undefined
  apply()
}
function apply() {
  query = { syntax: syntax.value.trim(), enabled: enabled.value, level: level.value,
    levelList: level.value == null ? undefined : [level.value] }
  void load(1)
}
function changeSize(newSize: number) {
  size.value = newSize
  page.value = 1
  void load(1)
}
async function load(pageNo: number) {
  const id = ++seq
  loading.value = true
  failed.value = false
  try {
    const data = await request.post<{ records: Command[], totalRow: number }>('/command/v1/getCommandListFromDB',
      { ...query, pageNo, pageSize: size.value })
    if (seq !== id) return
    if (!data.records.length && pageNo > 1 && data.totalRow <= (pageNo - 1) * size.value) {
      void load(Math.max(1, Math.ceil(data.totalRow / size.value)))
      return
    }
    rows.value = data.records
    total.value = data.totalRow
    page.value = pageNo
  } catch {
    if (seq !== id) return
    rows.value = []
    page.value = 1
    total.value = 0
    failed.value = true
  } finally {
    if (seq === id) loading.value = false
  }
}
onMounted(() => load(1))
function leave() {
  active = false
  draft.value = undefined
  ++seq
}
onBeforeUnmount(leave)
onDeactivated(leave)
onActivated(() => {
  if (!active && !saving.value) void load(page.value)
  active = true
})
</script>
<style scoped>
form { display: flex; align-items: center; gap: 12px; margin-bottom: 20px; flex-wrap: wrap; }
.el-input { width: min(100%, 240px); }
.el-select { width: 160px; }
.el-button { margin-left: 0; }
.el-pagination { margin-top: 18px; overflow: auto; }
.command-editor dl {
  display: grid;
  grid-template-columns: minmax(86px, 32%) minmax(0, 1fr);
  align-items: center;
  gap: 12px;
  margin: 0 0 14px;
}
.command-editor dt { color: var(--el-text-color-secondary); }
.command-editor dd { margin: 0; overflow-wrap: anywhere; }
.command-editor .el-select { max-width: 100%; }
.command-editor p { margin: 8px 0; line-height: 1.6; }
.command-editor .warning { color: var(--el-color-danger); font-weight: 600; }
.command-editor :deep(.el-checkbox__label) { white-space: normal; }
</style>
