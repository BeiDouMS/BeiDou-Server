<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { menuPath } from '@maple/router/catalog'
import { useTool } from './useTool'
import ToolPane from './ToolPane.vue'

type Status = { ok: boolean; skipped?: boolean; warning?: boolean; message?: string; path?: string }
type Info = Status & { configured?: string; resolved?: string; configCode?: string; jvmProperty?: string }
type Directory = { name: string; path: string }
type Result = Record<string, number | string | boolean | null> & { scanned: number; catalogReloaded?: boolean; catalogSource?: string; message?: string; durationMs?: number; emptyReason?: string }
const props = defineProps<{ slug: 'path' | 'windowcashshopsync' }>()
const syncMode = props.slug === 'windowcashshopsync'
const { t, api, can, canOpen, busy, failed, run, done, warn } = useTool(props.slug)
const base = '/clientPath/v1'
const info = ref<Info>()
const input = ref('')
const checked = ref<Status>()
const browse = ref(false)
const location = ref('')
const directories = ref<Directory[]>([])
const result = ref<Result>()
const unverified = ref(false)
const dirty = computed(() => input.value.trim() !== (info.value?.configured || ''))
const ready = computed(() => info.value?.resolved && info.value.ok && !info.value.skipped && !dirty.value)
const counters = computed(() => [
  ['scanned', t('扫描条数', 'Scanned')], ['itemsUpserted', t('写入商品', 'Items written')], ['linksUpserted', t('建立关联', 'Links written')],
  ['categoriesCreated', t('新分类', 'New categories')], ['categoriesUpdated', t('更新分类', 'Updated categories')],
  ['categoriesPruned', t('清理分类', 'Categories pruned')], ['linksMigrated', t('迁移关联', 'Links moved')],
  ['catalogSize', t('目录大小', 'Catalog size')], ['iconsFilled', t('本地图标', 'Local icons')], ['iconUrlBackfilled', t('补全地址', 'URLs filled')],
  ['skipped', t('跳过', 'Skipped')], ['durationMs', t('耗时 (ms)', 'Duration (ms)')]
])

function apply(data: Info) {
  info.value = data
  input.value = data.configured || ''
  checked.value = undefined
  result.value = undefined
}
async function load() {
  info.value = undefined
  apply(await api.get<Info>(base))
}
function validate() {
  checked.value = undefined
  void run(async () => { checked.value = await api.post<Status>(base + '/validate', input.value.trim() || ' ') })
}
function save(clear: boolean) {
  const path = clear ? ' ' : input.value.trim()
  if (!path || !info.value) return
  const previous = info.value.configured
  void run(async () => {
    if (!clear) {
      const check = await api.post<Status>(base + '/validate', path)
      checked.value = check
      if (!check.ok || check.skipped) return warn(t('目录校验未通过', 'Directory validation failed'))
    }
    if ((await api.get<Info>(base)).configured !== previous) return warn(t('配置已变化，请刷新。', 'The setting changed. Refresh first.'))
    apply(await api.post<Info>(base, path))
    done()
  }, 'edit', clear ? t('清空全局目录配置？未指定 JVM 路径时将跳过客户端校验。', 'Clear the global path? Client checks will be skipped without a JVM override.')
    : t('更改全局客户端目录？此设置影响商城和资源校验。', 'Change the global client directory for shop and asset checks?') + ' ' + path)
}
function enter(path: string) {
  if (!path.trim()) return warn(t('请输入目录绝对路径。', 'Enter an absolute path.'))
  void run(async () => {
    directories.value = []
    location.value = path.trim()
    browse.value = true
    directories.value = await api.post<Directory[]>(base + '/listDirectories', location.value)
  })
}
function parent() {
  const current = location.value.replace(/[\\/]+$/, '')
  const index = Math.max(current.lastIndexOf('/'), current.lastIndexOf('\\'))
  if (index < 0 || /^[/\\]{2}[^/\\]+[/\\][^/\\]+$/.test(current)) return
  enter(current.slice(0, index + 1))
}
function sync() {
  const path = info.value?.resolved
  if (!path || !ready.value || !syncMode || unverified.value) return
  void run(async () => {
    const current = await api.get<Info>(base)
    if (current.resolved !== path || !current.ok || current.skipped) return warn(t('生效目录已变化，请刷新核对。', 'Effective path changed. Refresh before syncing.'))
    const check = await api.post<Status>(base + '/validate', path)
    checked.value = check
    if (!check.ok || check.skipped) return warn(t('目录校验未通过。', 'Directory validation failed.'))
    result.value = undefined
    unverified.value = true
    const data = await api.post<Result>('/windowCashShop/v1/syncFromClientData', { fillIcons: true, cashOnly: true }, { timeout: 125000 })
    if (!Number.isInteger(data?.scanned)) throw new Error('Missing sync counters')
    result.value = data
    unverified.value = false
    if (!data.emptyReason && data.catalogReloaded === true) done()
  }, 'publish', t('同步现金商品，调整分类与关联并尝试重载在线商城？仅关联已有本地图标。', 'Sync cash items, categories and links and reload the live catalog using existing local icons from this directory?') + ' ' + path)
}
onMounted(() => run(load))
</script>

<template>
  <ToolPane :title="syncMode ? t('窗口商城同步', 'Cash shop sync') : t('客户端目录', 'Client directory')" :busy="busy" :failed="failed">
    <template #actions>
      <el-button :disabled="busy" @click="run(load)">{{ t('刷新', 'Refresh') }}</el-button>
      <el-button v-if="syncMode && can('publish')" type="primary" :disabled="busy || !ready || unverified" @click="sync">{{ t('同步现金商品', 'Sync cash items') }}</el-button>
    </template>
    <div class="tool-box">
      <b>{{ t('当前生效目录', 'Effective directory') }}</b>
      <code>{{ info?.resolved || '—' }}</code>
      <p class="tool-note">{{ t('JVM 启动参数优先于数据库配置。', 'The JVM argument overrides the database setting.') }} {{ info?.jvmProperty }} · {{ info?.configCode }}</p>
      <el-alert v-if="info?.message" :type="info.skipped || info.warning ? 'warning' : info.ok ? 'success' : 'error'" :title="info.message" :closable="false" />
    </div>
    <label for="client-path">{{ t('服务端可访问的客户端 Data 目录', 'Client Data directory on the server') }}</label>
    <el-input id="client-path" v-model="input" :disabled="busy" :placeholder="t('输入绝对路径', 'Enter an absolute path')" @input="checked = undefined" @keyup.enter="validate" />
    <div class="tool-row">
      <el-button :disabled="busy" @click="enter(input || info?.resolved || '.')">{{ t('浏览目录', 'Browse') }}</el-button>
      <el-button :disabled="busy" @click="validate">{{ t('校验路径', 'Validate') }}</el-button>
      <el-button v-if="can('edit')" type="primary" :disabled="busy || !info || !input.trim() || !dirty" @click="save(false)">{{ t('保存目录', 'Save path') }}</el-button>
      <el-button v-if="can('edit')" type="danger" plain :disabled="busy || !info?.configured" @click="save(true)">{{ t('清空配置', 'Clear setting') }}</el-button>
    </div>
    <el-alert v-if="checked" :title="(checked.path || '') + ' ' + (checked.message || (checked.ok ? t('校验通过', 'Validated') : t('校验失败', 'Validation failed')))"
      :type="checked.skipped || checked.warning ? 'warning' : checked.ok ? 'success' : 'error'" :closable="false" />
    <template v-if="syncMode">
      <p class="tool-note">{{ t('保存并校验有效目录后可同步现金商品。大目录可能耗时数分钟。', 'Save a valid directory to sync cash items. Large catalogs can take several minutes.') }}</p>
      <el-alert v-if="unverified" :type="busy ? 'info' : 'warning'" :closable="false"
        :title="busy ? t('同步处理中，请勿重复操作。', 'Sync in progress. Do not repeat.') : t('请求超时或结果不明，服务端可能仍在处理。请先核对商城，勿重复提交。', 'Timed out or unknown result. The server may still be working. Check the shop before retrying.')" />
      <el-button v-if="unverified && !busy" @click="unverified = false">{{ t('已核查商城结果', 'I checked the shop') }}</el-button>
      <template v-if="result">
        <el-alert v-if="result.emptyReason" type="warning" :title="result.emptyReason" :closable="false" />
        <el-alert :type="result.catalogReloaded === true ? 'success' : 'warning'" :closable="false"
          :title="(result.catalogReloaded === true ? t('商城已重载', 'Catalog reloaded') : t('商城重载未确认，请核查生效状态。', 'Reload not confirmed. Check the live catalog.')) + ' ' + (result.catalogSource || '') + ' ' + (result.message || '')" />
        <el-descriptions :column="2" border>
          <el-descriptions-item v-for="[key,label] in counters" :key="key" :label="label">{{ result[key] ?? '—' }}</el-descriptions-item>
        </el-descriptions>
      </template>
    </template>
    <div class="tool-row">
      <el-link v-if="canOpen('/client/assetHub')" type="primary" :href="$router.resolve(menuPath('/client/assetHub')).href">{{ t('资源中心', 'Asset hub') }}</el-link>
      <el-link v-if="!syncMode && canOpen('/client/windowCashShopSync')" type="primary" :href="$router.resolve(menuPath('/client/windowCashShopSync')).href">{{ t('窗口商城同步', 'Cash shop sync') }}</el-link>
      <el-link v-if="syncMode && canOpen('/client/path')" type="primary" :href="$router.resolve(menuPath('/client/path')).href">{{ t('客户端目录', 'Client directory') }}</el-link>
      <el-link v-if="canOpen('/game/windowCashShop')" type="primary" :href="$router.resolve(menuPath('/game/windowCashShop')).href">{{ t('窗口商城管理', 'Manage cash shop') }}</el-link>
    </div>
    <el-dialog v-model="browse" width="min(95vw,570px)" :title="t('选择目录', 'Select directory')">
      <p>{{ location }}</p>
      <el-button :disabled="busy" @click="parent">{{ t('上级目录', 'Parent directory') }}</el-button>
      <el-table :data="directories" max-height="340">
        <el-table-column :label="t('子目录', 'Subdirectory')">
          <template #default="{ row }"><el-button link type="primary" :disabled="busy" @click="enter(row.path)">{{ row.name }}</el-button></template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button :disabled="busy || !!failed" type="primary" @click="input = location; browse = false; checked = undefined">{{ t('使用此目录', 'Use directory') }}</el-button>
      </template>
    </el-dialog>
  </ToolPane>
</template>
