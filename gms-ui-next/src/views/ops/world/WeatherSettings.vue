<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import Fields from './Fields.vue'
import Records from './Records.vue'
import { fieldsOnly, num, options, select, str, toggle, useWorld, type Field, type Row } from './world'
import { skies } from './skies'

const props = defineProps<{ mode: 'intensity' | 'climate' | 'timing' | 'behavior' }>()
const emit = defineEmits<{ changed: [] }>()
const { api, t, can, write, valid, query, writing } = useWorld('weather')
const base = '/weather/v1/'
const paths = { intensity: 'intensity/get', climate: 'v2/status', timing: 'timing', behavior: '' }
const { result, loading, failed, load } = query(() => api.get<Row>(base + paths[props.mode]))
const grid = ref<InstanceType<typeof Records>>()
const editable = computed(() => can(props.mode === 'climate' ? 'publish' : 'edit'))
const draft = ref<Row>()
const fields = computed<Field[]>(() => {
  const remark = str('remark', t('备注', 'Notes'))
  if (props.mode === 'behavior') return [
    { ...select('skyId', t('天气', 'Sky'), skies(t)), fixed: true },
    num('physMeleeMul', t('近战倍率','Melee'), .75, 1.35, 1, 3),
    num('physRangedMul', t('远程倍率','Ranged'), .75, 1.35, 1, 3),
    num('playerDmgTakenMul', t('受到伤害','Damage taken'), .75, 1.35, 1, 3),
    num('windRangedDelta', t('风力远程修正','Wind modifier'), 0, .2, 0, 3),
    num('mobSpeedMul', t('怪物移速','Monster speed'), .8, 1.25, 1, 3),
    num('mobAggroMul', t('怪物仇恨','Monster aggro'), .8, 1.3, 1, 3),
    num('expMul', t('经验倍率','EXP'), .8, 1.5, 1, 3), num('dropMul', t('掉落倍率','Drops'), .8, 1.5, 1, 3),
    select('statusCode', t('状态','Status'), options([t('无','None'), t('潮湿','Damp'), t('霜寒','Frost'),
      t('风沙','Sand'), t('夜视警觉','Night vision'), t('暖阳活力','Sunlight')])),
    num('slipScale', t('打滑系数','Slip'), 0, 1.5, 1, 3), num('windScale', t('风力系数','Wind'), 0, 1.5, 1, 3),
    toggle('enabled', t('启用','Enabled')), remark
  ]
  if (props.mode === 'timing') return [
    num('dayLengthMinutes', t('每个游戏日（分钟）','Day length (min)'), 10, 1440, 240),
    num('rollIntervalMinutes', t('天气轮换（分钟）','Weather roll (min)'), 1, 720, 15),
    num('broadcastIntervalSeconds', t('广播间隔（秒）','Broadcast (s)'), 10, 600, 60),
    toggle('enabled', t('启用','Enabled')), remark
  ]
  const levels = options([t('轻','Light'), t('中','Medium'), t('强','Heavy')])
  if (props.mode === 'intensity') {
    const keys = ['clear','rain','snow','overcast','storm','blizzard','leaves','blossom','sandstorm']
    return [...keys.map((key, i) => select(key + 'Intensity', skies(t)[i].label, levels, [4,5,8].includes(i) ? 2 : 1)), remark]
  }
  const labels = [t('雾','Fog'), t('霾','Haze'), t('沙','Sand'), t('风','Wind'), t('龙卷风','Tornado'),
    t('冰雹','Hail'), t('霜','Frost'), t('冰','Ice'), t('积雪','Snow cover'), t('雷电','Thunder'),
    t('极光','Aurora'), t('雨','Rain'), t('降雪','Snowfall'), t('露','Dew'), t('光','Light')]
  return labels.map((label, index) => select(String(index), label, options([t('关闭','Off'), ...levels.map(o => o.label)])))
})

watch(result, data => {
  draft.value = undefined
  if (props.mode === 'climate') {
    const effects = data?.elements
    if (Array.isArray(effects) && effects.length === 16 && effects.every(Number.isInteger)) draft.value = { ...effects }
  } else if (data || (props.mode === 'timing' && data === null)) {
    const source = props.mode === 'intensity' ? data?.config : data
    if (source === null || (source && typeof source === 'object')) {
      const saved = source as Row | null
      const inactive = props.mode === 'intensity' && saved?.enabled === 0
      draft.value = fieldsOnly(fields.value, inactive ? undefined : saved ?? undefined)
      if (inactive) {
        draft.value.id = saved.id
        draft.value.remark = saved.remark ?? ''
      }
    }
  }
})
onMounted(() => { if (props.mode !== 'behavior') void load() })
async function refresh() {
  emit('changed')
  if (props.mode === 'behavior') await grid.value?.load()
  else await load()
}
function save() {
  if (!draft.value || failed.value || loading.value || !valid(fields.value, draft.value)) return
  const data = { ...draft.value }
  if (props.mode === 'climate') {
    // The last slot is reserved by the server. Preserve its original value.
    const elements = Array.from({ length: 16 }, (_, i) => data[i])
    void write('publish', t('将现象强度广播到全服？','Broadcast climate effects to all players?'),
      () => api.postRaw(base + 'v2/elements/save', { elements }), refresh)
  } else {
    const path = props.mode + '/save'
    void write('edit', props.mode === 'timing' ? t('保存天气时序？','Save weather timing?') : t('保存天气强度？','Save intensity settings?'),
      () => api.post(base + path, data), refresh)
  }
}
function reset() {
  void write('remove', t('清除自定义强度并恢复默认值？','Reset all intensity settings to defaults?'),
    () => api.post(base + 'intensity/reset', {}), refresh)
}
function publish() {
  void write('publish', t('重载战斗行为？','Reload combat modifiers?'),
    () => api.post('/weatherBehavior/v1/reload', {}), refresh)
}
</script>

<template>
  <template v-if="mode === 'behavior'">
    <div v-if="can('publish')" class="world-bar">
      <el-button type="primary" :loading="writing" @click="publish">{{ t('重载战斗行为','Reload combat modifiers') }}</el-button>
    </div>
    <Records ref="grid" slug="weather" path="/weatherBehavior/v1" :fields="fields" :title="t('战斗行为','Combat modifiers')" no-add no-delete />
  </template>
  <template v-else>
    <div class="world-bar">
      <el-button :loading="loading" :disabled="writing" @click="load">{{ t('刷新','Refresh') }}</el-button>
      <el-button v-if="editable" type="primary" :loading="writing" :disabled="!draft || failed || loading" @click="save">{{ mode === 'climate' ? t('广播现象','Broadcast effects') : t('保存','Save') }}</el-button>
      <el-button v-if="mode === 'intensity' && can('remove')" type="danger" plain :disabled="writing || loading || failed || !draft" @click="reset">{{ t('恢复默认','Reset defaults') }}</el-button>
      <span v-if="mode === 'intensity' && result">{{ t('强度版本','Intensity version') }} {{ result.version }}</span>
    </div>
    <div v-if="mode === 'climate' && result" class="world-data">
      <span>{{ result.gameDate }} · {{ result.season }} · {{ result.solarTerm }} ({{ result.solarTermId }})</span>
      <span>{{ t('时段','Time band') }} {{ result.timeBand }} · {{ result.minuteOfDay }} min</span>
      <span>{{ t('天气','Sky') }} {{ skies(t)[Number(result.sky)]?.label }} · {{ t('夜色','Night') }} {{ result.nightLevel }}</span>
      <span>{{ t('寒冷季','Cold season') }} {{ result.seasonCold ? t('是','Yes') : t('否','No') }}</span>
      <span>{{ t('现象版本','Effects version') }} {{ result.elementVersion }}</span>
    </div>
    <p v-if="mode === 'timing'" class="world-hint">{{ t('修改广播间隔后，需重启服务端才生效。','A server restart is needed for broadcast interval changes.') }}</p>
    <el-alert v-if="failed || (!draft && !loading)" type="error" :closable="false" :title="t('未收到完整配置，请刷新','Incomplete configuration. Refresh to retry.')" />
    <Fields v-else-if="draft" :fields="fields" :row="draft" :disabled="writing || loading || !editable" />
  </template>
</template>
