<script setup lang="ts">
import { computed, onActivated, onBeforeUnmount, onDeactivated, onMounted, reactive, ref } from 'vue'
import { menuPath } from '@maple/router/catalog'
import ToolPane from './ToolPane.vue'
import ToolIcon from './ToolIcon.vue'
import { useTool } from './useTool'

defineOptions({ name: 'MapleOpsAssethub' })
type Info = { root: string; legacyItemIconsDir?: string; clientDataPath?: string; providers: Array<{name: string; enabled: boolean}> }
type Category = { id: string; label: string; aliases: string[]; clientDirs: string[]; businesses: string[] }
type Detail = Category & { category: string; objectId: number; localExists: boolean; url: string }
type Task = { taskId: string; status: 'RUNNING'|'SUCCEEDED'|'FAILED'; message?: string; done: number; total: number;
  result?: { requested: number; cached: number; skipped: number; failed: number; durationMs: number; iconUrlBackfilled?: number; message?: string } }
const { api, t, can, canOpen, busy, failed, run, warn } = useTool('assethub')
const info = ref<Info>()
const location = ref('')
const categories = ref<Category[]>([])
const view = ref('canonical')
const category = ref('item')
const id = ref<number>()
const detail = ref<Detail>()
const form = reactive({ category: 'item', catalog: true, limit: 5000, from: undefined as number | undefined, to: undefined as number | undefined })
const ids = ref<string[]>([])
const stamp = ref(0)
const job = ref<Task>()
const polling = ref(false)
const paused = ref(false)
const pending = ref(false)
const running = computed(() => job.value?.status === 'RUNNING')
let timer: number | undefined
let active = true
async function types() {
  categories.value = []
  categories.value = await api.get<Category[]>('/resource/v1/categories', { params: { view: view.value } })
  if (view.value === 'canonical') ids.value = categories.value.map(row => row.id)
}
async function load() {
  const [asset, resource, path] = await Promise.all([api.get<Info>('/asset/v1/info'), api.get<Info>('/resource/v1/info'),
    api.get<{ resolved?: string }>('/resource/v1/path')])
  info.value = { ...asset, ...resource }
  location.value = path.resolved || resource.clientDataPath || asset.clientDataPath || ''
  await types()
}
function describe() {
  const value = id.value
  if (!value || !Number.isInteger(value)) return warn(t('请输入正整数编号。', 'Enter a positive ID.'))
  void run(async () => {
    detail.value = undefined
    detail.value = await api.get<Detail>('/resource/v1/describe/' + encodeURIComponent(category.value) + '/' + value)
  })
}
function schedule() {
  clearTimeout(timer)
  if (active && running.value && !paused.value) timer = window.setTimeout(poll, 1500)
}
async function poll() {
  const task = job.value
  if (!active || !running.value || !task || polling.value || !can('list')) return
  polling.value = true
  paused.value = false
  try {
    const update = await api.get<Task>('/asset/v1/ensure/status/' + encodeURIComponent(task.taskId))
    if (!update || update.taskId !== task.taskId || !['RUNNING','SUCCEEDED','FAILED'].includes(update.status) ||
      (update.status === 'SUCCEEDED' && !update.result)) throw new Error('Invalid status')
    job.value = update
    if (update.status === 'SUCCEEDED') stamp.value = Date.now()
  } catch { paused.value = true }
  finally { polling.value = false; schedule() }
}
function ensure(force: boolean) {
  if (pending.value || running.value || !ids.value.includes(form.category)) return
  const { from, to, catalog, limit } = form
  if (catalog ? !Number.isInteger(limit) || limit < 100 || limit > 20000 : !from || !to || from > to || to - from >= 5000) {
    return warn(t('目录数量 100–20000，或指定连续的 1–5000 个编号。', 'Choose 100–20000 catalog entries or a range of up to 5000 IDs.'))
  }
  const data = { category: form.category, force, fromCatalog: catalog, ...(catalog ? { limit } : { idFrom: from, idTo: to }) }
  const scope = catalog ? t('目录上限 ', 'Catalog limit ') + limit : from + '–' + to
  void run(async () => {
    pending.value = true
    const response = await api.post<{ taskId: string }>('/asset/v1/ensure', data, { timeout: 125000 })
    if (!response?.taskId) throw new Error('No task id')
    pending.value = false
    paused.value = false
    job.value = { taskId: response.taskId, status: 'RUNNING', done: 0, total: 0 }
    schedule()
  }, 'publish', (force ? t('强制覆盖已有图标缓存？', 'Overwrite existing cached icons?') : t('下载并缓存缺失图标？', 'Fetch and cache missing icons?')) + ' ' + form.category + ' · ' + scope)
}
function stop() { active = false; clearTimeout(timer) }
onMounted(() => run(load))
onActivated(() => { active = true; schedule() })
onDeactivated(stop)
onBeforeUnmount(stop)
</script>

<template>
  <ToolPane :title="t('游戏资源中心', 'Asset hub')" :busy="busy" :failed="failed">
    <template #actions>
      <el-button v-if="canOpen('/client/path')" @click="$router.push(menuPath('/client/path'))">{{ t('客户端目录','Client directory') }}</el-button>
      <el-button :disabled="busy" @click="run(load)">{{ t('刷新', 'Refresh') }}</el-button>
    </template>
    <div v-if="info" class="tool-box">
      <div>{{ t('资源根目录', 'Asset root') }} · {{ info.root }}</div>
      <div v-if="info.legacyItemIconsDir">{{ t('兼容图标目录', 'Fallback icons') }} · {{ info.legacyItemIconsDir }}</div>
      <div>{{ t('客户端目录', 'Client directory') }} · {{ location || '—' }}</div>
      <div class="tool-row">
        <el-tag v-for="p in info.providers" :key="p.name" :type="p.enabled ? 'success' : 'info'">{{ p.name }} · {{ p.enabled ? t('启用','On') : t('停用','Off') }}</el-tag>
      </div>
    </div>
    <div class="tool-row">
      <el-radio-group v-model="view" :disabled="busy" @change="run(types)">
        <el-radio-button value="canonical">{{ t('标准分类','Categories') }}</el-radio-button>
        <el-radio-button value="client">{{ t('客户端','Client') }}</el-radio-button>
        <el-radio-button value="business">{{ t('业务','Business') }}</el-radio-button>
      </el-radio-group>
    </div>
    <el-table :data="categories" stripe max-height="300">
      <el-table-column prop="id" label="ID" width="105" /><el-table-column prop="label" :label="t('名称','Name')" min-width="118" />
      <el-table-column prop="aliases" :label="t('别名','Aliases')" min-width="135" />
      <el-table-column prop="clientDirs" :label="t('客户端目录','Directories')" min-width="150" />
      <el-table-column prop="businesses" :label="t('业务','Used by')" min-width="150" />
    </el-table>
    <div class="tool-row">
      <el-select v-model="category" :disabled="busy"><el-option v-for="k in ids" :key="k" :value="k" /></el-select>
      <el-input-number v-model="id" :min="1" :max="2147483647" :precision="0" :controls="false" placeholder="ID" :disabled="busy" />
      <el-button :disabled="busy" type="primary" @click="describe">{{ t('查询资源','Look up asset') }}</el-button>
    </div>
    <div v-if="detail" class="tool-box">
      <div class="tool-row">
        <ToolIcon :category="detail.category" :id="detail.objectId" :version="stamp" />
        {{ detail.category }} #{{ detail.objectId }} · {{ detail.localExists ? t('本地已缓存','Cached') : t('本地缺失','Missing') }} · {{ detail.url }}
      </div>
      <p class="tool-note">{{ detail.aliases?.join(', ') }} · {{ detail.clientDirs?.join(', ') }} · {{ detail.businesses?.join(', ') }}</p>
    </div>
    <div v-if="can('publish')" class="tool-box">
      <b>{{ t('批量补齐图标','Cache icons') }}</b>
      <div class="tool-row">
        <el-select v-model="form.category" :disabled="busy || running"><el-option v-for="k in ids" :key="k" :value="k" /></el-select>
        <el-checkbox v-model="form.catalog" :disabled="busy || running">{{ t('按目录','From catalog') }}</el-checkbox>
        <template v-if="form.catalog">{{ t('上限','Limit') }}<el-input-number v-model="form.limit" :min="100" :max="20000" :precision="0" :disabled="busy || running" /></template>
        <template v-else>
          <el-input-number v-model="form.from" :min="1" :max="2147483647" :precision="0" :controls="false" :placeholder="t('起始编号','First ID')" :disabled="busy || running" />
          <el-input-number v-model="form.to" :min="1" :max="2147483647" :precision="0" :controls="false" :placeholder="t('结束编号','Last ID')" :disabled="busy || running" />
        </template>
      </div>
      <div class="tool-row">
        <el-button type="primary" :disabled="busy || running || pending" @click="ensure(false)">{{ t('仅补缺失','Fill missing') }}</el-button>
        <el-button type="danger" plain :disabled="busy || running || pending" @click="ensure(true)">{{ t('强制覆盖','Force refresh') }}</el-button>
        <el-button v-if="pending && !busy" @click="pending = false">{{ t('已核查上次任务结果','I checked the previous task') }}</el-button>
      </div>
    </div>
    <div v-if="job" class="tool-box">
      <div>{{ t('任务','Task') }} · {{ job.taskId }} · {{ job.status }} · {{ job.done }} / {{ job.total }} {{ job.message }}</div>
      <el-progress v-if="running" :percentage="Math.min(100,Math.round(100*job.done/(job.total || 1)))" />
      <el-button v-if="paused" :loading="polling" @click="poll">{{ t('重新查询进度','Retry status check') }}</el-button>
      <p v-if="job.result" class="tool-note">
        {{ t('请求','Requested') }} {{ job.result.requested }} · {{ t('缓存','Cached') }} {{ job.result.cached }} ·
        {{ t('跳过','Skipped') }} {{ job.result.skipped }} · {{ t('失败','Failed') }} {{ job.result.failed }} ·
        {{ t('回填图标','URLs filled') }} {{ job.result.iconUrlBackfilled ?? '—' }} · {{ job.result.durationMs }} ms {{ job.result.message }}
      </p>
    </div>
  </ToolPane>
</template>
