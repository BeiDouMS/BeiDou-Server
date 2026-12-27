<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useWorld } from './world'

type Boss = { type: string; nameZh: string; bossMobId?: number; mapId?: number; mapName?: string; dropTargets?: { mobId: number; mapId: number }[] }
type Mode = 'SHARED' | 'INDEPENDENT' | 'MIXED'
type Rule = { mobId: number; mapId: number; mode: Mode; personalItems: number[]; sharedItems: number[] }
type Settings = { revision: string; global: Rule; globalConfigured: boolean; overrides: Rule[] }
const props = defineProps<{ bosses: Boss[] }>()
const { api, t, query, write, writing, can } = useWorld('expeditionboss')
const base = '/expeditionBoss/v1/'
const { result, load, failed, loading, errorMessage } = query(() => api.get<Settings>(base + 'getDropRules'))
const ready = computed(() => !!result.value?.revision && !failed.value && !loading.value && !writing.value)
const modes = computed<Record<Mode, string>>(() => ({
  SHARED: t('共享', 'Shared'), INDEPENDENT: t('独立', 'Independent'), MIXED: t('混合', 'Mixed')
}))
const defaults: Rule = { mobId: 0, mapId: 0, mode: 'SHARED', personalItems: [], sharedItems: [] }
const presets = computed(() => {
  const scopes = new Map<string, { key: string; name: string; mobId: number; mapId: number }>()
  for (const b of props.bosses) {
    const targets = b.dropTargets ?? (b.bossMobId ? [{ mobId: b.bossMobId, mapId: b.mapId || 0 }] : [])
    for (const { mobId, mapId } of targets) {
      const key = mobId + '@' + mapId
      const label = t(b.nameZh || b.type, b.type)
      const current = scopes.get(key)
      if (current) current.name += ' / ' + label
      else scopes.set(key, { key, name: label, mobId, mapId })
    }
  }
  return [...scopes.values()]
})
const search = ref('')
function scope(row: Pick<Rule, 'mobId' | 'mapId'>) {
  if (!row.mobId) return t('全局默认', 'Global default')
  const candidates = presets.value.filter(b => b.mobId === row.mobId)
  const boss = candidates.find(b => b.mapId === row.mapId) ?? candidates[0]
  return (boss?.name ?? t('首领', 'Boss')) + ' · ' + row.mobId
}
function mapLabel(map: number) {
  if (!map) return t('全部地图', 'All maps')
  const label = props.bosses.find(b => b.mapId === map)?.mapName
  return label ? t(label + ' · ', '') + map : String(map)
}
function describe(row: Rule) {
  const notes = []
  if (row.personalItems.length) notes.push(t('独立', 'Independent') + ' ' + row.personalItems.join(', '))
  if (row.sharedItems.length) notes.push(t('共享', 'Shared') + ' ' + row.sharedItems.join(', '))
  return notes.join(' · ')
}
function inherited(mob: number, map: number) {
  if (!mob || !result.value) return defaults
  const boss = map && result.value.overrides.find(r => r.mobId === mob && !r.mapId)
  return boss || result.value.global
}
const rows = computed(() => (result.value?.overrides ?? []).filter(r =>
  (scope(r) + ' ' + mapLabel(r.mapId)).toLowerCase().includes(search.value.toLowerCase().trim())))
const opened = ref(false)
const draft = reactive({
  creating: true, global: false, preset: '', mob: '', map: '', mode: 'SHARED' as Mode, personal: '', shared: ''
})
function edit(rule?: Rule) {
  if (!ready.value || !can('edit')) return
  const source = rule ?? result.value!.global
  Object.assign(draft, {
    creating: !rule, global: rule?.mobId === 0, preset: '', mob: String(rule?.mobId || ''),
    map: String(rule?.mapId || ''), mode: source.mode, personal: source.personalItems.join(', '),
    shared: source.sharedItems.join(', ')
  })
  opened.value = true
}
function choose(key: string) {
  const boss = presets.value.find(b => b.key === key)
  draft.mob = String(boss?.mobId || '')
  draft.map = String(boss?.mapId || '')
}
function parse(text: string) {
  return text.split(/[\s,，、]+/).filter(Boolean).map(value => /^(0|[1-9]\d{0,6})$/.test(value) ? Number(value) : NaN)
}
const mobId = computed(() => draft.global ? 0 : Number(draft.mob))
const mapId = computed(() => Number(draft.map || 0))
const personalItems = computed(() => draft.mode === 'MIXED' ? parse(draft.personal) : [])
const sharedItems = computed(() => draft.mode === 'MIXED' ? parse(draft.shared) : [])
const invalid = computed(() => {
  if (!draft.global && !/^[1-9]\d{0,6}$/.test(draft.mob)) return t('请输入有效的首领 ID', 'Enter a valid boss ID')
  if (draft.map && !/^[1-9]\d{0,8}$/.test(draft.map)) return t('请输入有效的地图 ID，或留空', 'Enter a valid map ID or leave empty')
  if (draft.creating && result.value?.overrides.some(r => r.mobId === mobId.value && r.mapId === mapId.value)) {
    return t('该范围已有规则，请在表格中编辑', 'A rule exists for this scope. Edit it in the table.')
  }
  const all = [...personalItems.value, ...sharedItems.value]
  if (all.some(Number.isNaN)) return t('物品 ID 只能填写 0 到 9999999 的整数', 'Use integer item IDs between 0 and 9999999')
  if (all.length > 30) return t('两类例外合计最多 30 项', 'Use at most 30 exceptions in total')
  if (new Set(all).size !== all.length) return t('物品 ID 重复或同时属于两类', 'An item ID occurs more than once')
  return ''
})
function fallbackLabel(mob: number, map: number) {
  const fallback = inherited(mob, map)
  return [mob ? scope(fallback) : t('内置默认', 'Built-in default'), modes.value[fallback.mode], describe(fallback)].filter(Boolean).join(' · ')
}
async function save() {
  if (!ready.value || !result.value || invalid.value) return
  const data = { revision: result.value.revision, mobId: mobId.value, mapId: mapId.value, mode: draft.mode,
    personalItems: personalItems.value, sharedItems: sharedItems.value }
  const message = [scope(data), data.mobId && mapLabel(data.mapId), modes.value[data.mode], describe(data),
    t('下次击杀生效', 'Applies on the next kill')].filter(Boolean).join(' · ')
  if (await write('edit', message, () => api.post(base + 'setDropRule', data), load)) opened.value = false
}
function reset(row: Rule) {
  if (!ready.value || !result.value) return
  const { mobId, mapId } = row
  const data = { revision: result.value.revision, mobId, mapId }
  const message = [scope(row), mobId && mapLabel(mapId), t('恢复为', 'Revert to'), fallbackLabel(mobId, mapId)].filter(Boolean).join(' · ')
  void write('remove', message, () => api.post(base + 'resetDropRule', data), load)
}
onMounted(load)
</script>

<template>
  <div v-loading="loading">
    <div class="world-bar">
      <strong>{{ t('首领掉落分配', 'Boss drop allocation') }}</strong>
      <el-button :disabled="writing || loading" @click="load">{{ t('刷新', 'Refresh') }}</el-button>
      <el-button v-if="can('edit')" type="primary" :disabled="!ready" @click="edit()">{{ t('新增首领规则', 'Add boss rule') }}</el-button>
    </div>
    <el-alert v-if="failed" :closable="false" type="error" :title="errorMessage || t('读取失败，请刷新', 'Unable to load. Refresh to retry.')" />
    <template v-else-if="result">
      <div class="default-rule">
        <b>{{ t('全局默认', 'Global default') }}</b>
        <el-tag effect="plain" disable-transitions>{{ modes[result.global.mode] }}</el-tag>
        <span class="detail">{{ describe(result.global) || t('所有未单独配置的首领', 'All bosses without an override') }}</span>
        <el-button v-if="can('edit')" link type="primary" :disabled="!ready" @click="edit(result.global)">{{ t('修改全局', 'Edit default') }}</el-button>
        <el-button v-if="result.globalConfigured && can('remove')" link :disabled="!ready" @click="reset(result.global)">{{ t('恢复默认共享', 'Restore shared') }}</el-button>
      </div>
      <p class="world-hint">
        {{ t('共享只结算一份。独立按合格参战角色分别抽取，个人金币不平分。个人掉落的总产出会随合格人数增加。混合默认装备与金币共享，其余物品独立。', 'Shared rolls once. Independent rolls per eligible participant, with no party split on personal mesos. Total personal rewards scale with eligible players. Mixed shares equipment and mesos by default.') }}<br>
        {{ t('地图专属规则优先，其次是首领全部地图，最后使用全局默认。只调整分配方式，沿用原掉落表和概率。', 'Map rules take priority over boss rules, then the global default. Drop tables and rates are unchanged.') }}<br>
        {{ t('蝙蝠怪、皮埃尔和血腥女王的战后宝箱沿用击杀时的本体规则。难度共用首领和地图 ID 时，分配规则也共用。', 'Balrog, Pierre and Bloody Queen reward chests follow the rule at the boss kill. Difficulties with the same boss and map IDs share one rule.') }}
      </p>
      <div class="world-bar">
        <strong>{{ t('单独配置', 'Overrides') }} · {{ result.overrides.length }}</strong>
        <el-input v-model="search" clearable :placeholder="t('首领或地图', 'Boss or map')" />
      </div>
      <el-table :data="rows" border stripe size="small" :empty-text="search ? t('没有匹配项', 'No results') : t('当前所有首领沿用全局默认', 'All bosses use the global default')">
        <el-table-column :label="t('首领', 'Boss')" min-width="176">
          <template #default="{ row }">{{ scope(row as Rule) }}</template>
        </el-table-column>
        <el-table-column :label="t('地图', 'Map')" min-width="148">
          <template #default="{ row }">{{ mapLabel(row.mapId) }}</template>
        </el-table-column>
        <el-table-column :label="t('分配', 'Mode')" min-width="112">
          <template #default="{ row }"><el-tag size="small" effect="plain" disable-transitions>{{ modes[(row as Rule).mode] }}</el-tag></template>
        </el-table-column>
        <el-table-column :label="t('例外物品 ID', 'Item exceptions')" min-width="192">
          <template #default="{ row }">{{ describe(row as Rule) || '—' }}</template>
        </el-table-column>
        <el-table-column :label="t('继承来源', 'Inherited from')" min-width="180">
          <template #default="{ row }">{{ fallbackLabel(row.mobId, row.mapId) }}</template>
        </el-table-column>
        <el-table-column v-if="can('edit') || can('remove')" :label="t('操作', 'Actions')" fixed="right" width="148">
          <template #default="{ row }">
            <el-button v-if="can('edit')" link type="primary" :disabled="!ready" @click="edit(row as Rule)">{{ t('编辑', 'Edit') }}</el-button>
            <el-button v-if="can('remove')" link type="danger" :disabled="!ready" @click="reset(row as Rule)">{{ t('恢复继承', 'Revert') }}</el-button>
          </template>
        </el-table-column>
      </el-table>
    </template>
    <el-dialog v-model="opened" :title="draft.global ? t('修改全局分配', 'Edit global drops') : t('首领掉落规则', 'Boss drop rule')"
      width="min(560px, 94vw)" top="5vh" :close-on-click-modal="false" :show-close="!writing" :close-on-press-escape="!writing">
      <el-form label-position="top" :disabled="writing" @submit.prevent>
        <template v-if="!draft.global">
          <el-form-item v-if="draft.creating && presets.length" :label="t('从远征选择', 'Use expedition')">
            <el-select v-model="draft.preset" filterable clearable :placeholder="t('选择首领或在下方手动填写', 'Select or enter IDs below')" @change="choose">
              <el-option v-for="b in presets" :key="b.key" :value="b.key" :label="[b.name, b.mobId, b.mapId].filter(Boolean).join(' · ')" />
            </el-select>
          </el-form-item>
          <div class="world-grid">
            <el-form-item :label="t('首领 ID', 'Boss ID')">
              <el-input v-model.trim="draft.mob" inputmode="numeric" :disabled="!draft.creating" :placeholder="t('怪物 ID', 'Mob ID')" @input="draft.preset = ''" />
            </el-form-item>
            <el-form-item :label="t('地图 ID', 'Map ID')">
              <el-input v-model.trim="draft.map" inputmode="numeric" :disabled="!draft.creating" :placeholder="t('留空表示全部地图', 'Blank for all maps')" @input="draft.preset = ''" />
            </el-form-item>
          </div>
        </template>
        <el-form-item :label="t('掉落分配', 'Allocation')">
          <el-radio-group v-model="draft.mode">
            <el-radio-button v-for="(label, value) in modes" :key="value" :value="value">{{ label }}</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <p v-if="draft.mode !== 'SHARED'" class="world-hint">{{ t('独立物品只对造成有效伤害且击杀时仍在场的合资格成员结算。', 'Personal loot requires eligible participants to have dealt damage and remain present at the kill.') }}</p>
        <template v-if="draft.mode === 'MIXED'">
          <p class="world-hint">{{ t('装备和金币共享，其他物品独立。例外可留空，逗号或空格分隔，0 表示金币，两栏合计最多 30 项。', 'Equipment and mesos are shared, other items are personal. Optional exceptions accept 30 IDs total, separated by commas or spaces. 0 means mesos.') }}</p>
          <el-form-item :label="t('指定独立', 'Always personal')">
            <el-input v-model="draft.personal" type="textarea" :rows="2" :placeholder="t('独立物品 ID', 'Personal item IDs')" />
          </el-form-item>
          <el-form-item :label="t('指定共享', 'Always shared')">
            <el-input v-model="draft.shared" type="textarea" :rows="2" :placeholder="t('共享物品 ID', 'Shared item IDs')" />
          </el-form-item>
        </template>
        <div v-if="invalid" class="warning" role="alert">{{ invalid }}</div>
        <div v-else class="world-hint">{{ t('移除此规则后使用', 'After removal') }} · {{ fallbackLabel(mobId, mapId) }}</div>
      </el-form>
      <template #footer>
        <el-button :disabled="writing" @click="opened = false">{{ t('取消', 'Cancel') }}</el-button>
        <el-button type="primary" :disabled="!ready || !!invalid" :loading="writing" @click="save">{{ t('保存规则', 'Save rule') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.default-rule { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 12px; border: 1px solid var(--el-border-color-lighter); border-radius: 6px; background: var(--el-fill-color-lighter); padding: 12px 14px; margin-bottom: 12px; }
.detail { flex: 1 1 180px; color: var(--el-text-color-regular); font-size: 13px; line-height: 1.6; }
.warning { color: var(--el-color-danger); }
</style>
