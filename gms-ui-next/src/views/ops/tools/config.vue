<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import ToolPane from './ToolPane.vue'
import { useTool } from './useTool'

defineOptions({ name: 'MapleOpsConfig' })
type Row = { id: number; configType: string; configSubType: string; configClazz: string; configCode: string; configValue: string; configDesc: string }
const { api, can, t, busy, failed, run, done, warn } = useTool('config')
const filters = reactive({ type: '', subType: '', filter: '', pageNo: 1, pageSize: 20 })
const options = ref<{ types: string[]; subTypes: string[] }>({ types: [], subTypes: [] })
const rows = ref<Row[]>([])
const total = ref(0)
const selected = ref<Row[]>([])
const draft = ref<Row>()
const classes = ['Integer', 'String', 'Float', 'Boolean', 'Long', 'Byte', 'Short', 'Double'].map(k => 'java.lang.' + k)
const upload = ref<HTMLInputElement>()
const restart = ref<'received' | 'unknown'>()
const base = '/config/v1/'

async function refresh() {
  rows.value = []
  selected.value = []
  const data = await api.post<{ records: Row[]; totalRow: number }>(base + 'getConfigList', { ...filters })
  rows.value = data.records
  total.value = Number(data.totalRow)
}
async function load() {
  const types = await api.get<typeof options.value>(base + 'getConfigTypeList')
  if (!Array.isArray(types?.types) || !Array.isArray(types?.subTypes)) throw new Error('Invalid configuration types')
  options.value = types
  await refresh()
}
function search(page = 1) {
  if (busy.value || restart.value) return
  filters.pageNo = page
  void run(refresh)
}
function reset() {
  Object.assign(filters, { type: '', subType: '', filter: '', pageSize: 20 })
  search()
}
function open(row?: Row) {
  if (!can('edit') || busy.value) return
  draft.value = row ? { id: row.id, configType: row.configType, configSubType: row.configSubType, configCode: row.configCode,
    configClazz: row.configClazz, configValue: String(row.configValue ?? ''), configDesc: row.configDesc || '' } :
    { id: 0, configType: 'server', configSubType: 'Game Mechanics', configCode: '', configClazz: 'java.lang.String', configValue: '', configDesc: '' }
}
function validValue(cls: string, value: string) {
  const sizes: Record<string, number> = { Byte: 8, Short: 16, Integer: 32, Long: 64 }
  const key = cls.split('.').pop() || ''
  if (!value.trim()) return false
  if (key === 'Boolean') return /^(true|false)$/i.test(value)
  if (key === 'Map') {
    try {
      const map = JSON.parse(value)
      return !!map && typeof map === 'object' && !Array.isArray(map) && Object.keys(map).every(k => /^-?\d+$/.test(k))
    } catch { return false }
  }
  if (key === 'Float' || key === 'Double') return /^[-+]?(\d+\.?\d*|\.\d+)(e[-+]?\d+)?$/i.test(value) &&
    Number.isFinite(key === 'Float' ? Math.fround(Number(value)) : Number(value))
  return !sizes[key] || (/^-?\d{1,20}$/.test(value) && BigInt.asIntN(sizes[key], BigInt(value)) === BigInt(value))
}
function save() {
  if (!draft.value) return
  const row = { ...draft.value }
  if (!row.configType?.trim() || !row.configSubType?.trim() || !row.configCode.trim() || !validValue(row.configClazz, row.configValue)) {
    return warn(t('请填写完整配置，并检查值是否符合所选类型。', 'Complete all fields and check the value type.'))
  }
  void run(async () => {
    await api.post(base + (row.id ? 'updateConfig' : 'addConfig'), row)
    draft.value = undefined
    done()
    await load()
  }, 'edit', t('保存游戏配置并应用更改？', 'Save and apply this setting?') + ' ' + row.configType + ' / ' + row.configSubType + ' / ' + row.configCode)
}
function remove(items: Row[], batch = false) {
  const ids = items.map(row => row.id)
  if (!ids.length || ids.some(id => !Number.isSafeInteger(id) || id < 1)) return
  void run(async () => {
    if (batch) await api.post(base + 'deleteConfigList', ids)
    else await api.delete(base + 'deleteConfig/' + ids[0])
    if (rows.value.length === ids.length && filters.pageNo > 1) filters.pageNo--
    done()
    await load()
  }, 'remove', t('确认删除配置？', 'Delete settings?') + ' (' + ids.length + ') ' + items.slice(0, 5).map(r => r.configCode).join(', '))
}
function importFile() {
  const input = upload.value
  const file = input?.files?.[0]
  if (!input || !file) return
  input.value = ''
  if (restart.value) return
  if (!/\.ya?ml$/.test(file.name) || !file.size || file.size > 2 * 1024 * 1024) return warn(t('请选择不超过 2 MiB 的非空 .yml 或 .yaml 文件', 'Choose a non-empty .yml or .yaml file of at most 2 MiB'))
  void run(async () => {
    const form = new FormData()
    form.append('file', file)
    try {
      const result = await api.post<number>(base + 'importYml', form, { timeout: 125000 })
      restart.value = result === 1 ? 'received' : 'unknown'
    } catch {
      restart.value = 'unknown'
    }
    rows.value = []
    selected.value = []
    total.value = 0
  }, 'publish', t('导入会覆盖游戏配置并自动重启游戏服务，在线玩家可能断线。请确认已备份并已通知玩家。继续？', 'Import replaces game settings and automatically restarts the game server. Players may disconnect. Confirm backups and player notice. Continue?') + ' ' + file.name)
}
function verifyRestart() {
  void run(async () => {
    filters.pageNo = 1
    await load()
    restart.value = undefined
  })
}
function download() {
  void run(async () => {
    const file = await api.download(base + 'exportYml')
    if (!file.size || /json|html/i.test(file.type)) throw new Error('Invalid configuration file')
    const link = document.createElement('a')
    link.href = URL.createObjectURL(file)
    link.download = 'export.yml'
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 30000)
  }, 'export', t('完整配置可能包含敏感信息，确认下载并妥善保管？', 'This export may include secrets. Download and keep it secure?'))
}
onMounted(() => run(load))
</script>

<template>
  <ToolPane :title="t('游戏参数', 'Game settings')" :busy="busy" :failed="failed">
    <template #actions>
      <el-button v-if="can('edit')" type="primary" :disabled="busy || !!restart" @click="open()">{{ t('新增配置', 'Add setting') }}</el-button>
      <el-button v-if="can('remove')" type="danger" plain :disabled="busy || !selected.length" @click="remove(selected, true)">{{ t('批量删除', 'Delete selected') }} ({{ selected.length }})</el-button>
      <template v-if="can('publish')">
        <input ref="upload" type="file" hidden accept=".yml,.yaml" @change="importFile" />
        <el-button :disabled="busy || !!restart" @click="upload?.click()">{{ t('导入 YAML', 'Import YAML') }}</el-button>
      </template>
      <el-button v-if="can('export')" :disabled="busy || !!restart" @click="download">{{ t('导出 YAML', 'Export YAML') }}</el-button>
    </template>
    <template v-if="restart">
      <el-alert :closable="false" type="warning" :title="restart === 'received'
        ? t('参数已导入，游戏服务将自动重启。请等待服务恢复并核实配置，勿重复导入。','Settings imported. The game server will restart automatically. Wait for recovery and verify settings. Do not repeat the import.')
        : t('导入结果不明，连接可能因重启中断。请核查游戏服务状态与配置，勿重复导入。','Import result unknown. The restart may have interrupted the connection. Check server status and settings before any retry.')" />
      <el-button :disabled="busy" @click="verifyRestart">{{ t('已核查服务状态，重新读取', 'Server status checked, reload settings') }}</el-button>
    </template>
    <div v-else class="tool-row">
      <el-select v-model="filters.type" :placeholder="t('全部分类', 'All categories')" filterable clearable :disabled="busy" @change="search()">
        <el-option v-for="name in options.types" :key="name" :value="name" />
      </el-select>
      <el-select v-model="filters.subType" :placeholder="t('全部分组', 'All groups')" filterable clearable :disabled="busy" @change="search()">
        <el-option v-for="name in options.subTypes" :key="name" :value="name" />
      </el-select>
      <el-input v-model="filters.filter" :placeholder="t('参数关键字', 'Keyword')" clearable :disabled="busy" @keyup.enter="search()" />
      <el-button type="primary" :disabled="busy" @click="search()">{{ t('查询', 'Search') }}</el-button>
      <el-button :disabled="busy" @click="reset">{{ t('重置', 'Reset') }}</el-button>
    </div>
    <el-table :data="rows" row-key="id" stripe @selection-change="selected = $event">
      <el-table-column v-if="can('remove')" type="selection" width="40" />
      <el-table-column prop="configType" width="100" :label="t('分类', 'Category')" />
      <el-table-column prop="configSubType" min-width="135" :label="t('分组', 'Group')" />
      <el-table-column prop="configCode" min-width="195" :label="t('参数名', 'Key')" />
      <el-table-column prop="configClazz" min-width="145" :label="t('值类型', 'Type')" />
      <el-table-column prop="configValue" min-width="155" show-overflow-tooltip :label="t('参数值', 'Value')" />
      <el-table-column prop="configDesc" min-width="180" :label="t('说明', 'Description')" />
      <el-table-column v-if="can('edit') || can('remove')" fixed="right" width="122" :label="t('操作', 'Actions')">
        <template #default="{ row }">
          <el-button v-if="can('edit')" link type="primary" :disabled="busy" @click="open(row as Row)">{{ t('编辑', 'Edit') }}</el-button>
          <el-button v-if="can('remove')" link type="danger" :disabled="busy" @click="remove([row as Row])">{{ t('删除', 'Delete') }}</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination v-if="!restart" :current-page="filters.pageNo" v-model:page-size="filters.pageSize" :total="total" :disabled="busy" :page-sizes="[10,20,50,100]"
      layout="total, sizes, prev, pager, next" :pager-count="5" @size-change="search()" @current-change="search" />
    <el-dialog v-if="draft" :model-value="true" :title="draft.id ? t('编辑配置', 'Edit setting') : t('新增配置', 'Add setting')"
      width="min(95vw, 580px)" :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy" @close="draft = undefined">
      <el-form label-position="top" :disabled="busy" @submit.prevent>
        <el-form-item :label="t('分类', 'Category')"><el-select v-model="draft.configType" :disabled="!!draft.id" filterable allow-create><el-option v-for="v in options.types" :key="v" :value="v" /></el-select></el-form-item>
        <el-form-item :label="t('分组', 'Group')"><el-select v-model="draft.configSubType" :disabled="!!draft.id" filterable allow-create><el-option v-for="v in options.subTypes" :key="v" :value="v" /></el-select></el-form-item>
        <el-form-item :label="t('参数名', 'Key')"><el-input v-model.trim="draft.configCode" :disabled="!!draft.id" /></el-form-item>
        <el-form-item :label="t('值类型', 'Type')"><el-select v-model="draft.configClazz" :disabled="!!draft.id"><el-option v-for="v in classes" :key="v" :value="v" /></el-select></el-form-item>
        <el-form-item :label="t('参数值', 'Value')">
          <el-select v-if="draft.configClazz === 'java.lang.Boolean'" v-model="draft.configValue"><el-option value="true" /><el-option value="false" /></el-select>
          <el-input v-else v-model="draft.configValue" type="textarea" :autosize="{ minRows: 2, maxRows: 8 }" />
        </el-form-item>
        <el-form-item :label="t('说明', 'Description')"><el-input v-model="draft.configDesc" type="textarea" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="busy" @click="draft = undefined">{{ t('取消', 'Cancel') }}</el-button>
        <el-button type="primary" :loading="busy" @click="save">{{ t('保存', 'Save') }}</el-button>
      </template>
    </el-dialog>
  </ToolPane>
</template>
