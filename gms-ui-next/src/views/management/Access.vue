<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { Refresh, Plus, Search } from '@element-plus/icons-vue'
import { useUserStore } from '@maple/store/modules/user'
import request from '@maple/utils/request'
import { base, permissionName, prerequisites } from './accessLabels'

defineOptions({ name: 'Access' })
const { t, locale } = useI18n({ useScope: 'local', messages: {
  'zh-CN': {
    roles: '权限角色', staff: '管理员账号', newRole: '新增角色', assign: '分配角色', grant: '授权已有账号',
    roleKey: '角色标识', roleName: '角色名称', permissions: '功能权限', saved: '权限变更已保存', edit: '编辑权限',
    owner: '超级管理员', self: '本人', actions: '操作', account: '游戏账号', enabled: '后台访问', allowed: '已开启', denied: '已关闭',
    filter: '筛选名称或标识', refresh: '刷新', cancel: '取消', back: '返回修改', check: '核对变更', confirm: '确认保存',
    none: '未分配', noMatches: '暂无匹配记录', blocked: '仅超级管理员可以分配权限。', failed: '目录加载失败，请刷新。',
    roleRule: '2–40 位小写字母、数字或下划线，以字母开头，不可使用 root。', duplicate: '角色标识已存在。',
    grantFilter: '按功能、动作或权限标识查找', selected: '已选 {count} 项', selectedOnly: '仅看已选',
    roleTip: '部分配置保存即生效。脚本发布和配置导入仅限可信运维。选择操作权限时会自动补齐依赖。导出卡密同时需要查看明文。取消授权时请先移除依赖它的操作。',
    assignmentTip: '输入已有游戏账号的完整名称。已列出的管理员请从列表分配角色。',
    targetError: '不能给自己或超级管理员分配角色。已列出的账号请从管理员列表操作。',
    limit: '每个账号最多分配 20 个角色。', truncated: '目录已达 501 条上限。请核对完整账号名，避免遗漏。',
    effects: '角色权限的调整将影响所有持有该角色的管理员。', signOut: '此变更会重置目标账号的后台会话。',
    disable: '将清空该账号的全部角色并关闭后台访问。', emptyRole: '此角色将不授予任何业务权限。',
    writeError: '服务端尚未确认保存。请关闭窗口并刷新，核对最新状态后再编辑。',
    review: '核对权限变更', before: '变更前', after: '变更后', split: '收款与复核必须由不同管理员执行。',
    changed: '请检查角色标识、名称和所选权限。', unavailable: '包含未识别权限，请先刷新目录。'
  },
  'en-US': {
    roles: 'Roles', staff: 'Administrators', newRole: 'New role', assign: 'Assign roles', grant: 'Grant existing account',
    roleKey: 'Role key', roleName: 'Role name', permissions: 'Permissions', saved: 'Access changes saved', edit: 'Edit permissions',
    owner: 'Owner', self: 'Current user', actions: 'Actions', account: 'Game account', enabled: 'Admin access', allowed: 'Enabled', denied: 'Disabled',
    filter: 'Filter by name or key', refresh: 'Refresh', cancel: 'Cancel', back: 'Edit', check: 'Review changes', confirm: 'Confirm save',
    none: 'None', noMatches: 'No matches', blocked: 'Only owners may assign permissions.', failed: 'Could not load the directory. Refresh to retry.',
    roleRule: 'Use 2–40 lowercase letters, digits or underscores. Start with a letter. The key root is reserved.', duplicate: 'Role key already exists.',
    grantFilter: 'Find a feature, action or permission', selected: '{count} selected', selectedOnly: 'Selected only',
    roleTip: 'Some changes take effect on save. Restrict script and import rights to trusted operators. Actions include required permissions. Exporting codes also requires plaintext access. Remove dependent actions first.',
    assignmentTip: 'Enter the full game account name. Use the directory to edit existing administrators.',
    targetError: 'You cannot change yourself or an owner. Edit existing accounts from the directory.',
    limit: 'Choose up to 20 roles per account.', truncated: 'The directory has reached its 501-row limit. Verify exact account names.',
    effects: 'This affects every administrator holding the role.', signOut: 'This will reset the target account’s admin sessions.',
    disable: 'All roles and admin access will be removed from this account.', emptyRole: 'This role will have no business permissions.',
    writeError: 'Save was not confirmed. Close this window and refresh the directory before editing again.',
    review: 'Review access changes', before: 'Before', after: 'After', split: 'Payment receipt and review require different administrators.',
    changed: 'Check the role key, name and selected permissions.', unavailable: 'Unknown permission present. Refresh the directory.'
  }
} })
type Role = { roleKey: string, roleName: string, revision: number, grantsCsv: string }
type Staff = { id: number, name: string, rolesCsv: string, webadmin: number }
type Directory = { roles: Role[], staff: Staff[], permissions: string[] }
import { useNativeAction } from '@maple/utils/operation'
const native = useNativeAction('access')
const user = useUserStore()
const tab = ref<'roles' | 'staff'>('roles')
const filter = ref('')
const directory = ref<Directory>()
const loading = ref(false)
const failed = ref(false)
const visible = ref(false)
const reviewing = ref(false)
const saving = ref(false)
const saveFailed = ref(false)
const sourceRole = ref<Role>()
const sourceStaff = ref<Staff>()
const key = ref('')
const name = ref('')
const selection = ref<string[]>([])
const grantFilter = ref('')
const selectedOnly = ref(false)
const shownPermissions = computed(() => {
  const word = grantFilter.value.trim().toLowerCase()
  return (directory.value?.permissions || []).filter(code => (!selectedOnly.value || selection.value.includes(code))
    && (code + ' ' + permissionName(code, locale.value)).toLowerCase().includes(word))
})
const signal = new AbortController()
const isRole = computed(() => tab.value === 'roles')
const mayWrite = computed(() => native(isRole.value ? 'roles' : 'assign', isRole.value ? 'system:access:roles' : 'system:access:assign'))
const split = (csv?: string) => (csv || '').split(',').filter(Boolean)
const matches = (text: string) => text.toLowerCase().includes(filter.value.toLowerCase().trim())
const roles = computed(() => directory.value?.roles.filter(row => matches(row.roleKey + ' ' + row.roleName)) || [])
const staff = computed(() => directory.value?.staff.filter(row => matches(row.name + ' ' + row.rolesCsv)) || [])
const choices = computed(() => directory.value?.roles.filter(row => row.roleKey !== 'root') || [])
function roleTitle(id: string) {
  if (id === 'root') return t('owner')
  const role = directory.value?.roles.find(row => row.roleKey === id)
  return role ? role.roleName + ' (' + id + ')' : id
}
function protectedStaff(row: Staff) {
  if (row.id === user.id || row.name.toLowerCase() === user.name.toLowerCase()) return t('self')
  if (split(row.rolesCsv).includes('root')) return t('owner')
  return ''
}
function describe(items: string[]) {
  return items.map(id => isRole.value ? permissionName(id, locale.value) : roleTitle(id)).join(' · ') || t('none')
}
const previous = computed(() => split(isRole.value ? sourceRole.value?.grantsCsv : sourceStaff.value?.rolesCsv))
const changed = computed(() => (isRole.value && sourceRole.value?.roleName !== name.value.trim())
  || selection.value.length !== previous.value.length || selection.value.some(id => !previous.value.includes(id)))
const problem = computed(() => {
  const value = name.value.trim()
  if (isRole.value) {
    if (!/^[a-z][a-z0-9_]{1,39}$/.test(key.value) || key.value === 'root') return t('roleRule')
    if (!sourceRole.value && directory.value?.roles.some(role => role.roleKey === key.value)) return t('duplicate')
    if (!value || value.length > 64) return t('changed')
    if (selection.value.some(id => !directory.value?.permissions.includes(id))) return t('unavailable')
    if (selection.value.some(id => prerequisites(id).some(key => !selection.value.includes(key)))) return t('changed')
  } else {
    if (!value || value.length > 13) return t('assignmentTip')
    if (sourceStaff.value ? protectedStaff(sourceStaff.value)
      : value.toLowerCase() === user.name.toLowerCase() || directory.value?.staff.some(row => row.name.toLowerCase() === value.toLowerCase())) {
      return t('targetError')
    }
    if (selection.value.length > 20) return t('limit')
  }
  return ''
})
async function load() {
  if (loading.value || !user.root) return
  loading.value = true
  failed.value = false
  try {
    const result = await request.get<Directory>(base + '/directory', { signal: signal.signal })
    if (!Array.isArray(result.roles) || !Array.isArray(result.staff) || !Array.isArray(result.permissions)) throw new Error()
    directory.value = result
  } catch {
    directory.value = undefined
    failed.value = true
  } finally { loading.value = false }
}
function edit(role?: Role, account?: Staff) {
  if (!user.root || !mayWrite.value || loading.value || !directory.value || role?.roleKey === 'root' || (account && protectedStaff(account))) return
  grantFilter.value = ''
  selectedOnly.value = false
  sourceRole.value = role
  sourceStaff.value = account
  key.value = role?.roleKey || ''
  name.value = role?.roleName || account?.name || ''
  selection.value = [...previous.value]
  reviewing.value = false
  saveFailed.value = false
  visible.value = true
}
function prerequisite(code: string) {
  return selection.value.some(id => prerequisites(id).includes(code))
}
function includeLists() {
  const required = selection.value.flatMap(prerequisites)
  selection.value = [...new Set([...selection.value, ...required])]
}
async function commit() {
  if (!user.root || !mayWrite.value || !reviewing.value || problem.value || !changed.value || saving.value || saveFailed.value) return
  saving.value = true
  try {
    const body = isRole.value
      ? { roleKey: key.value, roleName: name.value.trim(), revision: sourceRole.value?.revision ?? 0, permissions: selection.value }
      : { name: name.value.trim(), roles: selection.value, previous: previous.value }
    const ok = await request.post<boolean>(base + (isRole.value ? '/roles' : '/assign'), body)
    if (signal.signal.aborted) return
    if (ok !== true) throw new Error()
    visible.value = false
    ElMessage.success(t('saved'))
    await load()
  } catch { saveFailed.value = true }
  finally { saving.value = false }
}
onMounted(load)
onBeforeUnmount(() => signal.abort())
</script>

<template>
  <section class="page-panel access">
    <el-alert v-if="!user.root" type="error" :closable="false" :title="t('blocked')" />
    <template v-else>
      <el-tabs v-model="tab" @tab-change="filter = ''">
        <el-tab-pane name="roles" :label="t('roles')" />
        <el-tab-pane name="staff" :label="t('staff')" />
      </el-tabs>
      <div class="tools">
        <el-input v-model="filter" :placeholder="t('filter')" :aria-label="t('filter')" :prefix-icon="Search" clearable />
        <el-button :icon="Refresh" :loading="loading" @click="load">{{ t('refresh') }}</el-button>
        <el-button v-if="mayWrite" type="primary" :icon="Plus" data-testid="access-add" :disabled="!directory || loading" @click="edit()">
          {{ t(isRole ? 'newRole' : 'grant') }}
        </el-button>
      </div>
      <el-alert v-if="failed" type="error" :closable="false" :title="t('failed')" />
      <template v-else>
        <el-table v-if="isRole" v-loading="loading" :data="roles" row-key="roleKey" :empty-text="t('noMatches')" stripe>
          <el-table-column prop="roleName" :label="t('roleName')" min-width="148" />
          <el-table-column prop="roleKey" :label="t('roleKey')" min-width="130" />
          <el-table-column :label="t('permissions')" min-width="245">
            <template #default="{ row }">
              <el-tag v-if="row.roleKey === 'root'" size="small">{{ permissionName('*:*:*', locale) }}</el-tag>
              <template v-else>{{ describe(split(row.grantsCsv)) }}</template>
            </template>
          </el-table-column>
          <el-table-column :label="t('actions')" width="148" fixed="right">
            <template #default="{ row }">
              <span v-if="row.roleKey === 'root'">{{ t('owner') }}</span>
              <el-button v-else-if="mayWrite" type="primary" link @click="edit(row as Role)">{{ t('edit') }}</el-button>
            </template>
          </el-table-column>
        </el-table>
        <template v-else>
          <el-alert v-if="(directory?.staff.length ?? 0) >= 501" type="warning" :title="t('truncated')" :closable="false" />
          <el-table v-loading="loading" :data="staff" row-key="id" :empty-text="t('noMatches')" stripe>
            <el-table-column prop="id" label="ID" width="82" />
            <el-table-column prop="name" :label="t('account')" min-width="130" />
            <el-table-column :label="t('roles')" min-width="210">
              <template #default="{ row }">{{ describe(split(row.rolesCsv)) }}</template>
            </el-table-column>
            <el-table-column :label="t('enabled')" width="130">
              <template #default="{ row }">{{ t(row.webadmin ? 'allowed' : 'denied') }}</template>
            </el-table-column>
            <el-table-column :label="t('actions')" width="137" fixed="right">
              <template #default="{ row }">
                <span v-if="protectedStaff(row as Staff)">{{ protectedStaff(row as Staff) }}</span>
                <el-button v-else-if="mayWrite" type="primary" link @click="edit(undefined, row as Staff)">{{ t('assign') }}</el-button>
              </template>
            </el-table-column>
          </el-table>
        </template>
      </template>
      <el-dialog v-model="visible" :title="t(reviewing ? 'review' : isRole ? (sourceRole ? 'edit' : 'newRole') : 'assign')"
        append-to-body destroy-on-close width="min(625px, 95vw)" top="6vh" :close-on-click-modal="false"
        :show-close="!saving" :close-on-press-escape="!saving">
        <div v-if="reviewing" class="summary" tabindex="0">
          <strong>{{ name }} <template v-if="isRole">· {{ key }}</template></strong>
          <p>{{ t('before') }} · {{ describe(previous) }}</p>
          <p>{{ t('after') }} · {{ describe(selection) }}</p>
          <el-alert v-if="!selection.length" :title="t(isRole ? 'emptyRole' : 'disable')" type="warning" :closable="false" show-icon />
          <p v-if="!isRole || sourceRole">{{ t(isRole ? 'effects' : 'signOut') }}</p>
          <el-alert v-if="saveFailed" :title="t('writeError')" type="error" :closable="false" />
        </div>
        <el-form v-else label-position="top">
          <el-form-item v-if="isRole" :label="t('roleKey')">
            <el-input id="role-key" v-model.trim="key" :disabled="!!sourceRole" maxlength="40" />
          </el-form-item>
          <el-form-item :label="t(isRole ? 'roleName' : 'account')">
            <el-input id="role-name" v-model.trim="name" :disabled="!!sourceStaff" :maxlength="isRole ? 64 : 13" />
          </el-form-item>
          <template v-if="isRole">
            <p>{{ t('roleTip') }} {{ t('split') }}</p>
            <div class="tools">
              <el-input v-model="grantFilter" id="grant-filter" :aria-label="t('grantFilter')" :placeholder="t('grantFilter')" clearable />
              <el-checkbox v-model="selectedOnly">{{ t('selectedOnly') }}</el-checkbox>
              <span>{{ t('selected', { count: selection.length }) }}</span>
            </div>
            <p v-if="!shownPermissions.length">{{ t('noMatches') }}</p>
            <el-checkbox-group v-model="selection" class="options" :aria-label="t('permissions')" @change="includeLists">
              <el-checkbox v-for="code in shownPermissions" :key="code" :value="code" :title="code" :disabled="prerequisite(code)">
                {{ permissionName(code, locale) }}
              </el-checkbox>
            </el-checkbox-group>
          </template>
          <template v-else>
            <p>{{ sourceStaff ? t('limit') : t('assignmentTip') }}</p>
            <el-checkbox-group v-model="selection" :max="20" class="options" :aria-label="t('roles')">
              <el-checkbox v-for="role in choices" :key="role.roleKey" :value="role.roleKey">{{ roleTitle(role.roleKey) }}</el-checkbox>
            </el-checkbox-group>
          </template>
          <small v-if="problem && (name || key)" role="alert">{{ problem }}</small>
        </el-form>
        <template #footer>
          <el-button :disabled="saving" @click="visible = false">{{ t('cancel') }}</el-button>
          <el-button v-if="reviewing && !saveFailed" :disabled="saving" @click="reviewing = false">{{ t('back') }}</el-button>
          <el-button v-if="!reviewing" type="primary" data-testid="access-review" :disabled="!!problem || !changed" @click="reviewing = true">{{ t('check') }}</el-button>
          <el-button v-else type="primary" data-testid="access-confirm" :disabled="saveFailed" :loading="saving" @click="commit">{{ t('confirm') }}</el-button>
        </template>
      </el-dialog>
    </template>
  </section>
</template>

<style scoped>
.summary { max-height: 54vh; overflow-y: auto; }
.tools { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; margin-bottom: 14px; }
.tools .el-input { width: min(260px, 100%); margin-right: auto; }
.tools .el-button { margin-left: 0; }
.options { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(220px, 100%),1fr)); gap: 4px 10px;
  background: var(--soft); border-radius: 5px; border: 1px solid var(--line); padding: 10px; max-height: 37vh; overflow-y: auto; }
.options .el-checkbox { height: auto; min-height: 30px; margin: 0; white-space: normal; }
.options :deep(.el-checkbox__label), .summary { overflow-wrap: anywhere; }
p { color: var(--muted); margin: 10px 0; line-height: 1.6; }
small { display: block; margin-top: 10px; color: var(--el-color-danger); }
</style>
