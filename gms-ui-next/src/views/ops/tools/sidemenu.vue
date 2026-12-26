<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useTool } from './useTool'
import ToolPane from './ToolPane.vue'
import { confirmDiscard } from './scripts'
import { helperRows, publishedHelperStates, updateHelper, type HelperGroup, type HelperRow, type HelperSetting, type HelperState }
  from '../../../../../gms-ui/src/api/gameHelperStates'

defineOptions({ name: 'MapleOpsSidemenu' })
type Item = { id: string; title: string; parentId: string | null; kind: 'folder' | 'leaf'; action: 'Builtin' | 'NpcScript' | 'ChatCmd'
  arg: string; iconKey: string; enabled: boolean; order: number; hasUpdate?: boolean; showArrow?: boolean }
type Snapshot = { revision: number; jsonText: string | null }
type Menu = { schemaVersion: number; items: Item[]; features: Array<{ id: string; enabled: boolean }>; icons: unknown[]; helperStates?: HelperSetting[] }
type Option = { id: string; title: string; enabled: boolean }
type Npc = { id: string; label: string }
const { t, can, api, run, busy, failed, done, warn } = useTool('sidemenu')
const base = '/sideMenu/v1/'
// Bundle the shared PNGs into this application. No request is made to a legacy web server.
const bundled = import.meta.glob<string>('../../../../../gms-ui/public/side-icons/*.png', { eager: true, query: '?url', import: 'default' })
const iconUrls = new Map(Object.entries(bundled).map(([file,url]) => [file.slice(file.lastIndexOf('/')+1,-4),url]))
const dirty = ref(false)
const doc = ref<Menu>()
const revision = ref(0)
const features = ref<Option[]>([])
const icons = ref<string[]>([])
const npcs = ref<Npc[]>([])
const current = ref('')
const editing = ref(false)
const form = ref<Item>()
const npc = ref('')
const shop = ref(false)
const sorted = computed(() => [...(doc.value?.items || [])].sort((a,b) => a.order-b.order || a.id.localeCompare(b.id)))
const folders = computed(() => sorted.value.filter(x => x.kind === 'folder'))
const members = computed(() => sorted.value.filter(x => x.kind === 'leaf' && (x.parentId || '') === current.value))
const active = computed(() => folders.value.find(x => x.id === current.value))
const writable = computed(() => !!doc.value && can('publish') && !busy.value)

const assistant = ref(false)
const helperGroup = ref<HelperGroup | 'all'>('all')
const helperSearch = ref('')
const helperGroups = computed(() => [
  { id: 'all', title: t('所有入口', 'All entries') },
  { id: 'legacy', title: t('原有入口与公告', 'Panels and notices') },
  { id: 'pinned', title: t('常用功能', 'Shortcuts') },
  { id: 'extra', title: t('侧栏扩展', 'Extra sidebar entries') }
])
const allHelpers = computed(() => doc.value ? helperRows(doc.value, t) : [])
const assistantCounts = computed(() => ({
  disabled: allHelpers.value.filter(x => x.state === 'disabled').length,
  hidden: allHelpers.value.filter(x => x.state === 'hidden').length
}))
const visibleHelpers = computed(() => {
  const query = helperSearch.value.trim().toLowerCase()
  return allHelpers.value.filter(x => (helperGroup.value === 'all' || x.group === helperGroup.value)
    && (!query || x.id.includes(query) || x.title.toLowerCase().includes(query)))
})
function changeHelper(row: HelperRow, state: HelperState, reason: string) {
  if (!writable.value || !doc.value) return
  updateHelper(doc.value, row, state, reason)
  dirty.value = true
}

async function load() {
  if (dirty.value && !await confirmDiscard(t)) return
  const [saved, options, keys, scripts] = await Promise.all([api.get<Snapshot>(base + 'get'), api.get<Option[]>(base + 'feature/list'),
    api.get<string[]>(base + 'icon/list'), api.get<Npc[]>(base + 'npc-script/list')])
  const next: Menu = saved.jsonText ? JSON.parse(saved.jsonText) : { schemaVersion: 1, items: [], features: [], icons: [] }
  if (!Number.isSafeInteger(saved.revision) || !Array.isArray(next.items) || (saved.revision > 0 && !saved.jsonText)) throw new Error('Invalid menu')
  revision.value = saved.revision
  doc.value = next
  features.value = options.filter(x => x.enabled)
  icons.value = keys
  npcs.value = scripts
  current.value = folders.value[0]?.id || ''
  dirty.value = false
}
function edit(kind: Item['kind'], existing?: Item) {
  if (!writable.value) return
  editing.value = !!existing
  form.value = existing ? { ...existing } : {
    id: kind + '_' + Date.now(), title: '', kind, parentId: kind === 'leaf' ? current.value : null, enabled: true,
    iconKey: kind === 'folder' ? 'Daily' : 'GalaxyStar', order: ((kind === 'folder' ? folders : members).value.length + 1) * 10,
    action: 'Builtin', arg: '', hasUpdate: false, showArrow: false
  }
  const arg = form.value.action === 'NpcScript' ? form.value.arg || '' : ''
  npc.value = arg.split(':')[0]
  shop.value = arg.endsWith(':shop')
}
function accept() {
  const row = form.value
  if (!writable.value || !row || !doc.value) return
  if (!row.id?.trim() || !row.title.trim() || !Number.isInteger(row.order)) return warn(t('请填写编号、标题和整数顺序。', 'Provide an ID, title and integer sort order.'))
  const list = doc.value.items
  const index = list.findIndex(x => x.id === row.id)
  if (editing.value !== (index >= 0)) return warn(t('编号重复或已失效。', 'Duplicate or stale ID.'))
  row.parentId = row.kind === 'leaf' ? row.parentId || null : null
  if (row.kind === 'leaf') {
    if (row.action === 'NpcScript') row.arg = npc.value ? npc.value + (shop.value ? ':shop' : '') : ''
    if (!row.arg?.trim()) return warn(t('请选择绑定的功能或填写指令。', 'Choose a feature or enter a command.'))
    if (list.some(x => x.id !== row.id && x.kind === 'leaf' && x.arg === row.arg)) return warn(t('该功能已被其他菜单绑定。', 'Another menu already uses this action.'))
  } else { row.action = 'Builtin'; row.arg = '' }
  if (index >= 0) list[index] = { ...row }
  else list.push({ ...row })
  current.value = row.kind === 'folder' ? row.id : row.parentId || ''
  form.value = undefined
  dirty.value = true
}
function move(index: number, by: number) {
  if (!writable.value) return
  const list = [...members.value]
  if (!list[index] || !list[index + by]) return
  list.splice(index + by, 0, ...list.splice(index, 1))
  list.forEach((x,i) => { x.order = (i + 1) * 10 })
  dirty.value = true
}
function remove(row: Item) {
  if (!writable.value) return
  const count = doc.value?.items.filter(x => x.parentId === row.id).length || 0
  void run(async () => {
    if (!doc.value) return
    doc.value.items = doc.value.items.filter(x => x.id !== row.id && x.parentId !== row.id)
    if (current.value === row.id) current.value = ''
    dirty.value = true
  }, 'publish', t('从草稿中删除此项及子项？', 'Remove this entry and its children from the draft?') + ' ' + row.title + ' (+' + count + ')')
}
function publish() {
  if (!writable.value || !dirty.value || !doc.value) return
  if (!doc.value.items.length) return warn(t('请至少保留一个菜单项。','Keep at least one menu entry.'))
  const next = revision.value + 1
  // The 083 client ignores revisions through its previously cached built-in seed (v3).
  const published = Math.max(4, next)
  const helperStates = publishedHelperStates(doc.value)
  const jsonText = JSON.stringify({ ...doc.value, revision: next, helperStates })
  void run(async () => {
    const before = await api.get<{ revision: number }>(base + 'revision')
    if (before.revision !== revision.value) return warn(t('菜单版本已变化，请重载核对。', 'Menu changed. Reload before publishing.'))
    const reply = await api.post<{ revision: number }>(base + 'save', { expectedRevision: revision.value, jsonText, remark: 'web-edit' })
    if (reply.revision !== published) throw new Error('Unexpected menu revision')
    const current = await api.get<Snapshot>(base + 'get')
    if (!current.jsonText || current.revision !== published) throw new Error('Menu changed')
    const saved = JSON.parse(current.jsonText)
    if (saved.revision !== published || JSON.stringify(saved.items) !== JSON.stringify(doc.value?.items)) throw new Error('Menu differs')
    if (JSON.stringify(saved.helperStates) !== JSON.stringify(helperStates)) throw new Error('Helper settings differ')
    if (doc.value) doc.value.helperStates = helperStates
    revision.value = published
    dirty.value = false
    done()
  }, 'publish', t('发布侧栏与游戏助手设置？客户端将收到新版本。', 'Publish sidebar and game assistant settings for all clients?') + ' v' + revision.value + ' → v' + published)
}
onMounted(() => run(load))
</script>

<template>
  <ToolPane :title="t('客户端侧栏菜单', 'Client sidebar')" :busy="busy" :failed="failed">
    <template #actions>
      <el-tag v-if="doc">v{{ revision }}</el-tag>
      <el-tag v-if="dirty" type="warning">{{ t('草稿未发布', 'Unpublished changes') }}</el-tag>
      <el-button :disabled="busy" @click="run(load)">{{ t('重新加载', 'Reload') }}</el-button>
      <el-button v-if="can('publish')" type="primary" :disabled="busy || !dirty" @click="publish">{{ t('保存并发布', 'Save and publish') }}</el-button>
    </template>
    <div v-if="doc" class="tool-row">
      <el-radio-group v-model="assistant">
        <el-radio-button :value="false">{{ t('侧栏目录', 'Sidebar') }}</el-radio-button>
        <el-radio-button :value="true">{{ t('游戏助手', 'Game assistant') }}</el-radio-button>
      </el-radio-group>
      <el-tag v-if="assistant" type="info">{{ t('灰显', 'Disabled') }} {{ assistantCounts.disabled }} · {{ t('隐藏', 'Hidden') }} {{ assistantCounts.hidden }}</el-tag>
    </div>
    <section v-if="doc && assistant" class="tool-stack">
      <p class="tool-note">{{ t('仅调整游戏助手内的入口。开放沿用原有权限，已停用的功能或目录仍不可用。保存时一并发布侧栏与助手草稿。',
        'Only affects the game assistant. Open respects existing permissions and disabled folders. Publishing saves both drafts.') }}</p>
      <div class="tool-row">
        <el-select v-model="helperGroup" style="width: 180px" :aria-label="t('入口分组','Entry group')">
          <el-option v-for="g in helperGroups" :key="g.id" :value="g.id" :label="g.title" />
        </el-select>
        <el-input v-model="helperSearch" clearable style="max-width: 290px" :placeholder="t('查找名称或入口标识','Find by name or ID')" />
      </div>
      <el-table :data="visibleHelpers" stripe row-key="id" max-height="560">
        <el-table-column :label="t('助手入口','Entry')" min-width="190">
          <template #default="{ row }">
            <b>{{ row.title }}</b>
            <el-tag v-if="row.blocked" size="small" type="warning">{{ t('原功能已停用','Source disabled') }}</el-tag>
            <el-tag v-if="row.restricted" size="small" type="warning">{{ t('助手不支持该绑定','Unsupported binding') }}</el-tag>
            <div class="tool-note">{{ row.id }}</div>
          </template>
        </el-table-column>
        <el-table-column :label="t('助手状态','Visibility')" width="256">
          <template #default="{ row }">
            <el-radio-group :model-value="row.state" size="small" :disabled="!writable" :aria-label="row.title"
                            @change="changeHelper(row as HelperRow, $event as HelperState, row.reason)">
              <el-radio-button value="open">{{ t('开放','Open') }}</el-radio-button>
              <el-radio-button value="disabled">{{ t('灰显','Disabled') }}</el-radio-button>
              <el-radio-button value="hidden">{{ t('隐藏','Hidden') }}</el-radio-button>
            </el-radio-group>
          </template>
        </el-table-column>
        <el-table-column :label="t('原因（选填，最多 40 字）','Reason (optional, up to 40 characters)')" min-width="230">
          <template #default="{ row }">
            <el-input v-if="row.state !== 'open'" :model-value="row.reason" :disabled="!writable" maxlength="40"
                      :aria-label="row.title + t('原因',' reason')" show-word-limit clearable
                      @input="changeHelper(row as HelperRow, row.state, $event)" />
            <span v-else class="tool-note">—</span>
          </template>
        </el-table-column>
      </el-table>
    </section>
    <div v-else-if="doc" class="tool-split">
      <aside class="tool-box">
        <el-button v-if="can('publish')" plain :disabled="busy" @click="edit('folder')">{{ t('新增目录', 'New folder') }}</el-button>
        <el-menu :default-active="current || '_root_'" @select="(key:string) => current = key === '_root_' ? '' : key">
          <el-menu-item index="_root_">{{ t('根目录', 'Root') }}</el-menu-item>
          <el-menu-item v-for="folder in folders" :key="folder.id" :index="folder.id">{{ folder.title }} {{ folder.enabled ? '' : '×' }}</el-menu-item>
        </el-menu>
      </aside>
      <div class="tool-stack">
        <div class="tool-row">
          <b>{{ active?.title || t('根目录', 'Root') }}</b>
          <template v-if="can('publish')">
            <el-button :disabled="busy" type="primary" @click="edit('leaf')">{{ t('新增成员', 'Add entry') }}</el-button>
            <el-button v-if="active" :disabled="busy" @click="edit('folder',active)">{{ t('编辑目录', 'Edit folder') }}</el-button>
            <el-button v-if="active" :disabled="busy" type="danger" plain @click="remove(active)">{{ t('删除目录', 'Remove folder') }}</el-button>
          </template>
        </div>
        <el-table :data="members" stripe row-key="id">
          <el-table-column prop="order" width="68" :label="t('顺序','Order')" />
          <el-table-column min-width="150" :label="t('标题','Title')">
            <template #default="{ row }">
              <el-image v-if="iconUrls.has(row.iconKey)" :src="iconUrls.get(row.iconKey)" style="width:22px;height:22px;vertical-align:middle"><template #error>·</template></el-image>
              {{ row.title }} {{ row.showArrow ? '›' : '' }}
              <el-tag v-if="row.hasUpdate" size="small" type="danger">{{ t('更新','New') }}</el-tag>
              <div class="tool-note">{{ row.id }}</div>
            </template>
          </el-table-column>
          <el-table-column min-width="142" :label="t('绑定', 'Action')">
            <template #default="{ row }">{{ row.action }} · {{ row.arg }}</template>
          </el-table-column>
          <el-table-column width="86" :label="t('启用', 'Enabled')"><template #default="{ row }"><el-switch v-model="row.enabled" :disabled="!writable" @change="dirty = true" /></template></el-table-column>
          <el-table-column v-if="can('publish')" width="182" :label="t('操作','Actions')">
            <template #default="{ row, $index }">
              <el-button link :disabled="!writable || !$index" @click="move($index,-1)">↑</el-button>
              <el-button link :disabled="!writable || $index === members.length-1" @click="move($index,1)">↓</el-button>
              <el-button link type="primary" :disabled="!writable" @click="edit('leaf',row as Item)">{{ t('编辑','Edit') }}</el-button>
              <el-button link type="danger" :disabled="!writable" @click="remove(row as Item)">{{ t('删除','Delete') }}</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>
    <el-dialog v-if="form" :model-value="true" :title="form.kind === 'folder' ? t('目录','Folder') : t('菜单成员','Menu entry')" width="min(95vw,520px)" :close-on-click-modal="false" @close="form = undefined">
      <el-form label-position="top" @submit.prevent>
        <el-form-item label="ID"><el-input v-model.trim="form.id" :disabled="editing" /></el-form-item>
        <el-form-item :label="t('标题','Title')"><el-input v-model.trim="form.title" /></el-form-item>
        <el-form-item :label="t('图标','Icon')">
          <el-select v-model="form.iconKey" clearable filterable allow-create>
            <el-option v-for="k in icons" :key="k" :value="k"><img v-if="iconUrls.has(k)" :src="iconUrls.get(k)" alt="" width="22" height="22" style="vertical-align:middle" /> {{ k }}</el-option>
          </el-select>
        </el-form-item>
        <template v-if="form.kind === 'leaf'">
          <el-form-item :label="t('所属目录','Parent folder')"><el-select v-model="form.parentId" clearable :placeholder="t('根目录','Root')"><el-option v-for="f in folders" :key="f.id" :value="f.id" :label="f.title" /></el-select></el-form-item>
          <el-form-item :label="t('绑定类型','Action type')">
            <el-radio-group v-model="form.action" @change="form.arg = ''; npc = ''; shop = false">
              <el-radio-button value="Builtin">{{ t('内置功能','Built-in') }}</el-radio-button><el-radio-button value="NpcScript">NPC</el-radio-button><el-radio-button value="ChatCmd">{{ t('指令','Command') }}</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item :label="t('功能或指令','Feature or command')">
            <el-select v-if="form.action === 'Builtin'" v-model="form.arg" filterable><el-option v-for="f in features" :key="f.id" :value="f.id" :label="f.title + ' · ' + f.id" /></el-select>
            <template v-else-if="form.action === 'NpcScript'">
              <el-select v-model="npc" filterable><el-option v-for="n in npcs" :key="n.id" :value="String(n.id)" :label="n.label + ' · ' + n.id" /></el-select>
              <el-checkbox v-model="shop">{{ t('打开商店','Open shop') }}</el-checkbox>
            </template>
            <el-input v-else v-model.trim="form.arg" />
          </el-form-item>
        </template>
        <el-form-item :label="t('顺序','Order')"><el-input-number v-model="form.order" :precision="0" /></el-form-item>
        <el-checkbox v-model="form.enabled">{{ t('启用','Enabled') }}</el-checkbox>
        <el-checkbox v-model="form.hasUpdate">{{ t('更新标记','Update badge') }}</el-checkbox>
        <el-checkbox v-model="form.showArrow">{{ t('展开箭头','Show arrow') }}</el-checkbox>
      </el-form>
      <template #footer>
        <el-button @click="form = undefined">{{ t('取消','Cancel') }}</el-button>
        <el-button type="primary" :disabled="!writable" @click="accept">{{ t('应用到草稿','Apply to draft') }}</el-button>
      </template>
    </el-dialog>
  </ToolPane>
</template>
