<script setup lang="ts">
import { computed, onMounted, ref, shallowRef, watch } from 'vue'
import ToolPane from './ToolPane.vue'
import ToolIcon from './ToolIcon.vue'
import { useTool } from './useTool'
import { buildPlan, fieldRange, hitCountFromBullets, limit, maxLevel, releaseChanges, risks, risky, writable } from './skillSchemePlan'
import type { Adjustment, Change, Diff, Entries, Scheme } from './skillSchemePlan'

defineOptions({ name: 'MapleOpsSkillscheme' })
type Skill = { id: number; name: string; desc: string; jobGroup: string; jobLabel: string; tier: number; maxLevel: number }
type Field = { key: string; label: string }
type Review = { target: Scheme; rows: Change[] } & (
  { mode: 'save'; note?: string } |
  { mode: 'release'; live?: Scheme; expectedDiff: Diff }
)
const { t, can, api, busy, failed, run, done, warn, viewGuard } = useTool('skillscheme')
const base = '/skillScheme/v1/'
const long = { timeout: 125000 }
const list = ref<Scheme[]>()
const meta = shallowRef<Field[]>([])
const skills = shallowRef<Skill[]>([])
const current = ref<Scheme>()
const live = computed(() => list.value?.find(row => row.active === 1))
const baseline = computed(() => list.value?.find(row => row.kind === 'CLIENT_BASELINE'))
const entries = shallowRef<Entries>({})
const diff = shallowRef<Diff>({})
const id = ref(0)
const search = ref('')
const group = ref('')
const tier = ref<number>()
const changed = ref(false)
const changesOnly = ref(false)
const copyName = ref('')
const copiedFrom = ref<Scheme>()
const selectedIds = ref<number[]>([])
const page = ref(1)
const pageSize = 10
const notice = ref('')
const byId = computed(() => new Map(skills.value.map(s => [s.id,s])))
const selected = computed(() => byId.value.get(id.value))
const jobs = computed(() => new Map(skills.value.map(s => [s.jobGroup,s.jobLabel])))
const tiers = computed(() => [...new Set(skills.value.map(s => s.tier))].sort((a,b) => a-b))
const visible = computed(() => {
  const q = search.value.trim().toLowerCase()
  return skills.value.filter(s => (!group.value || s.jobGroup === group.value) && (!changed.value || diff.value[s.id]) &&
    (tier.value == null || s.tier === tier.value) && (!q || [s.id, s.name, s.desc].join(' ').toLowerCase().includes(q)))
})
const windowRows = computed(() => visible.value.slice((page.value-1)*pageSize, page.value*pageSize))
const labels = computed(() => new Map(meta.value.map(f => [f.key,t(f.label,f.key)])))
const columns = computed(() => {
  const keys = new Set(Object.values(entries.value[id.value] || {}).flatMap(row => Object.keys(row)))
  return meta.value.filter(m => keys.has(m.key))
})
const levels = computed(() => Object.keys(entries.value[id.value] || {}).map(Number).sort((a,b) => a-b)
  .filter(level => !changesOnly.value || diff.value[id.value]?.[level])
  .map(level => ({ level, fields: entries.value[id.value][level], changes: diff.value[id.value]?.[level] })))
const editable = computed(() => can('edit') && writable(current.value))
watch(visible, rows => {
  const i = rows.findIndex(s => s.id === id.value)
  if (i < 0) id.value = rows[0]?.id || 0
  page.value = i < 0 ? 1 : Math.floor(i / pageSize) + 1
})
function togglePage(checked: boolean) {
  const ids = new Set(selectedIds.value)
  for (const row of windowRows.value) {
    if (checked && entries.value[row.id]) ids.add(row.id)
    else ids.delete(row.id)
  }
  selectedIds.value = [...ids]
}
const pageChecks = computed(() => windowRows.value.filter(s => entries.value[s.id]))
const checkedHere = computed(() => pageChecks.value.filter(s => selectedIds.value.includes(s.id)).length)
function status(s: Scheme) {
  if (s.active === 1) return t('全服生效','Live')
  if (s.kind === 'CLIENT_BASELINE') return t('客户端基线','Client baseline')
  return writable(s) ? t('草稿','Draft') : t('历史版本','Previous version')
}
function schemeLabel(s: Scheme) { return s.name + '  #' + s.id }
function releaseLabel(s: Scheme) {
  if (s.kind === 'CLIENT_BASELINE') return t('恢复全服基线','Restore global baseline')
  return writable(s) ? t('发布到全服','Publish globally') : t('全服回滚至此版本','Roll back globally')
}
const readList = () => api.get<Scheme[]>(base + 'list')
const readDiff = (s?: Scheme) => s && s.kind !== 'CLIENT_BASELINE'
  ? api.get<Diff>(base + 'diff/' + s.id, long) : Promise.resolve<Diff>({})
async function select(scheme: Scheme) {
  current.value = undefined
  selectedIds.value = []
  notice.value = ''
  changesOnly.value = changed.value = false
  const [data, changes] = await Promise.all([api.get<Entries>(base + 'entries/' + scheme.id, long),readDiff(scheme)])
  entries.value = data
  diff.value = changes
  current.value = scheme
}
async function load(prefer = current.value?.id) {
  list.value = current.value = undefined
  const [items, fields, tree] = await Promise.all([readList(), api.get<Field[]>(base + 'fieldMeta'), api.get<Skill[]>(base + 'skillTree', long)])
  list.value = items
  meta.value = fields.filter(f => fieldRange(f.key))
  skills.value = tree
  const next = items.find(s => s.id === prefer) || live.value || items[0]
  if (next) await select(next)
}
function choose(value: number) {
  const scheme = list.value?.find(s => s.id === value)
  if (scheme) void run(() => select(scheme))
}
function init() {
  if (baseline.value || !list.value) return
  void run(async () => {
    const saved = await api.post<Scheme>(base + 'initBaseline', { sourceDir: '', force: false }, long)
    await load(saved.id)
    done()
  }, 'edit', t('使用现有技能数据创建只读基线？已有基线不会被覆盖。', 'Create a read-only baseline from current skill data without overwriting an existing one?'))
}
const canFill = computed(() => can('edit') && list.value?.length === 1 &&
  current.value?.kind === 'CLIENT_BASELINE' && current.value.locked === 1 && current.value.active === 0)
function fillBaseline() {
  const target = current.value
  if (!canFill.value || !target) return
  void run(async () => {
    if (!canFill.value || current.value?.id !== target.id) return
    const result = await api.post<{insertedLevels:number; extendedLevels:number; addedFields:number}>(
      base + 'fillBaseline', { schemeId:target.id }, long)
    if (![result?.insertedLevels, result?.extendedLevels, result?.addedFields].every(n => Number.isInteger(n) && n >= 0))
      throw new Error('Unconfirmed baseline fill')
    await load(target.id)
    notice.value = t('新增等级行 ','New level rows ') + result.insertedLevels +
      t('，补全已有等级行 ',' / Existing rows extended ') + result.extendedLevels +
      t('，新增字段 ',' / Fields added ') + result.addedFields
    done()
  }, 'edit', t('从已加载的原始技能补齐缺失的等级和字段？保留所有已有数值，不会发布到游戏。仅允许没有副本且未发布的唯一基线。',
    'Fill missing levels and fields from original skill data? Existing values stay unchanged. Nothing is published. Only an unpublished baseline with no copies is eligible.'))
}
function copy() {
  const source = copiedFrom.value
  const newName = copyName.value.trim()
  if (!source || !newName || !baseline.value) return
  void run(async () => {
    const created = await api.post<Scheme>(base + 'copy', { sourceId: source.id, newName }, long)
    copiedFrom.value = undefined
    copyName.value = ''
    await load(created.id)
    done()
  }, 'edit', t('复制为草稿？','Copy into a draft?') + ' ' + schemeLabel(source) + ' → ' + newName)
}

const reviewing = shallowRef<Review>()
const adjustment = ref<Adjustment>({ field:'',first:'1',last:'1',mode:'percent',value:'' })
const editingIds = ref<number[]>([])
const reviewPage = ref(1)
const validation = ref('')
const maximum = computed(() => editingIds.value.reduce((top, key) =>
  Object.keys(entries.value[key] || {}).reduce((n, lv) => Math.min(maxLevel,Math.max(n,Number(lv))), top), 0))
const fields = computed(() => {
  const keys = new Set<string>()
  for (const skillId of editingIds.value)
    for (const row of Object.values(entries.value[skillId] || {}))
      for (const k of Object.keys(row)) if (Number.isInteger(row[k])) keys.add(k)
  return meta.value.filter(m => keys.has(m.key))
})
const range = computed(() => {
  const { field,first,last } = adjustment.value
  if (field === 'bulletCount' && editingIds.value.some(key =>
    Object.entries(entries.value[key] || {}).some(([level,row]) =>
      Number(level) >= Number(first) && Number(level) <= Number(last) &&
      Number.isInteger(row.bulletCount) && hitCountFromBullets(key,row)))) return [1,15]
  return fieldRange(field)
})
const previewRows = computed(() => reviewing.value?.rows || [])
const displayedRows = computed(() => previewRows.value.slice((reviewPage.value-1)*20,reviewPage.value*20).map(row => ({ ...row, warning:riskLabel(row) })))
const affected = computed(() => new Set(previewRows.value.map(row => row.skillId)).size)
const riskCount = computed(() => previewRows.value.filter(risky).length)
function riskLabel(row: Change) {
  const flags = risks(row)
  return [
    flags.special && t('技能特例','Special rule'), flags.zero && t('清零','Zero'),
    flags.reversal && t('变号','Sign change'), flags.large && t('变幅 ≥ 50%','Change ≥ 50%')
  ].filter(Boolean).join(' / ')
}
function invalidate() {
  validation.value = ''
  reviewPage.value = 1
  if (reviewing.value?.mode === 'save') reviewing.value = { mode:'save', target:reviewing.value.target, rows:[] }
}
watch(adjustment, invalidate, { deep: true, flush:'sync' })
function edit(level?: number) {
  if (!current.value || !editable.value) return
  editingIds.value = level == null ? selectedIds.value.slice() : [id.value]
  if (!editingIds.value.length) return
  const available = fields.value.find(f => level == null || Number.isInteger(entries.value[id.value]?.[level]?.[f.key]))
  if (!available) return warn(t('所选等级没有可编辑的数值字段。','The selection has no numeric fields to edit.'))
  adjustment.value = { field:available.key, first:String(level ?? 1), last:String(level ?? maximum.value), mode:level == null ? 'percent' : 'set',value:'' }
  reviewing.value = { mode:'save',target:current.value, rows:[] }
}
function preview() {
  invalidate()
  const draft = reviewing.value
  const spec = adjustment.value
  if (!draft || draft.mode !== 'save' || !editable.value) return
  const plan = buildPlan(entries.value, editingIds.value, spec)
  if (!fields.value.some(f => f.key === spec.field) || Number(spec.last) > maximum.value || plan.error === 'invalid') {
    validation.value = t('填写整数并检查等级范围。最高等级为 ','Enter integers and check the level range. Highest level is ') + maximum.value
    return
  }
  if (plan.error === 'limit') {
    validation.value = t('超过 2,000 项，请缩小技能或等级范围。','Over 2,000 fields. Choose fewer skills or levels.')
    return
  }
  if (plan.error === 'range') {
    validation.value = '#' + plan.skillId + ' Lv.' + plan.level + ' → ' + plan.after + ' ' + t('超出允许范围，整批未保存。','is outside the range. Nothing was saved.')
    return
  }
  const note = t('缺少等级或字段，跳过 ','Missing levels or fields skipped ') + plan.skipped +
    t('，数值未变 ',' / Unchanged ') + plan.unchanged +
    (plan.missing.length ? t('，未覆盖技能 ',' / No coverage ') + plan.missing.map(n => '#' + n).join(', ') : '')
  reviewing.value = { ...draft, rows:plan.rows, note }
  if (!plan.rows.length) validation.value = t('没有可保存的变更。','There are no changes to save.')
}
function summary() {
  return t('涉及技能 ','Skills ') + affected.value + t('，数值变更 ',' / Changes ') + previewRows.value.length + t('，需复核 ',' / Review ') + riskCount.value
}
function save() {
  const review = reviewing.value
  if (!review || review.mode !== 'save' || !editable.value || current.value?.id !== review.target.id ||
      !review.rows.length || review.rows.length > limit) return
  const schemeId = review.target.id
  void run(async () => {
    const result = await api.post<{updated:number}>(base + 'batchUpdate', { schemeId, changes:review.rows }, long)
    reviewing.value = undefined
    if (result?.updated !== review.rows.length) throw new Error('Unconfirmed batch')
    await select(review.target)
    notice.value = schemeLabel(review.target) + t(' 已保存到草稿，未改变在线数值。',' saved as a draft. Live values are unchanged.')
    done()
  }, 'edit', t('仅保存到草稿 ','Save only to draft ') + schemeLabel(review.target) + '？ ' + summary())
}
async function compare(targetId: number): Promise<Extract<Review, { mode: 'release' }> | undefined> {
  const newest = await readList()
  const target = newest.find(s => s.id === targetId)
  const active = newest.find(s => s.active === 1)
  const original = newest.find(s => s.kind === 'CLIENT_BASELINE')
  if (!target || target.active === 1 || !original || [target,active].some(s => s && s.kind !== 'CLIENT_BASELINE' && s.baselineId !== original.id)) {
    warn(t('方案状态或基线已变化，请刷新。','The scheme or baseline changed. Refresh before reviewing.'))
    return
  }
  const [before, after] = await Promise.all([readDiff(active),readDiff(target)])
  const rows = releaseChanges(before,after,entries.value)
  if (!rows || rows.some(row => after[row.skillId]?.[row.level]?.[row.field] && !labels.value.has(row.field))) {
    warn(t('发现缺失或不支持的字段，请核对方案和基线。','Missing or unsupported fields. Check the scheme and baseline.'))
    return
  }
  return { mode:'release', target, live:active, rows, expectedDiff:after }
}
function reviewRelease() {
  const target = current.value
  if (!target || target.active === 1 || !can('publish')) return
  const activeView = viewGuard()
  void run(async () => {
    const result = await compare(target.id)
    if (!result || !activeView()) return
    invalidate()
    reviewing.value = result
  })
}
function publish() {
  const review = reviewing.value
  if (!review || review.mode !== 'release' || !review.rows.length || current.value?.id !== review.target.id) return
  const target = review.target
  const activeView = viewGuard()
  void run(async () => {
    // Recheck for immediate feedback. Always send the originally reviewed
    // target diff, so S9 can also reject a race under its activation lock.
    const latest = await compare(target.id)
    if (!activeView() || !can('publish')) return
    if (!latest || latest.live?.id !== review.live?.id || latest.target.name !== target.name ||
        latest.target.locked !== target.locked || JSON.stringify(latest.rows) !== JSON.stringify(review.rows)) {
      reviewing.value = undefined
      return warn(t('生效版本或目标方案已变化，请重新预览。','The live or target version changed. Preview again.'))
    }
    const result = await api.post<{diffSkills:number}>(base + 'activate', {
      schemeId:target.id, expectedActiveId:review.live?.id ?? 0, expectedDiff:review.expectedDiff
    }, long)
    reviewing.value = undefined
    if (!Number.isInteger(result?.diffSkills) || result.diffSkills < 0) throw new Error('Unconfirmed activation')
    await load(target.id)
    if (live.value?.id !== target.id) throw new Error('Active scheme changed')
    notice.value = schemeLabel(target) + t(' 已在全服生效。相对基线的覆盖技能数为 ',' is live. Skills overridden from baseline ') + result.diffSkills
    done()
  }, 'publish', releaseLabel(target) + ' ' + schemeLabel(target) + '? ' + summary() +
    t('。将替换当前方案并下发在线玩家。',' The change replaces the active version and is sent to online players.'))
}
onMounted(() => run(load))
</script>

<template>
  <ToolPane :title="t('技能方案','Skill schemes')" :busy="busy" :failed="failed">
    <template #actions>
      <span v-if="live" class="tool-note">{{ t('全服生效','Live') }} <b>{{ schemeLabel(live) }}</b></span>
      <el-button :disabled="busy" @click="run(load)">{{ t('刷新','Refresh') }}</el-button>
      <el-button v-if="can('edit') && list && !baseline" :disabled="busy" type="primary" @click="init">{{ t('初始化客户端基线','Initialize baseline') }}</el-button>
    </template>
    <div class="tool-row">
      <el-select :model-value="current?.id" :disabled="busy" :placeholder="t('选择方案','Select scheme')" style="width:min(100%,320px)" @change="choose">
        <el-option v-for="s in list" :key="s.id" :value="s.id" :label="schemeLabel(s) + ' · ' + status(s)" />
      </el-select>
      <template v-if="current">
        <el-tag :type="editable ? 'primary' : 'info'">{{ editable ? t('可编辑草稿','Editable draft') : t('只读','Read-only') }}</el-tag>
        <el-button v-if="canFill" :disabled="busy" @click="fillBaseline">{{ t('补齐缺失技能','Fill missing skills') }}</el-button>
        <el-button v-if="can('edit') && baseline" :disabled="busy" @click="copiedFrom=current; copyName=''">{{ t('复制为草稿','Copy as draft') }}</el-button>
        <el-button v-if="can('publish') && current.active !== 1" :disabled="busy" type="primary" plain @click="reviewRelease">
          {{ writable(current) ? t('预览发布差异','Review release') : t('预览回滚差异','Review rollback') }}
        </el-button>
      </template>
    </div>
    <el-alert v-if="notice" type="success" :title="notice" @close="notice=''" />
    <el-empty v-if="list && !list.length" :description="t('还没有技能方案，请先创建客户端基线。','Create the client baseline to begin.')" />
    <div v-if="current" class="tool-split skill-book">
      <div class="tool-box">
        <div class="spread"><b>{{ t('技能目录','Skills') }}</b><span class="tool-note">{{ visible.length }} {{ t('项匹配','matches') }}</span></div>
        <el-input v-model="search" :placeholder="t('编号、名称或描述','ID, name or description')" clearable />
        <el-select v-model="group" :placeholder="t('全部职业','All jobs')" clearable filterable>
          <el-option v-for="[key,label] in jobs" :key="key" :value="key" :label="t(label,key)" />
        </el-select>
        <el-select v-model="tier" clearable :placeholder="t('全部转职','All tiers')">
          <el-option v-for="n in tiers" :key="n" :value="n" :label="t('转职等级 ','Tier ') + n" />
        </el-select>
        <el-checkbox v-model="changed">{{ t('只看改动技能','Modified skills') }} ({{ Object.keys(diff).length }})</el-checkbox>
        <div v-if="editable" class="spread">
          <el-checkbox :disabled="busy || !pageChecks.length" :model-value="!!checkedHere && checkedHere===pageChecks.length"
            :indeterminate="!!checkedHere && checkedHere<pageChecks.length" @change="v => togglePage(Boolean(v))">{{ t('选择本页','This page') }}</el-checkbox>
          <el-button link :disabled="busy || !selectedIds.length" @click="selectedIds=[]">{{ t('清空','Clear') }} ({{ selectedIds.length }})</el-button>
        </div>
        <div class="index">
          <div v-for="s in windowRows" :key="s.id" class="index-row" :class="{ focused:s.id===id }">
            <el-checkbox v-if="editable" :model-value="selectedIds.includes(s.id)" :aria-label="t('勾选 ','Select ') + s.name"
              :disabled="busy || !entries[s.id]" @change="v => selectedIds = v ? [...selectedIds,s.id] : selectedIds.filter(k => k!==s.id)" />
            <button :aria-pressed="s.id===id" :disabled="busy" @click="id=s.id">
              <span>{{ s.name || '#' + s.id }} <i v-if="diff[s.id]" :title="t('相对基线有改动','Changed from baseline')">●</i></span>
              <small>{{ s.id }}</small>
            </button>
          </div>
          <p v-if="!windowRows.length" class="tool-note">{{ t('没有匹配项，请调整筛选条件。','No matches. Adjust your filters.') }}</p>
        </div>
        <el-pagination v-model:current-page="page" :disabled="busy" size="small" :total="visible.length" layout="prev,slot,next" :page-size="pageSize">
          <span>{{ page }} / {{ Math.max(1,Math.ceil(visible.length/pageSize)) }}</span>
        </el-pagination>
      </div>
      <div class="tool-stack">
        <div class="spread">
          <div v-if="selected" class="tool-row">
            <ToolIcon category="skill" :id="id" />
            <div><b>{{ selected.name }} #{{ id }}</b>
              <p class="tool-note">{{ t(selected.jobLabel,selected.jobGroup) }} · {{ t('转职等级 ','Tier ') }}{{ selected.tier }}</p>
            </div>
          </div>
          <el-button v-if="editable" type="primary" :disabled="busy || !selectedIds.length" @click="edit()">
            {{ t('批量调整','Batch edit') }} ({{ selectedIds.length }})
          </el-button>
        </div>
        <p v-if="selected?.desc" class="tool-note">{{ selected.desc }}</p>
        <div class="spread">
          <span class="tool-note">{{ t('高亮显示客户端基线值 → 当前方案值','Highlights show client baseline → selected scheme') }}</span>
          <el-checkbox v-model="changesOnly">{{ t('只看改动等级','Modified levels') }}</el-checkbox>
        </div>
        <el-table :data="levels" max-height="530" stripe class="numeric">
          <el-table-column prop="level" width="72" fixed :label="t('等级','Level')" />
          <el-table-column v-for="m in columns" :key="m.key" min-width="132" align="right" :label="labels.get(m.key)">
            <template #default="{row}">
              <strong v-if="row.changes?.[m.key]" class="delta">{{ row.changes[m.key][0] ?? '—' }} → {{ row.fields[m.key] ?? '—' }}</strong>
              <span v-else>{{ row.fields[m.key] ?? '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column v-if="editable" width="72" fixed="right">
            <template #default="{row}"><el-button link type="primary" :disabled="busy" @click="edit(row.level)">{{ t('编辑','Edit') }}</el-button></template>
          </el-table-column>
        </el-table>
        <p class="tool-note">{{ editable ? t('勾选目录中的技能可跨职业调整，切换筛选条件会保留勾选。保存草稿后需另行发布。','Checked skills persist across filters. Saved drafts require a separate release.')
          : t('基线、生效版本和历史版本只读。需要调整时，请复制为草稿。','The baseline, live and previous versions are read-only. Copy to a draft to make changes.') }}</p>
      </div>
    </div>
    <el-dialog v-if="copiedFrom" :model-value="true" :title="t('复制为草稿','Copy as draft')" width="min(95vw,460px)"
      :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy" @close="copiedFrom=undefined">
      <p>{{ t('复制来源','Source') }} {{ schemeLabel(copiedFrom) }}</p>
      <el-input v-model="copyName" :disabled="busy" maxlength="128" :placeholder="t('草稿名称','Draft name')" @keyup.enter="copy" />
      <el-alert v-if="failed" :title="failed" :closable="false" type="error" />
      <template #footer>
        <el-button :disabled="busy" @click="copiedFrom=undefined">{{ t('取消','Cancel') }}</el-button>
        <el-button :disabled="busy || !copyName.trim()" type="primary" @click="copy">{{ t('创建草稿','Create draft') }}</el-button>
      </template>
    </el-dialog>
    <el-dialog v-if="reviewing" :model-value="true" :title="reviewing.mode==='save' ? t('调整技能数值','Adjust skill values') : t('全服差异预览','Global changes')"
      width="min(96vw,900px)" top="4vh" :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy" @close="reviewing=undefined">
      <div class="review">
        <template v-if="reviewing.mode==='save'">
          <div class="spread">
            <b>{{ schemeLabel(reviewing.target) }}</b>
            <span>{{ t('已选技能 ','Selected skills ') }}{{ editingIds.length }}</span>
          </div>
          <div class="targets">
            <span v-for="key in editingIds" :key="key">{{ byId.get(key)?.name }} #{{ key }}</span>
          </div>
          <div class="inputs">
            <label>{{ t('起始等级','From') }}<el-input v-model="adjustment.first" :disabled="busy" inputmode="numeric" /></label>
            <label>{{ t('结束等级','To') }}<el-input v-model="adjustment.last" :disabled="busy" inputmode="numeric" /></label>
            <label>{{ t('字段','Field') }}
              <el-select v-model="adjustment.field" :disabled="busy">
                <el-option v-for="m in fields" :key="m.key" :label="labels.get(m.key)" :value="m.key" />
              </el-select>
            </label>
            <label>{{ t('调整方式','Operation') }}
              <el-select v-model="adjustment.mode" :disabled="busy">
                <el-option value="percent" :label="t('按百分比增减','Change by %')" />
                <el-option value="add" :label="t('加减数值','Add / subtract')" />
                <el-option value="set" :label="t('设为固定值','Set value')" />
              </el-select>
            </label>
            <label>{{ adjustment.mode==='percent' ? t('变幅 (%)','Change (%)') : t('调整值','Amount') }}
              <el-input v-model="adjustment.value" :disabled="busy" :placeholder="adjustment.mode==='set' ? '100' : '+10 / -10'" @keyup.enter="preview" />
            </label>
          </div>
          <div class="spread">
            <span v-if="range">{{ t('结果范围 ','Result range ') }}{{ range[0] }} ~ {{ range[1] }}
              {{ adjustment.mode==='percent' ? t('，按原值增减，结果四舍五入。',' / Rounded to the nearest integer.') : '' }}</span>
            <el-button :disabled="busy" @click="preview">{{ t('预览变更','Preview changes') }}</el-button>
          </div>
          <p v-if="reviewing.note">{{ reviewing.note }}</p>
          <el-alert v-if="validation" :title="validation" :closable="false" type="warning" />
        </template>
        <template v-else>
          <div class="spread">
            <b>{{ reviewing.live ? schemeLabel(reviewing.live) : t('客户端基线','Client baseline') }} → {{ schemeLabel(reviewing.target) }}</b>
            <el-tag type="warning">{{ t('作用于全服','Server-wide') }}</el-tag>
          </div>
          <p>{{ t('包含目标方案撤销的旧覆盖。发布后将锁定该版本，历史版本仍可回滚。','Includes previous overrides being removed. Publishing locks this version and retains previous versions for rollback.') }}</p>
          <el-alert v-if="!previewRows.length" :title="t('与全服当前数值相同，无需发布。','Same as the live values. No release needed.')" :closable="false" type="info" />
        </template>
        <template v-if="previewRows.length">
          <b class="summary" aria-live="polite">{{ summary() }}</b>
          <el-table :data="displayedRows" class="numeric" max-height="310" stripe>
            <el-table-column min-width="160" :label="t('技能','Skill')">
              <template #default="{ row }">{{ byId.get(row.skillId)?.name }} #{{ row.skillId }}</template>
            </el-table-column>
            <el-table-column prop="level" width="65" :label="t('等级','Level')" />
            <el-table-column min-width="116" :label="t('字段','Field')">
              <template #default="{ row }">{{ labels.get(row.field) ?? row.field }}</template>
            </el-table-column>
            <el-table-column prop="before" align="right" min-width="108" :label="t('调整前','Before')" />
            <el-table-column align="right" min-width="108" :label="t('调整后','After')">
              <template #default="{ row }"><b class="delta" :class="{ caution:row.warning }">{{ row.after }}</b></template>
            </el-table-column>
            <el-table-column min-width="145" :label="t('需复核','Review')">
              <template #default="{ row }"><span class="risk">{{ row.warning }}</span></template>
            </el-table-column>
          </el-table>
          <el-pagination v-if="previewRows.length>20" v-model:current-page="reviewPage" :total="previewRows.length" :page-size="20" layout="prev,pager,next" :pager-count="5" />
        </template>
        <el-alert v-if="previewRows.some(row => risks(row).special) || (reviewing.mode==='save' && ['x','y'].includes(adjustment.field))"
          type="warning" show-icon :closable="false"
          :title="t('X、Y 等特殊数值由技能逻辑解释，衍生效果和已生效的增益可能不会同步更新，请重新施放并在游戏中核对。','Skill logic interprets special values such as X and Y. Derived effects and active buffs may not update. Recast and verify in game.')" />
        <p v-else>{{ t('已生效的增益可能需要重新施放，请在游戏中验证。','Existing buffs may need to be recast. Verify in game.') }}</p>
        <el-alert v-if="failed" :title="failed" type="error" :closable="false" />
      </div>
      <template #footer>
        <el-button :disabled="busy" @click="reviewing=undefined">{{ t('取消','Cancel') }}</el-button>
        <el-button v-if="reviewing.mode==='save'" type="primary" :disabled="busy || !editable || !previewRows.length" @click="save">{{ t('保存草稿','Save draft') }}</el-button>
        <el-button v-else type="warning" :disabled="busy || !can('publish') || !previewRows.length" @click="publish">{{ releaseLabel(reviewing.target) }}</el-button>
      </template>
    </el-dialog>
  </ToolPane>
</template>

<style scoped>
.skill-book { --list: minmax(240px, 28%); align-items:start }
.skill-book .tool-box { gap:8px; background:var(--paper) }
.spread, .targets, .index-row, .index-row button { display:flex; align-items:center; gap:8px }
.spread { flex-wrap:wrap; justify-content:space-between }
.index { border-block:1px solid var(--line); min-width:0 }
.index-row { padding-inline:8px; border-inline-start:3px solid transparent }
.index-row + .index-row { border-top:1px solid var(--line) }
.index-row:hover { background:var(--soft) }
.index-row.focused { border-inline-start-color:var(--selection-edge); background:var(--selection-bg); color:var(--selection-text) }
.index-row button { flex:1; min-width:0; min-height:36px; justify-content:space-between; padding:4px 0; color:inherit; border:0; background:none; text-align:left; cursor:pointer; font:inherit }
.index-row button:focus-visible { outline:2px solid var(--accent); outline-offset:2px }
.index-row small { flex:none; color:var(--muted); font-variant-numeric:tabular-nums }
.index-row i, .risk { color:var(--selection-text); font-style:normal; font-weight:600 }
.numeric { font-variant-numeric:tabular-nums }
.delta { color:var(--selection-text); background:var(--selection-bg); padding:2px 5px; border-radius:3px }
.delta.caution { box-shadow:inset 0 -2px var(--selection-edge) }
.review { display:grid; gap:12px; grid-template-columns:minmax(0,1fr); max-height:calc(92dvh - 135px); overflow:auto; padding-inline:2px 8px; overflow-wrap:anywhere }
.review p { margin:0; color:var(--muted); line-height:1.55 }
.summary { border-left:3px solid var(--accent); padding:9px 12px; background:var(--soft); color:var(--ink) }
.targets { flex-wrap:wrap; max-height:75px; overflow:auto; color:var(--accent) }
.targets span { padding:3px 7px; background:var(--soft); border-radius:3px }
.inputs { display:grid; grid-template-columns:1fr 1fr 1.55fr 1.7fr 1.35fr; gap:9px }
.inputs label { display:grid; gap:5px; min-width:0; align-content:end }
@media (min-width:801px) {
  .skill-book.tool-split { grid-template-columns:var(--list) minmax(0,1fr) }
}
@media (max-width:800px) {
  .inputs { grid-template-columns:repeat(2,minmax(0,1fr)) }
  .inputs label:last-child { grid-column:1 / -1 }
  .index { max-height:210px; overflow:auto }
}
</style>
