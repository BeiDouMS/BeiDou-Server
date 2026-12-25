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
      <a v-if="user.root" :href="legacyUrl('/game/commandInfo')" target="_blank" rel="noopener noreferrer">{{ t('edit') }} ↗</a>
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
    </el-table>
    <el-pagination v-if="!failed" layout="total, sizes, prev, pager, next" :pager-count="5" :page-sizes="[10,20,50,100]"
      :page-size="size" :current-page="page" :total="total" @size-change="changeSize" @current-change="load" />
  </section>
</template>
<script setup lang="ts">
import { useUserStore } from '@/store/modules/user'
const user = useUserStore()
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Search, Refresh } from '@element-plus/icons-vue'
import { legacyUrl } from '@/utils/legacy'
import request from '@/utils/request'

defineOptions({ name: 'CommandInfo' })
const { t } = useI18n({ useScope: 'local', messages: {
  'zh-CN': { syntax: '指令名称', description: '说明', clazz: '实现类', level: '权限等级', original: '默认等级', status: '启用状态',
    on: '启用', off: '停用', search: '查询', reset: '重置', edit: '在旧版编辑指令', failed: '加载失败，请重新查询', empty: '暂无指令' },
  'en-US': { syntax: 'Command', description: 'Description', clazz: 'Class', level: 'Access level', original: 'Default level', status: 'Status',
    on: 'Enabled', off: 'Disabled', search: 'Search', reset: 'Reset', edit: 'Edit in legacy console', failed: 'Load failed. Retry search.', empty: 'No commands found' }
} })
type Command = { syntax: string, description: string, clazz: string, level: number, defaultLevel: number, enabled: boolean }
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
function reset() {
  syntax.value = ''
  enabled.value = undefined
  level.value = undefined
  apply()
}
function apply() {
  // CommandService checks level before applying its IN predicate to levelList.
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
</script>
<style scoped>
form { display: flex; align-items: center; gap: 12px; margin-bottom: 20px; flex-wrap: wrap; }
.el-input { width: min(100%, 240px); }
.el-select { width: 160px; }
.el-button { margin-left: 0; }
a { margin-left: auto; }
.el-pagination { margin-top: 18px; overflow: auto; }
</style>
