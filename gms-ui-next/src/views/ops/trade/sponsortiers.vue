<script setup lang="ts">
import { computed, ref } from 'vue'
import { integer, rows, useRead, useTrade } from './trade'
import TradeIcon from './TradeIcon.vue'
defineOptions({ name: 'TradeSponsorTiers' })

type Tier = { id?: number; name: string; amount: number; enabled: number; sortOrder: number }
type Reward = { id?: number; configId: number; type: string; itemId: number; itemName?: string; qty: number;
  statMode: string; statsJson?: string | null; pickMode?: string | null }
type Skill = { id?: number; rewardId: number; skillId: number; skillLevel: number; defaultKey: number; sortOrder: number }
type Info = { exists: boolean; name: string; maxLevel: number }
type Stats = Record<string, number>
const base = '/sponsor/v1/'
const { t, api, can, busy, commit, invalid } = useTrade('sponsortiers')
const kinds = computed<Record<string, string>>(() => ({
  item: t('道具', 'Item'), nx: t('点券', 'NX'), maple: t('抵用券', 'Maple points'), meso: t('金币', 'Mesos'), skill_group: t('技能组', 'Skill group')
}))
const modes = computed<Record<string, string>>(() => ({ ONE: t('单选', 'Pick one'), MULTI: t('多选', 'Pick several'), ALL: t('全部', 'All') }))
const labels = computed(() => ({
  str: t('力量', 'STR'), dex: t('敏捷', 'DEX'), int: t('智力', 'INT'), luk: t('运气', 'LUK'), hp: 'HP', mp: 'MP',
  patk: t('物攻', 'Weapon ATK'), matk: t('魔攻', 'Magic ATK'), pdef: t('物防', 'Weapon DEF'), mdef: t('魔防', 'Magic DEF'),
  acc: t('命中', 'Accuracy'), avoid: t('回避', 'Avoidability'), hands: t('手技', 'Hands'), speed: t('速度', 'Speed'),
  jump: t('跳跃', 'Jump'), upgradeSlot: t('可升级', 'Upgrade slots')
}))
function normalize(source: Stats): Stats {
  return Object.fromEntries(Object.keys(labels.value).map(k => [k, source[k] ?? 0]))
}
// SponsorEquipStatUtil uses Jackson's default property names for getPAtk, getMDef, etc.
// Accept the old editor's aliases on input only. Never guess between conflicting values.
const aliases = new Map([['pAtk','patk'], ['mAtk','matk'], ['pDef','pdef'], ['mDef','mdef']])
function validStat(key: string, value: unknown) {
  return key === 'upgradeSlot' ? integer(value, 0, 127) : integer(value, -32768, 32767)
}
function readStats(values: unknown, fromTemplate = false): Stats | undefined {
  if (!values || typeof values !== 'object' || Array.isArray(values)) return
  const result: Stats = {}
  for (const [name, value] of Object.entries(values)) {
    const key = aliases.get(name) ?? name
    if (!Object.hasOwn(labels.value, key)) {
      if (fromTemplate) continue
      return
    }
    if (value == null) continue
    if (!validStat(key, value) || (Object.hasOwn(result, key) && result[key] !== value)) return
    result[key] = value
  }
  if (fromTemplate && !Object.keys(result).length) return
  return normalize(result)
}
function parse(json?: string | null): Stats | undefined {
  try {
    return readStats(JSON.parse(json || '{}'))
  } catch { return }
}
function preview(values?: Stats) {
  if (!values) return t('无法识别原属性', 'Unrecognized stats')
  return Object.entries(labels.value).filter(([k]) => values[k]).map(([k, v]) => v + (values[k] > 0 ? '+' : '') + values[k]).join('  ') || t('全为零', 'All zero')
}
const tier = ref<Tier>()
const group = ref<Reward>()
const tiers = useRead<Tier[]>()
const rewards = useRead<Reward[]>()
const skills = useRead<Skill[]>()
const names = ref<Record<number, Info>>({})
const read = computed(() => group.value ? skills : tier.value ? rewards : tiers)
const editing = ref(false)
const draft = ref<Tier>({ name: '', enabled: 0, amount: 188, sortOrder: 188 })
const reward = ref<Reward>({ type: 'item', configId: 0, itemId: 0, qty: 1, statMode: 'default' })
const skill = ref<Skill>({ rewardId: 0, skillId: 0, skillLevel: 0, defaultKey: 0, sortOrder: 0 })
const stats = ref<Stats>({})
const template = useRead<Stats>()
const lookup = useRead<Info>()
const wasGroup = ref(false)
const equipment = computed(() => reward.value.type === 'item' && integer(reward.value.itemId, 1, 1999999))
const isGroup = computed(() => reward.value.type === 'skill_group')
const heading = computed(() => group.value ? t('技能选项', 'Skill options') : tier.value ? t('档位奖励', 'Rewards') : t('赞助档位', 'Sponsor tiers'))
function list<T>(path: string, signal: AbortSignal) {
  return api.get<T[]>(base + path, { signal }).then(rows<T>)
}
function reload() {
  if (!can('list')) return
  const target = group.value?.id
  const parent = tier.value?.id
  if (target) {
    names.value = {}
    void skills.load(async signal => {
      const data = await list<Skill>('getSkillOptions/' + target, signal)
      for (const id of new Set(data.map(row => row.skillId))) {
        if (signal.aborted || !integer(id, 1)) break
        try {
          const info = await api.get<Info>(base + 'getSkillInfo/' + id, { signal })
          if (!signal.aborted) names.value[id] = info
        } catch { /* Keep the options usable if skill metadata is missing. */ }
      }
      return data
    })
  } else if (parent) void rewards.load(signal => list<Reward>('getRewards/' + parent, signal))
  else void tiers.load(signal => list<Tier>('getConfigList', signal))
}
function view(parent?: Tier, target?: Reward) {
  if ((parent && !integer(parent.id, 1)) || (target && !integer(target.id, 1))) return invalid()
  read.value.clear()
  tier.value = parent
  group.value = target
  reload()
}
function edit(row?: Tier | Reward | Skill) {
  if (row && !integer(row.id, 1)) return invalid()
  template.clear()
  lookup.clear()
  if (group.value?.id) {
    skill.value = { skillId: 0, skillLevel: 0, defaultKey: 0, sortOrder: 0, ...row, rewardId: group.value.id }
  } else if (tier.value?.id) {
    const src = row as Reward | undefined
    const values = parse(src?.statsJson)
    if (!values || (src && (!Object.hasOwn(kinds.value, src.type) || !['default', 'custom'].includes(src.statMode || 'default')))) {
      return invalid(t('此奖励格式无法安全编辑，请先核查原配置', 'Review the original reward format before editing.'))
    }
    wasGroup.value = src?.type === 'skill_group'
    stats.value = values
    reward.value = { type: 'item', itemId: 0, qty: 1, ...src, configId: tier.value.id,
      statMode: src?.statMode || 'default', pickMode: src?.pickMode || 'ALL' }
  } else {
    draft.value = { name: '', amount: 188, sortOrder: 188, enabled: 0, ...row as Tier | undefined }
  }
  editing.value = true
}
function loadTemplate() {
  const id = reward.value.itemId
  if (!equipment.value) return invalid()
  void template.load(async signal => {
    const result = await api.post<Stats>('/common/v1/getEquipmentInfoByItemId', { id }, { signal })
    const values = readStats(result, true)
    if (!values) throw new Error('Invalid equipment template')
    return values
  }, data => { stats.value = data })
}
function lookupSkill() {
  const id = skill.value.skillId
  if (!integer(id, 1)) return invalid()
  void lookup.load(signal => api.get<Info>(base + 'getSkillInfo/' + id, { signal }))
}
function save() {
  const finish = () => { editing.value = false; reload() }
  if (group.value) {
    const { id, rewardId, skillId, skillLevel, defaultKey, sortOrder } = skill.value
    if (!integer(skillId, 1) || ![skillLevel, defaultKey, sortOrder].every(n => integer(n))) return invalid()
    return commit('edit', t('保存技能', 'Save skill') + ' #' + skillId + ' · Lv. ' + (skillLevel || 'MAX') + ' → #' + rewardId,
      () => api.post(base + 'saveSkillOption', { id, rewardId, skillId, skillLevel, defaultKey, sortOrder }), finish)
  }
  if (tier.value) {
    const { id, configId, type, itemId, pickMode } = reward.value
    const custom = equipment.value && reward.value.statMode === 'custom'
    const qty = isGroup.value && pickMode === 'ONE' ? 1 : isGroup.value && pickMode === 'ALL' ? 0 : reward.value.qty
    if ((type === 'item' && !integer(itemId, 1)) || !integer(qty, isGroup.value && pickMode === 'ALL' ? 0 : 1) ||
        (isGroup.value && (!pickMode || !Object.hasOwn(modes.value, pickMode))) ||
        (custom && Object.entries(stats.value).some(([key,n]) => n != null && !validStat(key,n)))) return invalid()
    const body = { id, configId, type, qty, itemId: type === 'item' ? itemId : 0, pickMode: isGroup.value ? pickMode : null,
      statMode: custom ? 'custom' : 'default', statsJson: custom ? JSON.stringify(normalize(stats.value)) : null }
    const info = body.pickMode ? modes.value[body.pickMode] : body.itemId ? '#' + body.itemId : ''
    const warning = wasGroup.value && !isGroup.value ? t('。原技能选项将全部删除！', '. This deletes all previous skill options!') : ''
    return commit('edit', t('保存奖励', 'Save reward') + ' · ' + tier.value.name + ' · ' + kinds.value[type] + ' ' + info +
      (qty ? ' × ' + qty : '') + (custom ? ' · ' + preview(stats.value) : '') + warning,
      () => api.post(base + 'saveReward', body), finish)
  }
  const { id, amount, name, sortOrder, enabled } = draft.value
  if (!integer(amount, 1) || !integer(sortOrder)) return invalid()
  const title = name?.trim() || t('赞助满', 'Sponsor ') + amount
  return commit('edit', t('保存档位', 'Save tier') + ' · ' + title + ' · ' + amount,
    () => api.post(base + 'saveConfig', { id, name: title, amount, sortOrder, enabled }), finish)
}
function toggle(row: Tier) {
  if (!integer(row.id, 1)) return invalid()
  return commit('publish', (row.enabled ? t('停用档位', 'Disable tier') : t('启用档位', 'Enable tier')) + ' #' + row.id + ' ' + row.name,
    () => api.post(base + 'toggleEnabled/' + row.id, {}), reload)
}
function remove(id: number, name: string) {
  if (!integer(id, 1)) return invalid()
  const endpoint = group.value ? 'deleteSkillOption/' : tier.value ? 'deleteReward/' : 'deleteConfig/'
  const warning = group.value ? '' : tier.value ? t('同时删除其技能选项。', 'Related skill options will be deleted.') :
    t('永久删除档位、奖励、技能选项及领取和技能发放记录。', 'Permanently deletes rewards, skills, claim and skill grant records.')
  return commit('remove', t('删除', 'Delete') + ' #' + id + ' ' + name + ' · ' + warning, () => api.delete(base + endpoint + id), reload)
}
reload()
</script>

<template>
  <section class="page-panel trade-panel">
    <div class="trade-bar">
      <el-button v-if="tier" :disabled="busy" @click="view()">{{ t('返回档位','Back to tiers') }}</el-button>
      <el-button v-if="group" :disabled="busy" @click="view(tier)">{{ t('返回奖励','Back to rewards') }}</el-button>
      <h3>{{ heading }} {{ tier?.name }} {{ group ? '#' + group.id : '' }}</h3>
      <el-button :disabled="busy" :loading="read.loading.value" @click="reload">{{ t('刷新','Refresh') }}</el-button>
      <el-button v-if="can('edit')" type="primary" :disabled="busy || !read.data.value" @click="edit()">{{ t('新增','Add') }}</el-button>
    </div>
    <el-alert v-if="read.failed.value" type="error" :closable="false" :title="t('读取失败，请刷新','Load failed. Refresh to retry.')" />
    <el-table v-if="!tier" :data="tiers.data.value" v-loading="tiers.loading.value" border stripe>
      <el-table-column label="ID" prop="id" width="72" />
      <el-table-column :label="t('档位名称','Tier')" prop="name" min-width="158" />
      <el-table-column :label="t('达标金额','Threshold')" prop="amount" width="120" />
      <el-table-column :label="t('排序','Order')" prop="sortOrder" width="78" />
      <el-table-column :label="t('状态','Status')" width="98"><template #default="{row}">{{ row.enabled ? t('启用','Enabled') : t('停用','Disabled') }}</template></el-table-column>
      <el-table-column :label="t('操作','Actions')" min-width="240">
        <template #default="{row}">
          <el-button link type="primary" :disabled="busy" @click="view(row as Tier)">{{ t('奖励','Rewards') }}</el-button>
          <el-button v-if="can('edit')" link :disabled="busy" @click="edit(row as Tier)">{{ t('编辑','Edit') }}</el-button>
          <el-button v-if="can('publish')" link :disabled="busy" @click="toggle(row as Tier)">{{ row.enabled ? t('停用','Disable') : t('启用','Enable') }}</el-button>
          <el-button v-if="can('remove')" link type="danger" :disabled="busy" @click="remove(row.id,row.name)">{{ t('删除','Delete') }}</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-table v-else-if="!group" :data="rewards.data.value" v-loading="rewards.loading.value" border stripe>
      <el-table-column label="ID" prop="id" width="72" />
      <el-table-column :label="t('奖励类型','Type')" min-width="130"><template #default="{row}">{{ kinds[row.type] || row.type }}</template></el-table-column>
      <el-table-column :label="t('奖励内容','Details')" min-width="225">
        <template #default="{row}">
          <span v-if="row.type === 'item'" class="trade-name"><TradeIcon :id="row.itemId" />#{{ row.itemId }} {{ row.itemName }}</span>
          <span v-if="row.type === 'skill_group'">{{ modes[row.pickMode || 'ALL'] }}</span>
          <span v-if="row.qty"> × {{ row.qty }}</span>
          <div v-if="row.statMode === 'custom'" class="trade-sub">{{ preview(parse(row.statsJson)) }}</div>
        </template>
      </el-table-column>
      <el-table-column :label="t('操作','Actions')" min-width="220">
        <template #default="{row}">
          <el-button v-if="row.type === 'skill_group'" link type="primary" :disabled="busy" @click="view(tier,row as Reward)">{{ t('技能选项','Skills') }}</el-button>
          <el-button v-if="can('edit')" link :disabled="busy" @click="edit(row as Reward)">{{ t('编辑','Edit') }}</el-button>
          <el-button v-if="can('remove')" link type="danger" :disabled="busy" @click="remove(row.id,kinds[row.type])">{{ t('删除','Delete') }}</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-table v-else :data="skills.data.value" v-loading="skills.loading.value" border stripe>
      <el-table-column :label="t('技能','Skill')" min-width="205">
        <template #default="{row}"><span class="trade-name"><TradeIcon kind="skill" :id="row.skillId" />#{{ row.skillId }} {{ names[row.skillId]?.name || t('未知','Unknown') }}</span></template>
      </el-table-column>
      <el-table-column :label="t('等级','Level')" width="88"><template #default="{row}">{{ row.skillLevel || 'MAX' }}</template></el-table-column>
      <el-table-column :label="t('默认键位','Key')" width="108"><template #default="{row}">{{ row.defaultKey || t('自动','Auto') }}</template></el-table-column>
      <el-table-column :label="t('排序','Order')" prop="sortOrder" width="75" />
      <el-table-column v-if="can('edit') || can('remove')" :label="t('操作','Actions')" min-width="140">
        <template #default="{row}">
          <el-button v-if="can('edit')" link :disabled="busy" @click="edit(row as Skill)">{{ t('编辑','Edit') }}</el-button>
          <el-button v-if="can('remove')" link type="danger" :disabled="busy" @click="remove(row.id,'#' + row.skillId)">{{ t('删除','Delete') }}</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-dialog v-model="editing" :title="heading" class="trade-dialog" append-to-body :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy">
      <el-form label-position="top" class="trade-form" :disabled="busy">
        <template v-if="group">
          <el-form-item :label="t('技能 ID','Skill ID')"><el-input-number v-model="skill.skillId" :min="1" :controls="false" @change="lookup.clear" /></el-form-item>
          <el-form-item :label="t('技能信息','Skill info')">
            <el-button :loading="lookup.loading.value" @click="lookupSkill">{{ t('查询','Look up') }}</el-button>
            <span v-if="lookup.data.value">{{ lookup.data.value.exists ? lookup.data.value.name + ' · MAX ' + lookup.data.value.maxLevel : t('技能不存在','Unknown skill') }}</span>
            <span v-if="lookup.failed.value">{{ t('查询失败','Lookup failed') }}</span>
          </el-form-item>
          <el-form-item :label="t('技能等级（0 为满级）','Level (0 for max)')"><el-input-number v-model="skill.skillLevel" :min="0" /></el-form-item>
          <el-form-item :label="t('默认键位（0 为自动）','Key (0 for auto)')"><el-input-number v-model="skill.defaultKey" :min="0" /></el-form-item>
          <el-form-item :label="t('排序','Order')"><el-input-number v-model="skill.sortOrder" :min="0" /></el-form-item>
        </template>
        <template v-else-if="tier">
          <el-form-item :label="t('奖励类型','Type')"><el-select v-model="reward.type" @change="template.clear"><el-option v-for="(label,key) in kinds" :key="key" :label="label" :value="key" /></el-select></el-form-item>
          <el-form-item v-if="isGroup" :label="t('选择方式','Selection')"><el-select v-model="reward.pickMode"><el-option v-for="(label,key) in modes" :key="key" :label="label" :value="key" /></el-select></el-form-item>
          <el-form-item v-if="reward.type === 'item'" :label="t('道具 ID','Item ID')"><el-input-number v-model="reward.itemId" :min="1" :controls="false" @change="template.clear" /></el-form-item>
          <el-form-item v-if="!isGroup || reward.pickMode === 'MULTI'" :label="t('数量','Quantity')"><el-input-number v-model="reward.qty" :min="1" /></el-form-item>
          <el-form-item v-if="equipment" :label="t('装备属性','Equipment stats')"><el-radio-group v-model="reward.statMode" @change="template.clear">
            <el-radio value="default">{{ t('默认','Default') }}</el-radio><el-radio value="custom">{{ t('自定义','Custom') }}</el-radio>
          </el-radio-group></el-form-item>
          <template v-if="equipment && reward.statMode === 'custom'">
            <div class="full trade-bar">
              <el-button :loading="template.loading.value" @click="loadTemplate">{{ t('载入装备模板','Load base stats') }}</el-button>
              <span class="trade-sub">{{ t('绝对值，留空按零处理','Absolute values. Blanks count as zero.') }}</span>
              <span v-if="template.failed.value">{{ t('模板读取失败','Template unavailable') }}</span>
            </div>
            <el-form-item v-for="(label,key) in labels" :key="key" :label="label">
              <el-input-number v-model="stats[key]" :disabled="template.loading.value" :min="key === 'upgradeSlot' ? 0 : -32768" :max="key === 'upgradeSlot' ? 127 : 32767" />
            </el-form-item>
            <span class="full trade-sub">{{ preview(stats) }}</span>
          </template>
        </template>
        <template v-else>
          <el-form-item :label="t('档位名称','Tier name')"><el-input v-model="draft.name" :placeholder="t('留空自动命名','Auto if empty')" /></el-form-item>
          <el-form-item :label="t('达标金额','Threshold')"><el-input-number v-model="draft.amount" :min="1" /></el-form-item>
          <el-form-item :label="t('排序','Order')"><el-input-number v-model="draft.sortOrder" :min="0" /></el-form-item>
          <span class="full trade-sub">{{ t('新增档位默认停用，配置完奖励后可单独启用。','New tiers start disabled. Enable after configuring rewards.') }}</span>
        </template>
      </el-form>
      <template #footer>
        <el-button :disabled="busy" @click="editing=false">{{ t('取消','Cancel') }}</el-button>
        <el-button v-if="can('edit')" type="primary" :loading="busy" :disabled="template.loading.value" @click="save">{{ t('保存','Save') }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>
