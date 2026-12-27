<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { i18n, translate } from '@maple/locales'
import { useWorld, type Option, type Row } from './world'

type Log = 'getKillList' | 'getKillLog' | 'getUsage' | 'getStats' | 'getEvents' | 'getOps'
const props = defineProps<{ mode: Log; types: Option[] }>()
const wild = props.mode === 'getKillList'
const usage = props.mode === 'getUsage'
const stats = props.mode === 'getStats'
const kills = wild || props.mode === 'getKillLog'
const base = wild ? '/wildBoss/v1/' : '/expeditionBoss/v1/'
const { t, api, can, query, write, writing } = useWorld(wild ? 'wildboss' : 'expeditionboss')
const limit = 30
const filters = ref<Record<string, number | string | undefined>>({})
const range = ref<string[]>()
// The expedition API includes the final millisecond of the selected second.
// Seed the calendar only, so manually entered times remain exact.
const defaultTime: [Date, Date] | undefined = props.mode === 'getKillLog'
  ? [new Date(2000, 0, 1), new Date(2000, 0, 1, 23, 59, 59)]
  : undefined
const weekly = ref(false)
const groupBy = ref('type')
const mvp = ref<boolean>()
const offset = ref(0)
const applied = ref<Row>({})
const endpoint = base + props.mode
const { result, load, loading, failed, errorMessage } = query(() => stats
  ? api.get<Row[]>(endpoint, { params: applied.value })
  : api.post<Row[]>(endpoint, { ...applied.value, offset: offset.value, limit }))
// The request layer throws translated errors. Keep the sign-in hint after its toast disappears.
const errorTitle = computed(() => i18n.global.availableLocales.some(
  locale => i18n.global.getLocaleMessage(locale).expired === errorMessage.value
) ? translate('expired') : t('查询失败，请重试', 'Query failed. Retry.'))
function search(clear = false) {
  if (clear) {
    filters.value = {}
    range.value = undefined
    weekly.value = false
    mvp.value = undefined
    groupBy.value = 'type'
  }
  const params: Row = Object.fromEntries(Object.entries(filters.value).filter(([, v]) => v !== '' && v != null))
  if (stats) params.groupBy = groupBy.value
  if (usage) params.weekly = weekly.value
  if (wild && typeof mvp.value === 'boolean') params.mvp = mvp.value
  if (range.value?.length === 2) [params.from, params.to] = range.value
  applied.value = params
  page(0)
}
function page(start: number) {
  offset.value = start
  void load()
}
onMounted(() => search())
const titles = computed<Record<string, string>>(() => ({
  characterId: t('角色 ID', 'Character ID'), cid: t('角色 ID', 'Character ID'), characterName: t('角色名', 'Character'),
  name: t('角色名', 'Character'), bossType: t('远征类型', 'Expedition'), weekly: t('周期', 'Period'),
  used: t('已用次数', 'Used'), limit: t('上限', 'Limit'), key: t('分组','Group'), count: t('击杀数','Kills'),
  avgDurationMs: t('平均耗时','Average time'), minDurationMs: t('最快耗时','Best time'),
  maxDurationMs: t('最慢耗时','Slowest time'), avgParticipants: t('平均人数','Average players'),
  worldId: t('大区', 'World'), channelId: t('频道','Channel'), expeditionType: t('远征类型','Expedition'),
  defKey: t('首领','Boss'), bossName: t('首领名','Boss'), mobId: t('怪物 ID','Mob ID'), bossMobId: t('怪物 ID','Mob ID'),
  leaderCid: t('队长 ID','Leader ID'), leaderName: t('队长','Leader'), killerCid: t('击杀者 ID','Killer ID'),
  killerName: t('击杀者','Killer'), partyId: t('队伍 ID','Party ID'), mvpCid: 'MVP ID', mvpName: 'MVP',
  mvpDamage: t('MVP 伤害','MVP damage'), totalDamage: t('总伤害','Total damage'), startAt: t('开始时间','Started'),
  killAt: t('击杀时间','Killed'), killedAt: t('击杀时间','Killed'), respawnAt: t('刷新时间','Respawn'),
  durationMs: t('耗时','Duration'), participantCount: t('伤害记录人数','Damage dealers'), partyMemberCount: t('击杀时在场','Present at kill'),
  operator: t('操作人','Operator'), opType: t('操作','Action'), targetCid: t('目标角色 ID','Target ID'),
  opAt: t('操作时间','Time'), eventAt: t('时间','Time'), eventType: t('事件','Event'), detail: t('详情','Details')
}))
const eventTypes = computed<Record<string, string>>(() => ({
  JOIN: t('加入','Join'), ENTER: t('进入','Enter'), EXIT: t('退出','Exit'), KILL: t('击杀','Kill'),
  TIMEOUT: t('超时','Timeout'), FAIL: t('失败','Fail')
}))
const opTypes = computed<Record<string, string>>(() => ({
  SET_LIMIT: t('修改上限','Change limit'), RESET_USAGE: t('重置次数','Reset usage'), ADD_USAGE: t('增加次数','Add usage'),
  SET_DROP: t('设置掉落分配','Set drop rule'), RESET_DROP: t('恢复掉落继承','Reset drop rule')
}))
const keys = {
  getKillList: 'defKey worldId channelId killerCid killerName partyId',
  getUsage: 'bossType cid name', getEvents: 'expeditionType eventType characterId characterName',
  getKillLog: 'expeditionType bossName worldId channelId leaderCid leaderName killerCid killerName mvpCid',
  getOps: 'operator expeditionType', getStats: ''
}[props.mode].split(' ').filter(Boolean)
const columns = {
  getKillList: 'defKey killedAt worldId channelId killerName killerCid mobId partyId respawnAt',
  getUsage: 'characterId characterName bossType weekly used limit',
  getEvents: 'eventAt expeditionType characterName characterId eventType detail worldId channelId',
  getKillLog: 'expeditionType bossName killAt durationMs worldId channelId startAt leaderName leaderCid killerName killerCid mvpName mvpCid mvpDamage totalDamage participantCount partyMemberCount bossMobId',
  getOps: 'opAt operator opType expeditionType targetCid detail',
  getStats: 'key count avgDurationMs minDurationMs maxDurationMs avgParticipants'
}[props.mode].split(' ')
function choice(key: string) {
  if (key === 'eventType') return Object.entries(eventTypes.value).map(([value,label]) => ({ value,label }))
  if (['bossType','expeditionType','defKey'].includes(key)) return props.types
}
function display(key: string, value: unknown) {
  if (key === 'limit' && !value) return t('不限','Unlimited')
  if (value == null) return '—'
  if (key === 'weekly') return value ? t('本周','Weekly') : t('今日','Daily')
  if (key === 'opType') return opTypes.value[String(value)] ?? value
  if (key.endsWith('Ms')) {
    const n = Math.max(0, Math.floor(Number(value)))
    const hms = [Math.floor(n/3600000), Math.floor(n/60000)%60, Math.floor(n/1000)%60]
    return hms.map(v => String(v).padStart(2, '0')).join(':') + '.' + String(n%1000).padStart(3,'0')
  }
  if (key.endsWith('At')) return typeof value === 'number' ? new Date(value).toLocaleString() : String(value).replace('T',' ')
  return choice(key)?.find(o => o.value === value)?.label ?? String(value)
}
function participants(row: Row): Row[] {
  try {
    const data = wild ? row.participants : JSON.parse(String(row.damageDetail ?? '[]'))
    return Array.isArray(data) ? data.filter(item => item && typeof item === 'object') : []
  } catch { return [] }
}
function resetUsage(row: Row) {
  const { characterId: cid, bossType, weekly } = row
  if (!usage || !Number.isSafeInteger(cid) || Number(cid) <= 0 || typeof bossType !== 'string' || !bossType.trim() || typeof weekly !== 'boolean') return
  const description = [t('重置已用次数','Reset usage'), row.characterName, '#' + cid, bossType, display('weekly', weekly)].join(' · ')
  void write('remove', description, () => api.post(base + 'resetUsage', { cid, bossType, weekly }), load)
}
</script>

<template>
  <div class="world-bar">
    <template v-for="k in keys" :key="k">
      <el-select v-if="choice(k)" v-model="filters[k]" :placeholder="titles[k]" :aria-label="titles[k]" filterable clearable>
        <el-option v-for="o in choice(k)" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
      <el-input-number v-else-if="/(?:Id|Cid|cid)$/.test(k)" :model-value="filters[k] as number | undefined"
        :min="k === 'worldId' ? 0 : 1" :max="k === 'partyId' ? Number.MAX_SAFE_INTEGER : 2147483647" :precision="0"
        :controls="false" :placeholder="titles[k]" :aria-label="titles[k]" @update:model-value="filters[k] = $event" />
      <el-input v-else v-model.trim="filters[k]" clearable maxlength="80" :placeholder="titles[k]" @keyup.enter="search()" />
    </template>
    <el-switch v-if="usage" v-model="weekly" :inactive-text="t('今日','Daily')" :active-text="t('本周','Weekly')" />
    <el-select v-if="wild" v-model="mvp" clearable :placeholder="t('全部参与者','All members')">
      <el-option label="MVP" :value="true" /><el-option :label="t('非 MVP','Non-MVP')" :value="false" />
    </el-select>
    <el-select v-if="stats" v-model="groupBy" @change="search()">
      <el-option value="type" :label="t('按远征类型','By expedition')" />
      <el-option value="boss" :label="t('按首领','By boss')" />
    </el-select>
    <el-date-picker v-if="!usage" v-model="range" type="datetimerange" :default-time="defaultTime" value-format="YYYY-MM-DD HH:mm:ss"
      :start-placeholder="t('起始时间','Start')" :end-placeholder="t('结束时间','End')" />
    <el-button type="primary" :disabled="!can('list') || writing" :loading="loading" @click="search()">{{ t('查询','Search') }}</el-button>
    <el-button :disabled="!can('list') || writing || loading" @click="search(true)">{{ t('重置','Reset') }}</el-button>
  </div>
  <el-alert v-if="!can('list')" type="warning" :closable="false"
    :title="t('当前账号没有查询权限', 'This account cannot view these records.')" />
  <el-alert v-else-if="failed" type="error" :closable="false" :title="errorTitle" />
  <el-table v-else v-loading="loading" :class="{ 'kill-table': kills }" size="small" border stripe :data="loading ? [] : result ?? []"
    :empty-text="loading ? translate('loading') : props.mode === 'getKillLog'
      ? t('本服暂无符合条件的远征通关记录', 'No completed expeditions match these filters on this server.')
      : undefined">
    <el-table-column v-if="kills" type="expand">
      <template #default="{ row }">
        <div class="participants">
          <b>{{ t('参与者与伤害','Participants and damage') }}</b>
          <small v-if="!wild">{{ t('在场人数按击杀时同一副本内的远征成员统计。早期记录可能包含已离场的在线成员。', 'Attendance counts expedition members in the instance at the kill. Older records may include online members who had left.') }}</small>
          <span v-if="!participants(row).length">—</span>
          <div v-for="(member, i) in participants(row)" :key="i">
            {{ member.name }} #{{ member.cid }} · {{ Number(member.damage ?? 0).toLocaleString() }}
            <span v-if="member.ratio != null"> ({{ member.ratio }}%)</span>
            <el-tag v-if="member.mvp || member.isMvp" size="small">MVP</el-tag>
            <span v-if="wild && member.inParty"> · {{ t('队内','Party') }}</span>
            <span v-else-if="!wild && typeof member.inParty === 'boolean'">
              · {{ member.inParty ? t('击杀时在场','Present at kill') : t('击杀时不在场','Absent at kill') }}
            </span>
          </div>
        </div>
      </template>
    </el-table-column>
    <el-table-column v-for="k in columns" :key="k" :min-width="k.endsWith('At') ? 190 : ['defKey','expeditionType','bossType','detail'].includes(k) ? 210 : 125" :label="titles[k]" show-overflow-tooltip>
      <template #default="{ row }">{{ display(k, row[k]) }}</template>
    </el-table-column>
    <el-table-column v-if="usage && can('remove')" fixed="right" width="116" :label="t('操作','Actions')">
      <template #default="{ row }">
        <el-button link type="danger" :disabled="writing || loading || failed" @click="resetUsage(row)">{{ t('重置次数','Reset usage') }}</el-button>
      </template>
    </el-table-column>
  </el-table>
  <div v-if="can('list') && !stats && !failed" class="world-bar pager">
    <el-button :disabled="loading || writing || !offset" @click="page(offset-limit)">{{ t('上一页','Previous') }}</el-button>
    <span>{{ offset / limit + 1 }}</span>
    <el-button :disabled="loading || writing || failed || result?.length !== limit" @click="page(offset+limit)">{{ t('下一页','Next') }}</el-button>
  </div>
</template>

<style scoped>
.kill-table { container-type: inline-size; }
.participants {
  position: sticky;
  left: 0;
  box-sizing: border-box;
  width: fit-content;
  max-width: calc(100cqw - 40px);
  padding: 4px 16px;
  display: grid;
  gap: 6px;
  overflow-wrap: anywhere;
}
.participants small { color: var(--el-text-color-secondary); font-size: 12px; }
.pager { margin-top: 12px; }
</style>
