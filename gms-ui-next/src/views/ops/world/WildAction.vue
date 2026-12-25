<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { duration, stamp, path, type Target, type Status, type Boss, type Matrix, type State } from './wild'
import { useWorld } from './world'

type Operation = 'spawnNow' | 'setEnabled' | 'delay' | 'setInterval'
const props = defineProps<{
  matrix: Matrix; bosses: Boss[]; names: Record<Status,string>
  batch?: Status; channelId?: number; disabled: boolean
}>()
const emit = defineEmits<{ close: [refresh: boolean] }>()
const { can, t, api, query, write, writing, isActive } = useWorld('wildboss')
const { worldId, channels } = props.matrix
const { result: states, load } = query(() => api.get<State[]>(path + 'getStateList'))
const choices = props.bosses.flatMap(boss => channels.flatMap(channelId => {
  const cell = boss.cells[channelId]
  if (!cell || (props.batch === 'DEAD' && cell.status !== 'DEAD') ||
      (props.batch === 'ALIVE' && cell.status !== 'ALIVE' && cell.status !== 'DEAD')) return []
  return [{ ...cell, channelId, name: boss.name, defKey: boss.defKey }]
}))
type Entry = typeof choices[number]
const checked = ref(choices.flatMap((entry, i) => entry.status === props.batch ? [i] : []))
const channel = ref(props.channelId ?? choices[0]?.channelId)
const active = computed(() => choices.find(c => c.channelId === channel.value))
const killer = computed(() => states.value?.find(s => s.worldId === worldId &&
  s.channelId === channel.value && s.defKey === active.value?.defKey)?.lastKillerCid)
const seconds = ref(600)
const actions = computed(() => ({
  spawnNow: t('立即复活','Respawn now'), delay: t('延迟刷新','Delay spawn'),
  setEnabled: active.value?.status === 'DISABLED' ? t('启用并刷新','Enable and spawn') : t('禁用并清除','Disable and remove'),
  setInterval: t('修改刷新间隔','Change interval')
}))
const title = computed(() => props.batch ? (props.batch === 'DEAD' ? t('批量复活','Batch respawn') :
  t('批量禁用线路','Disable channels')) : props.bosses[0]?.name)
const blocked = computed(() => writing.value || props.disabled || !Number.isInteger(worldId) || worldId < 0)
const timeInvalid = computed(() => !Number.isSafeInteger(seconds.value) || seconds.value < 1 || seconds.value > 2147483647)
const pick = (entry: Entry): Target => ({ channelId: entry.channelId, defKey: entry.defKey })
function describe(entry: Entry) { return entry.name + ' · W' + worldId + ' / CH' + entry.channelId }
onMounted(() => { if (!props.batch) void load() })

// A batch without targets means "all" on the legacy endpoint. Never submit
// an empty list. Re-check world, status and channel after the confirmation.
async function check(entries: Entry[], permission: 'edit' | 'publish') {
  if (!entries.length || props.disabled || !can(permission) || !isActive()) return false
  const latest = await api.get<Matrix>(path + 'getMatrix', { params: { worldId } })
  const rows = new Map(latest.rows.map(row => [row.defKey, row]))
  if (latest.worldId !== worldId || entries.some(c => !c.defKey || !Number.isInteger(c.channelId) || !latest.channels.includes(c.channelId) ||
    rows.get(c.defKey)?.cells[c.channelId]?.status !== c.status)) {
    ElMessage.warning(t('频道状态已变化，请重新选择。','Channel status changed. Select targets again.'))
    emit('close', true)
    return false
  }
  return isActive() && can(permission)
}
async function single(op: Operation) {
  const entry = active.value
  const scheduled = op === 'delay' || op === 'setInterval'
  if (!entry || blocked.value || (scheduled && timeInvalid.value)) return
  const permission = op === 'setInterval' ? 'edit' : 'publish'
  if (op === 'spawnNow' && entry.status !== 'DEAD') return
  if (op === 'delay' && entry.status === 'DISABLED') return
  const body = { worldId, ...pick(entry), ...(scheduled ? { seconds: seconds.value } : {}),
    ...(op === 'setEnabled' ? { enabled: entry.status === 'DISABLED' } : {}) }
  const description = [actions.value[op], describe(entry)]
  if (scheduled) description.push(duration(seconds.value))
  if (op === 'setInterval') description.push(t('影响该首领所有大区和频道，重启还原','Affects this boss in all worlds and channels until restart'))
  if (op === 'delay') description.push(t('现有怪物会被清除','Removes the current monster'))
  await write(permission, description.join(' · '), async () => {
    if (!await check([entry], permission)) return false
    return api.post(path + op, body)
  }, () => emit('close', true))
}
async function batchApply() {
  if (blocked.value || !props.batch) return
  const entries = [...new Set(checked.value)].map(i => choices[i])
  if (!entries.length || entries.some(c => !c || (props.batch === 'DEAD' ? c.status !== 'DEAD' :
    c.status !== 'ALIVE' && c.status !== 'DEAD'))) return
  const respawn = props.batch === 'DEAD'
  const permission = 'publish'
  const targets = entries.map(pick)
  const message = [title.value, 'W' + worldId, t('目标数量','Targets') + ' ' + targets.length,
    respawn ? t('仅处理选中的死亡线路','Selected dead channels only') : t('清除怪物并取消刷新，逐条执行','Remove monsters and cancel respawns one channel at a time')].join(' · ')
  await write(permission, message, async () => {
    if (!await check(entries, permission)) return false
    let done = 0
    try {
      if (respawn) {
        done = await api.post<number>(path + 'batchSpawn', { worldId, targets, deadOnly: true })
      } else {
        for (const target of targets) {
          if (!isActive() || !can('publish')) break
          const ok = await api.post<boolean>(path + 'setEnabled', { worldId, ...target, enabled: false })
          if (!ok) break
          done++
        }
      }
      if (done !== targets.length) throw new Error('Incomplete')
      return done
    } catch (error) {
      ElMessage.warning(t('未全部确认，请核对状态。已确认 ', 'Check channel status. Confirmed ') + done + ' / ' + targets.length)
      emit('close', true)
      throw error
    }
  }, () => emit('close', true))
}
</script>

<template>
  <el-dialog :model-value="true" :title="title + ' · W' + worldId" width="min(640px,94vw)" :show-close="!writing"
    :close-on-press-escape="!writing" :close-on-click-modal="false" append-to-body @close="emit('close', false)">
    <div class="world-ops">
      <template v-if="batch">
        <p v-if="batch === 'ALIVE'" class="world-hint">{{ t('默认选中存活线路。勾选死亡线路也会取消其下一次刷新。',
          'Live channels are selected by default. Selecting a dead channel cancels its next respawn as well.') }}</p>
        <div class="world-bar">
          <el-button :disabled="writing" @click="checked = choices.map((_,i) => i)">{{ t('全选','Select all') }}</el-button>
          <el-button :disabled="writing" @click="checked = []">{{ t('清空选择','Clear selection') }}</el-button>
          {{ checked.length }} / {{ choices.length }}
        </div>
        <el-scrollbar max-height="45vh">
          <el-checkbox-group v-model="checked" :disabled="writing" class="targets">
            <el-checkbox v-for="(entry,i) in choices" :key="i" :value="i">{{ describe(entry) }} · {{ names[entry.status] }}</el-checkbox>
          </el-checkbox-group>
          <el-empty v-if="!choices.length" :description="t('没有匹配的目标','No matching targets')" />
        </el-scrollbar>
      </template>
      <template v-else-if="active">
        <div class="world-bar">
          <el-select v-model="channel" :disabled="writing" :aria-label="t('频道','Channel')">
            <el-option v-for="entry in choices" :key="entry.channelId" :value="entry.channelId" :label="'CH' + entry.channelId + ' · ' + names[entry.status]" />
          </el-select>
          <el-button v-if="can('publish') && active.status === 'DEAD'" :disabled="blocked" type="primary" @click="single('spawnNow')">{{ actions.spawnNow }}</el-button>
          <el-button v-if="can('publish')" :disabled="blocked" plain :type="active.status === 'DISABLED' ? 'primary' : 'danger'" @click="single('setEnabled')">{{ actions.setEnabled }}</el-button>
        </div>
        <div class="world-data">
          <b>{{ active.defKey }} · OID {{ active.mobObjectId }}</b>
          <span>HP {{ active.hp }} / {{ active.maxHp }}</span>
          <span>{{ t('上次击杀','Last kill') }} {{ stamp(active.lastKillAt) }} {{ active.lastKillerName }} {{ killer ? '#' + killer : '' }}</span>
          <span>{{ t('下次刷新','Next spawn') }} {{ stamp(active.nextSpawnAt) }}</span>
        </div>
        <div v-if="can('edit') || can('publish')" class="world-bar">
          <el-input-number v-model="seconds" :min="1" :max="2147483647" :precision="0" :disabled="writing" :aria-label="t('秒','Seconds')" />
          <span v-if="!timeInvalid">s · {{ duration(seconds) }}</span>
          <el-button v-if="can('publish') && active.status !== 'DISABLED'" :disabled="blocked || timeInvalid" @click="single('delay')">{{ actions.delay }}</el-button>
          <el-button v-if="can('edit')" :disabled="blocked || timeInvalid" @click="single('setInterval')">{{ actions.setInterval }}</el-button>
        </div>
      </template>
      <el-empty v-else :description="t('没有可用频道','No available channels')" />
    </div>
    <template #footer>
      <el-button :disabled="writing" @click="emit('close', false)">{{ t('关闭','Close') }}</el-button>
      <el-button v-if="batch && can('publish')" :loading="writing" type="primary" :disabled="blocked || !checked.length" @click="batchApply">
        {{ t('执行所选','Apply selected') }}
      </el-button>
    </template>
  </el-dialog>
</template>
<style scoped>
.targets { display:grid; grid-template-columns:repeat(auto-fit, minmax(min(226px,100%),1fr)); gap:6px; }
.targets :deep(.el-checkbox) { max-width:100%; white-space:normal; height:auto; }
</style>
