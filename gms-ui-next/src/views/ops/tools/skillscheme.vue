<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from 'vue'
import ToolPane from './ToolPane.vue'
import ToolIcon from './ToolIcon.vue'
import { useTool } from './useTool'

defineOptions({ name: 'MapleOpsSkillscheme' })
type Scheme = { id: number; name: string; active: number; locked?: number; kind: 'CLIENT_BASELINE' | 'EDITABLE'; baselineId?: number }
type Skill = { id: number; name: string; desc: string; jobGroup: string; jobLabel: string; tier: number; maxLevel: number }
type Fields = Record<string, number>
type Entries = Record<number, Record<number, Fields>>
type Diff = Record<number, Record<number, Record<string, [number | null, number | null]>>>
const { t, can, api, busy, failed, run, done, warn } = useTool('skillscheme')
const base = '/skillScheme/v1/'
const long = { timeout: 125000 }
const list = ref<Scheme[]>()
const meta = ref<Array<{key:string;label:string}>>([])
const skills = shallowRef<Skill[]>([])
const current = ref<Scheme>()
const baseline = computed(() => list.value?.find(row => row.kind === 'CLIENT_BASELINE'))
const entries = shallowRef<Entries>({})
const original = shallowRef<Entries>({})
const diff = shallowRef<Diff>({})
const id = ref(0)
const search = ref('')
const group = ref('')
const tier = ref<number>()
const changed = ref(false)
const changesOnly = ref(false)
const copyName = ref('')
const draft = ref<{ level: number; values: Fields }>()
const lastApplied = ref<number>()
const needsPublish = ref<number>()
const selected = computed(() => skills.value.find(s => s.id === id.value))
const jobs = computed(() => new Map(skills.value.map(s => [s.jobGroup,s.jobLabel])))
const tiers = computed(() => [...new Set(skills.value.map(s => s.tier))].sort((a,b) => a-b))
const visible = computed(() => {
  const query = search.value.toLowerCase().trim()
  return skills.value.filter(s => (!changed.value || diff.value[s.id]) && (!group.value || s.jobGroup === group.value) &&
    (tier.value == null || tier.value === s.tier) && (!query || (s.id + ' ' + s.name + ' ' + s.desc).toLowerCase().includes(query)))
})
const columns = computed(() => {
  const keys = new Set([...Object.values(entries.value[id.value] || {}), ...Object.values(original.value[id.value] || {})].flatMap(row => Object.keys(row)))
  return meta.value.filter(m => keys.has(m.key))
})
const levels = computed(() => Object.keys(entries.value[id.value] || {}).map(Number).sort((a,b) => a-b)
  .filter(level => !changesOnly.value || diff.value[id.value]?.[level])
  .map(level => ({ level, fields: entries.value[id.value][level], old: original.value[id.value]?.[level], changes: diff.value[id.value]?.[level] })))
const editable = computed(() => can('edit') && current.value?.kind === 'EDITABLE' && current.value.locked !== 1)

async function select(scheme: Scheme) {
  current.value = undefined
  draft.value = undefined
  const refId = scheme.baselineId || baseline.value?.id
  const [rows, changes, refEntries] = await Promise.all([api.get<Entries>(base + 'entries/' + scheme.id, long),
    api.get<Diff>(base + 'diff/' + scheme.id, long), refId && refId !== scheme.id ? api.get<Entries>(base + 'entries/' + refId, long) : null])
  entries.value = rows
  diff.value = changes
  original.value = refEntries || rows
  if (!rows[id.value]) id.value = Number(Object.keys(rows)[0]) || 0
  current.value = scheme
}
async function load(prefer = current.value?.id) {
  list.value = current.value = undefined
  const [items, fields, tree] = await Promise.all([api.get<Scheme[]>(base + 'list'), api.get<typeof meta.value>(base + 'fieldMeta'),
    api.get<Skill[]>(base + 'skillTree', long)])
  list.value = items
  meta.value = fields
  skills.value = tree
  const next = items.find(s => s.id === prefer) || items.find(s => s.active === 1) || items[0]
  if (next) await select(next)
}
function init() {
  if (baseline.value || !list.value) return
  void run(async () => {
    const saved = await api.post<Scheme>(base + 'initBaseline', { sourceDir: '', force: false }, long)
    done()
    await load(saved.id)
  }, 'edit', t('从服务端现有技能数据创建一次性只读基线？不会强制覆盖。', 'Create the read-only baseline once from existing skill data without overwriting it?'))
}
function copy() {
  const source = current.value
  const newName = copyName.value.trim()
  if (!source || !newName) return
  void run(async () => {
    const created = await api.post<Scheme>(base + 'copy', { sourceId: source.id, newName }, long)
    copyName.value = ''
    done()
    await load(created.id)
  }, 'edit', t('复制技能方案？', 'Copy scheme?') + ' ' + source.name + ' → ' + newName)
}
function activate() {
  const target = current.value
  if (!target || (target.active === 1 && target.kind !== 'EDITABLE')) return
  void run(async () => {
    const result = await api.post<{diffSkills: number}>(base + 'activate', { schemeId: target.id }, long)
    if (!Number.isInteger(result?.diffSkills) || result.diffSkills < 0) throw new Error('Unconfirmed activation')
    lastApplied.value = result.diffSkills
    needsPublish.value = undefined
    done()
    await load(target.id)
  }, 'publish', target.name + ' · ' + (target.kind === 'CLIENT_BASELINE'
    ? t('恢复客户端基线，清除全服技能覆盖？','Restore the baseline and clear all skill overrides?')
    : target.active === 1 ? t('重新应用并向在线玩家下发保存的技能变更？','Reapply saved changes and broadcast them to online players?')
    : t('切换唯一生效方案，向在线玩家下发技能变更？','Make this the only active scheme and broadcast changes to online players?')))
}
function save() {
  const target = current.value
  if (!draft.value || !target || !editable.value) return
  const skillId = id.value
  const level = draft.value.level
  const fields = { ...draft.value.values }
  const previous = entries.value[skillId]?.[level]
  if (!previous || !Object.values(fields).every(n => Number.isInteger(n) && n >= -2147483648 && n <= 2147483647)) {
    return warn(t('请输入有效的整数属性。', 'Use valid integer attributes.'))
  }
  const delta = Object.keys(fields).filter(k => fields[k] !== previous[k]).map(k => k + ' ' + previous[k] + ' → ' + fields[k])
  if (!delta.length) return warn(t('没有修改', 'No changes'))
  void run(async () => {
    const latest = (await api.get<Entries>(base + 'entries/' + target.id, long))[skillId]?.[level]
    if (!latest || Object.keys(previous).length !== Object.keys(latest).length || Object.keys(previous).some(k => latest[k] !== previous[k])) {
      return warn(t('该等级已被修改，请刷新。','This level changed. Refresh before saving.'))
    }
    await api.post(base + 'updateEntry', { schemeId: target.id, skillId, level, fields })
    if (target.active === 1) needsPublish.value = target.id
    done()
    await select(target)
  }, 'edit', t('保存该等级全部属性？', 'Save all fields for this level?') + ' ' + target.name + ' #' + skillId + ' Lv.' + level + ' · ' + delta.join(', '))
}
onMounted(() => run(load))
</script>

<template>
  <ToolPane :title="t('技能方案','Skill schemes')" :busy="busy" :failed="failed">
    <template #actions>
      <el-button :disabled="busy" @click="run(load)">{{ t('刷新','Refresh') }}</el-button>
      <el-button v-if="can('edit') && list && !baseline" :disabled="busy" type="primary" @click="init">{{ t('初始化客户端基线','Initialize baseline') }}</el-button>
    </template>
    <div class="tool-row">
      <el-select :model-value="current?.id" :disabled="busy" :placeholder="t('选择方案','Select scheme')" @change="(v:number) => run(() => select(list!.find(s => s.id === v)!))">
        <el-option v-for="s in list" :key="s.id" :value="s.id" :label="s.name + (s.active === 1 ? t(' · 生效中',' · Active') : '')" />
      </el-select>
      <el-tag v-if="current?.kind === 'CLIENT_BASELINE'" type="info">{{ t('只读基线','Read-only baseline') }}</el-tag>
      <template v-if="current && can('edit')">
        <el-input v-model="copyName" :placeholder="t('新方案名','New scheme name')" :disabled="busy" />
        <el-button :disabled="busy || !copyName.trim()" @click="copy">{{ t('复制方案','Copy scheme') }}</el-button>
      </template>
      <el-button v-if="current && can('publish')" type="primary" :disabled="busy || (current.active === 1 && current.kind !== 'EDITABLE')" @click="activate">
        {{ current.active === 1 ? t('重新下发','Reapply') : t('全服启用','Activate globally') }}
      </el-button>
      <el-tag v-if="lastApplied != null">{{ t('上次启用的差异技能数','Last activation changes') }} {{ lastApplied }}</el-tag>
    </div>
    <el-alert v-if="current && needsPublish === current.id" :closable="false" type="warning"
      :title="t('数值已保存，尚未应用到在线玩家。需要发布权限重新下发。','Saved changes are pending. An authorized publisher must reapply them for online players.')" />
    <div v-if="current" class="tool-split">
      <div class="tool-box">
        <el-input v-model="search" :placeholder="t('编号、名称或描述','ID, name or description')" clearable />
        <el-select v-model="group" :placeholder="t('全部职业','All jobs')" clearable filterable>
          <el-option v-for="[key,label] in jobs" :key="key" :value="key" :label="label" />
        </el-select>
        <el-select v-model="tier" clearable :placeholder="t('全部转职','All tiers')"><el-option v-for="n in tiers" :key="n" :value="n" :label="t('转职等级 ','Tier ') + n" /></el-select>
        <el-checkbox v-model="changed">{{ t('只看改动技能','Modified skills') }} ({{ Object.keys(diff).length }})</el-checkbox>
        <el-select-v2 v-model="id" filterable :disabled="busy" :options="visible.map(s => ({value:s.id, label: (diff[s.id] ? '● ' : '') + s.name + ' #' + s.id}))" :placeholder="t('选择技能','Choose skill')" />
        <span class="tool-note">{{ visible.length }} {{ t('项匹配','matches') }}</span>
      </div>
      <div class="tool-stack">
        <div class="tool-row">
          <ToolIcon category="skill" :id="id" /><b>{{ selected?.name }} #{{ id }}</b>{{ selected?.jobLabel }}
          <el-checkbox v-model="changesOnly">{{ t('只看改动等级','Modified levels') }}</el-checkbox>
        </div>
        <p class="tool-note">{{ selected?.desc }}</p>
        <el-table :data="levels" max-height="530" stripe>
          <el-table-column prop="level" width="77" fixed :label="t('等级','Level')" />
          <el-table-column v-for="m in columns" :key="m.key" min-width="120" :label="t(m.label,m.key)">
            <template #default="{row}">
              <el-tag v-if="row.changes?.[m.key]" type="warning">{{ row.old?.[m.key] ?? '—' }} → {{ row.fields[m.key] ?? '—' }}</el-tag>
              <span v-else>{{ row.fields[m.key] ?? '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column v-if="editable" width="82" fixed="right">
            <template #default="{ row }"><el-button link type="primary" :disabled="busy" @click="draft = { level: row.level, values: { ...row.fields } }">{{ t('编辑','Edit') }}</el-button></template>
          </el-table-column>
        </el-table>
      </div>
    </div>
    <el-dialog v-if="draft && editable" :model-value="true" :title="selected?.name + ' · Lv.' + draft.level" :close-on-click-modal="false"
      :show-close="!busy" :close-on-press-escape="!busy" width="min(95vw,500px)" @close="draft = undefined">
      <el-form label-width="auto" :disabled="busy" @submit.prevent>
        <template v-for="m in columns" :key="m.key">
          <el-form-item v-if="m.key in draft.values" :label="t(m.label,m.key)">
            <el-input-number v-model="draft.values[m.key]" :precision="0" :min="-2147483648" :max="2147483647" />
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button :disabled="busy" @click="draft = undefined">{{ t('取消','Cancel') }}</el-button>
        <el-button type="primary" :disabled="busy" @click="save">{{ t('保存等级','Save level') }}</el-button>
      </template>
    </el-dialog>
  </ToolPane>
</template>
