<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { checkPath, confirmDiscard, isHash, keyOf, type ScriptFile } from './scripts'
import { initial, kinds, validFlow, validateLinks, type Flow, type Deployment, type Preview } from './scriptFlow'
import { useTool } from './useTool'
import ScriptBrowser from './ScriptBrowser.vue'
import ToolPane from './ToolPane.vue'
import FlowEditor from './FlowEditor.vue'

defineOptions({ name: 'MapleOpsLowcodescript' })
const { can, t, api, busy, failed, run, warn, done } = useTool('lowcodescript')
const base = '/script/v1/'
const flow = ref<Flow>(initial())
const loaded = ref<ScriptFile>()
const hash = ref('')
const raw = ref('')
const warnings = ref<string[]>([])
const generated = ref('')
const receipt = ref<Deployment>()
const tab = ref('nodes')
const upload = ref<HTMLInputElement>()
const tree = ref(0)
const mode = ref<'create'|'save-as'>()
const filename = ref('')
const dirty = ref(false)
const parsed = ref(false)
const editable = computed(() => can('publish'))
const validTarget = computed(() => loaded.value && isHash(hash.value) && loaded.value.path.split('/')[1] === flow.value.kind &&
  loaded.value.title === flow.value.targetKey + '.js')
watch(flow, () => { generated.value = ''; dirty.value = true; receipt.value = undefined }, { deep: true, flush: 'sync' })

function install(next: Flow, file?: ScriptFile, snapshot = '', original = '', messages: string[] = [], fromSource = false) {
  flow.value = next
  loaded.value = file
  raw.value = original
  hash.value = snapshot
  warnings.value = messages
  parsed.value = fromSource
  dirty.value = false
  tab.value = 'nodes'
}
async function version(path: string) {
  const data = await api.post<{ hash: string }>(base + 'hash', { path })
  if (data.hash !== '' && !isHash(data.hash)) throw new Error('Missing script version')
  return data.hash
}
function open(file: ScriptFile) {
  void run(async () => {
    if (dirty.value && !await confirmDiscard(t)) return
    const before = await version(file.path)
    if (!before) throw new Error('Missing file')
    let result: Preview | undefined
    try { result = await api.post<Preview>(base + 'parse', keyOf(file)) } catch { /* fall back to the original text */ }
    const source = result?.source ?? await api.post<string>('/file/v1/tree/read', keyOf(file))
    await checkPath(file)
    if (before !== await version(file.path)) throw new Error('File changed')
    if (!result || !validFlow(result.flow)) {
      install(initial(), file, before, source, [t('解析失败，请查看原文。','Could not parse. See the original source.')])
      tab.value = 'source'
      return
    }
    install(result.flow, file, before, source, result.warnings || [], true)
  })
}
function importFlow() {
  const input = upload.value
  const file = input?.files?.[0]
  if (!input || !file || !editable.value) return
  input.value = ''
  void run(async () => {
    if (dirty.value && !await confirmDiscard(t)) return
    let next: Flow
    try {
      next = JSON.parse(await file.text())
      if (!validFlow(next)) throw new Error('Invalid model')
    } catch { return warn(t('模型文件无效，请检查节点和入口。','Invalid model. Check nodes and entry.')) }
    // Only keep an already read target when both the directory and filename agree.
    if (loaded.value && loaded.value.path.split('/')[1] === next.kind && loaded.value.title === next.targetKey + '.js') {
      install(next, loaded.value, hash.value, raw.value)
    } else install(next)
    dirty.value = true
  })
}
function exportFlow() {
  if (!can('list')) return
  const a = document.createElement('a')
  a.href = URL.createObjectURL(new Blob([JSON.stringify(flow.value,null,2)], { type:'application/json' }))
  a.download = (flow.value.targetKey || 'script') + '.flow.json'
  a.click()
  setTimeout(() => URL.revokeObjectURL(a.href), 30000)
}
function preview() {
  if (!validFlow(flow.value) || !validateLinks(flow.value) || !flow.value.targetKey.trim()) {
    return warn(t('检查脚本编号、入口、重复节点或断开的跳转。', 'Check target, entry, duplicate nodes and missing links.'))
  }
  void run(async () => {
    const data = await api.post<{generatedJs:string}>(base + 'preview', flow.value)
    if (!data.generatedJs?.trim()) throw new Error('Empty preview')
    generated.value = data.generatedJs
    tab.value = 'js'
  })
}
function name(action: 'create'|'save-as') {
  filename.value = flow.value.targetKey ? flow.value.targetKey + '.js' : ''
  mode.value = action
}
function create() {
  const action = mode.value
  const fileName = filename.value.trim()
  const kind = flow.value.kind
  if (!action || !kinds.includes(kind)) return
  if (!/^[^\\/:*?"<>|\x00-\x1f]+\.js$/.test(fileName) || fileName.includes('..')) return warn(t('请输入不带路径的 .js 文件名。','Enter a .js filename without a path.'))
  const path = 'scripts-zh-CN/' + kind + '/' + fileName
  const content = generated.value || raw.value
  if (action === 'save-as' && (!content || (dirty.value && !generated.value))) return warn(t('请先生成最新预览。','Generate a fresh preview first.'))
  void run(async () => {
    if (await version(path)) return warn(t('文件已存在，请更换名称。','File exists. Choose another name.'))
    const request = action === 'create' ? { fileName, kind } : { kind, newName: fileName, content,
      sourceKey: loaded.value?.currentKey || '', sourceTitle: loaded.value?.title || '' }
    const reply = await api.post<{path:string}>(base + action, request)
    if (!reply.path || reply.path !== path) throw new Error('Unexpected target')
    mode.value = undefined
    tree.value++
    done()
  }, 'publish', (action === 'create' ? t('新建脚本文件？','Create a new script?') : generated.value ? t('将预览生成的脚本另存为新文件？','Save generated script as a new file?')
    : t('将原始脚本另存为新文件？','Copy the original script into a new file?')) + ' ' + path)
}
function remove() {
  const file = loaded.value
  const expectedHash = hash.value
  if (!file || !isHash(expectedHash)) return
  void run(async () => {
    await checkPath(file)
    if (await version(file.path) !== expectedHash) return warn(t('版本变化，请重新读取。','Version changed. Reopen first.'))
    const reply = await api.post<{deleted:string}>(base + 'delete', { ...keyOf(file), expectedHash })
    if (reply.deleted !== file.title) throw new Error('Delete not confirmed')
    install(initial())
    tree.value++
    done()
  }, 'remove', t('备份后删除此脚本并丢弃草稿？可能影响运行中的游戏。','Back up and remove this script and discard its draft? This can affect the live game.') + ' ' + file.path)
}
function deploy() {
  const file = loaded.value
  const expectedHash = hash.value
  if (!file || !validTarget.value || !generated.value) return
  const model: Flow = JSON.parse(JSON.stringify(flow.value))
  void run(async () => {
    await checkPath(file)
    if (await version(file.path) !== expectedHash) return warn(t('版本变化，请重新读取。','Version changed. Reopen first.'))
    hash.value = ''
    const result = await api.post<Deployment>(base + 'deploy', {
      source: 'model', model, scriptType: model.kind, path: file.path, expectedHash, previewOnly: false, reloadAfter: true
    }, { timeout: 125000 })
    if (!result.deployed || result.previousHash !== expectedHash || !isHash(result.newHash) ||
      result.targetPath !== file.path || await version(file.path) !== result.newHash) throw new Error('Unverified deployment')
    hash.value = result.newHash
    raw.value = result.generatedJs
    warnings.value = result.warnings || []
    receipt.value = result
    parsed.value = dirty.value = false
    done()
  }, 'publish', t('用预览生成的脚本覆盖原文件并重载？反向解析可能遗漏动态逻辑，请已核对原文后再发布。', 'Overwrite and reload using generated code? Parsing can lose dynamic logic. Verify the source first.') + ' ' + file.path)
}
function reload() {
  const scriptType = flow.value.kind
  void run(async () => {
    await api.post(base + 'reload', { scriptType })
    done()
  }, 'publish', t('按类型刷新运行中脚本，部分类型在下次触发时生效。继续？','Reload scripts by type? Some apply at next use.') + ' ' + scriptType)
}
</script>

<template>
  <ToolPane :title="t('低代码脚本','Script designer')" :busy="busy" :failed="failed">
    <template #actions>
      <el-button v-if="can('publish')" :disabled="busy" @click="name('create')">{{ t('新建脚本','Create script') }}</el-button>
      <el-button v-if="can('publish')" :disabled="busy || !(generated || raw)" @click="name('save-as')">{{ t('另存为','Save as') }}</el-button>
      <el-button v-if="can('remove')" :disabled="busy || !loaded || !hash" plain type="danger" @click="remove">{{ t('删除脚本','Delete script') }}</el-button>
      <el-button v-if="can('publish')" :disabled="busy" @click="reload">{{ t('重载脚本','Reload scripts') }}</el-button>
    </template>
    <el-alert v-if="can('publish') || can('remove')" type="warning" :closable="false"
      :title="t('新建、另存和部署都会写入游戏服务的脚本目录。代码可在玩家下次触发时执行，重载会影响在线玩家。只发布已审核的代码。','Create, Save as and Deploy write to the live script directory. Code can run on the next player interaction. Reload affects live players. Publish reviewed code only.')" />
    <div class="tool-split">
      <ScriptBrowser :key="tree" slug="lowcodescript" :disabled="busy" @select="open" />
      <div class="tool-stack">
        <div class="tool-row">
          <el-select v-model="flow.kind" :disabled="busy || !editable"><el-option v-for="k in kinds" :key="k" :value="k" /></el-select>
          <el-input v-model.trim="flow.targetKey" :disabled="busy || !editable" :placeholder="t('脚本编号或名称','Script ID or name')" />
          <template v-if="editable">
            <input ref="upload" type="file" hidden accept=".json" @change="importFlow" />
            <el-button :disabled="busy" @click="upload?.click()">{{ t('导入模型','Import model') }}</el-button>
          </template>
          <el-button :disabled="busy" @click="exportFlow">{{ t('导出模型','Export model') }}</el-button>
        </div>
        <p class="tool-note">{{ loaded?.path || t('尚未选定文件。发布前请从目录读取目标脚本。','Open the target file before publishing.') }} {{ hash.slice(0,12) }}</p>
        <el-alert v-if="parsed" type="warning" :closable="false" :title="t('反向解析仅提取部分对话。生成代码可能丢失原脚本逻辑，请核对原文。','Parsing extracts limited dialog. Generated code may lose behavior. Compare the original.')" />
        <el-alert v-for="(warning,i) in warnings" :key="i" :title="warning" :closable="false" type="warning" />
        <div class="tool-row">
          <el-button type="primary" :disabled="busy" @click="preview">{{ t('生成预览','Generate preview') }}</el-button>
          <el-button v-if="can('publish')" type="danger" plain :disabled="busy || !validTarget || !generated" @click="deploy">{{ t('部署并重载','Deploy and reload') }}</el-button>
          <el-tag v-if="dirty" type="warning">{{ t('未发布','Draft') }}</el-tag>
        </div>
        <div v-if="receipt" class="tool-box">
          <b>{{ receipt.targetPath }} · {{ receipt.previousHash.slice(0,8) }} → {{ receipt.newHash.slice(0,8) }}</b>
          <code>{{ t('备份','Backup') }} {{ receipt.backupPath }} · {{ receipt.gitCommit }} · {{ receipt.strategy }}</code>
        </div>
        <el-tabs v-model="tab">
          <el-tab-pane name="nodes" :label="t('节点与演练','Nodes & preview')"><FlowEditor :flow="flow" :disabled="busy || !editable" /></el-tab-pane>
          <el-tab-pane name="js" :label="t('生成代码','Generated code')"><pre>{{ generated || t('请先生成预览。','Generate a preview first.') }}</pre></el-tab-pane>
          <el-tab-pane name="source" :label="t('原始脚本','Original source')"><pre>{{ raw || '—' }}</pre></el-tab-pane>
        </el-tabs>
      </div>
    </div>
    <el-dialog v-if="mode" :model-value="true" width="min(95vw,480px)" :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy"
      :title="mode === 'create' ? t('新建脚本','Create script') : t('另存为','Save as')" @close="mode = undefined">
      <el-input v-model="filename" :disabled="busy" placeholder="example.js" />
      <template #footer>
        <el-button :disabled="busy" @click="mode = undefined">{{ t('取消','Cancel') }}</el-button>
        <el-button type="primary" :disabled="busy" @click="create">{{ t('保存文件','Save file') }}</el-button>
      </template>
    </el-dialog>
  </ToolPane>
</template>
