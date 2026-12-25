<script setup lang="ts">
import { computed, onBeforeUnmount, onDeactivated, ref } from 'vue'
import type { InputInstance } from 'element-plus'
import ToolPane from './ToolPane.vue'
import ScriptBrowser from './ScriptBrowser.vue'
import { checkPath, confirmDiscard, isHash, keyOf, type ScriptFile } from './scripts'
import { complete, type Hint } from './scriptHints'
import { useTool } from './useTool'

defineOptions({ name: 'MapleOpsFile' })
const { t, api, can, busy, failed, run, done, warn, viewGuard } = useTool('file')
const file = ref<ScriptFile>()
const source = ref('')
const content = ref('')
const hash = ref('')
const dirty = computed(() => source.value !== content.value)
const writable = computed(() => can('publish') && file.value?.title.endsWith('.js') && isHash(hash.value))
const editor = ref<InputInstance>()
const automatic = ref(false)
let timer: number | undefined
const snippets = ['cm.sendNext("");', 'cm.sendOk("");', 'cm.sendYesNo("");', 'cm.sendSimple("");', 'cm.dispose();', 'qm.dispose();', 'rm.getPlayer();']
const hintList = ref<ReturnType<typeof complete>>()
const focusIndex = ref(0)
function suggest() {
  const input = editor.value?.textarea
  hintList.value = input && input.selectionStart === input.selectionEnd && writable.value && !busy.value
    ? complete(input.value, input.selectionStart) : undefined
  focusIndex.value = 0
}
function acceptHint(hint: Hint) {
  const input = editor.value?.textarea
  const list = hintList.value
  if (!input || !list || busy.value || !writable.value || input.selectionStart !== list.cursor) return
  const paired = input.value[list.cursor] !== '('
  input.setRangeText(hint.name + (paired ? '()' : ''), list.start, list.cursor, 'end')
  if (paired && !hint.signature.startsWith(hint.name + '()')) input.setSelectionRange(input.selectionStart - 1, input.selectionStart - 1)
  content.value = input.value
  hintList.value = undefined
  input.focus()
  schedule()
}
function keyDown(event: Event) {
  if (!(event instanceof KeyboardEvent) || event.isComposing) return
  if (event.ctrlKey && event.code === 'Space') { event.preventDefault(); suggest(); return }
  const hints = hintList.value?.hints
  if (!hints) return
  if (event.key === 'Tab' && !event.shiftKey) {
    event.preventDefault()
    acceptHint(hints[focusIndex.value])
  } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
    event.preventDefault()
    focusIndex.value = (focusIndex.value + (event.key === 'ArrowDown' ? 1 : -1) + hints.length) % hints.length
  } else if (event.key !== 'Shift') hintList.value = undefined
}
function stop() { hintList.value = undefined; automatic.value = false; clearTimeout(timer) }
onBeforeUnmount(stop)
onDeactivated(stop)

async function snapshot(target: ScriptFile) {
  const data = keyOf(target)
  const readHash = () => api.post<string>('/file/v1/tree/hash', data)
  const before = await readHash()
  const text = await api.post<string>('/file/v1/tree/read', data)
  if (typeof text !== 'string' || !isHash(before) || await readHash() !== before) throw new Error('File changed while reading')
  return { text, hash: before }
}
function open(target: ScriptFile) {
  const sameView = viewGuard()
  void run(async () => {
    stop()
    if (dirty.value && !await confirmDiscard(t)) return
    if (!sameView()) return
    const data = await snapshot(target)
    if (!sameView()) return
    file.value = target
    source.value = content.value = data.text
    hash.value = data.hash
  })
}
function save(auto = false) {
  const current = file.value
  if (!current || !writable.value || !dirty.value || (auto && !automatic.value)) return
  const text = content.value
  if (!text.trim()) return warn(t('不能写入空脚本。', 'Cannot write an empty script.'))
  const expectedHash = hash.value
  const sameView = viewGuard()
  clearTimeout(timer)
  void run(async () => {
    if (!can('publish') || (auto && !automatic.value)) return
    await checkPath(current)
    if (!sameView() || !can('publish') || (auto && !automatic.value)) return
    // Disable any further writes until the server echoes our exact content and a stable hash.
    hash.value = ''
    try {
      await api.post('/file/v1/tree/write', { ...keyOf(current), expectedHash, content: text })
      const after = await snapshot(current)
      if (after.text !== text) throw new Error('Saved text differs')
      source.value = text
      hash.value = after.hash
      done()
    } catch (error) {
      stop()
      failed.value = t('保存或校验失败，请保留本地草稿，再重读文件核对版本。', 'Save or verification failed. Keep a local draft and reopen the file to check its version.')
      warn(failed.value)
      return
    }
  }, auto ? undefined : 'publish', auto ? undefined : t('保存脚本并生成备份？运行中游戏可能在下次调用时执行新代码。', 'Save this script with a backup? The live game may execute the new code on the next call.') + ' ' + current.path)
}
function toggleAuto() {
  if (automatic.value) return stop()
  const current = file.value
  if (!writable.value || busy.value || !current) return
  // run checks the same activation before and after confirmation, including a round-trip to another tab.
  void run(async () => {
    if (current !== file.value || !writable.value) return
    automatic.value = true
    schedule()
  }, 'publish', t('启用自动保存？每次停止编辑 2 秒后写入并备份，切页或切换文件时关闭。',
    'Enable auto-save? Save and back up after two idle seconds until you switch files or pages.') + ' ' + current.path)
}
function schedule() {
  clearTimeout(timer)
  if (!automatic.value) return
  const sameView = viewGuard()
  timer = window.setTimeout(() => { if (sameView()) save(true) }, 2000)
}
function insert(code: string) {
  const input = editor.value?.textarea
  if (!input || !writable.value || busy.value) return
  input.setRangeText(code, input.selectionStart, input.selectionEnd, 'end')
  content.value = input.value
  input.focus()
  schedule()
}
</script>

<template>
  <ToolPane :title="t('脚本文件', 'Script files')" :busy="busy" :failed="failed">
    <template #actions>
      <el-button v-if="file" :disabled="busy" @click="open(file)">{{ t('重新读取', 'Reopen') }}</el-button>
      <template v-if="can('publish')">
        <el-switch :model-value="automatic" :disabled="busy || !writable" :active-text="t('自动保存', 'Auto-save')" @change="toggleAuto" />
        <el-button type="primary" :disabled="busy || !writable || !dirty" @click="save()">{{ t('保存脚本', 'Save script') }}</el-button>
      </template>
    </template>
    <el-alert v-if="can('publish')" type="warning" :closable="false"
      :title="t('脚本会由游戏服务执行，可影响所有在线玩家。只发布已审核的代码。自动保存期间，每次写入都可能生效。','Scripts run on the game server and may affect all online players. Publish only reviewed code. Each auto-save can take effect.')" />
    <div class="tool-split">
      <ScriptBrowser slug="file" :disabled="busy" @select="open" />
      <div v-if="file" class="tool-stack">
        <div class="tool-row">
          <b>{{ file.path }}</b>
          <el-tag v-if="dirty" type="warning">{{ t('未保存', 'Unsaved') }}</el-tag>
          <el-tag v-if="!writable" type="info">{{ t('只读', 'Read-only') }}</el-tag>
          <el-tag>{{ content.split('\n').length }} {{ t('行', 'lines') }}</el-tag>
        </div>
        <div class="tool-row">
          <el-select v-if="writable" :model-value="''" :disabled="busy" filterable :placeholder="t('插入常用调用', 'Insert snippet')" @change="insert">
            <el-option v-for="code in snippets" :key="code" :value="code" />
          </el-select>
          <span class="tool-note">{{ hash.slice(0,12) }} · Ctrl / ⌘ + S</span>
        </div>
        <small v-if="writable">{{ t('输入 cm. 等对象查看方法，↑ ↓ 选择，Tab 补全，Esc 关闭。', 'Type cm. or another object. Use ↑ ↓ to select, Tab to insert, Esc to close.') }}</small>
        <div v-if="hintList" class="script-hints">
          <button v-for="(hint, i) in hintList.hints" :key="hint.signature" type="button"
            :class="{ picked: i === focusIndex }" @mousedown.prevent @click="acceptHint(hint)">{{ hint.signature }}</button>
        </div>
        <el-input ref="editor" v-model="content" class="tool-code" spellcheck="false" type="textarea" :rows="24" :readonly="busy || !writable"
          @input="schedule(); suggest()" @keydown="keyDown" @blur="hintList = undefined" @click="suggest" @keydown.ctrl.s.prevent="save()" @keydown.meta.s.prevent="save()" />
      </div>
      <el-empty v-else :description="t('从左侧目录选择脚本', 'Select a script to open')" />
    </div>
  </ToolPane>
</template>

<style scoped>
.script-hints { display: grid; min-width: 0; background: var(--el-bg-color); border: 1px solid var(--el-border-color); }
.script-hints button { background: transparent; color: inherit; text-align: left; border: 0; cursor: pointer;
  padding: 4px 9px; overflow-wrap: anywhere; font: 13px/1.35 Consolas, monospace; }
.script-hints .picked, .script-hints button:hover { color: var(--el-text-color-primary); background: var(--el-color-primary-light-9); }
</style>
