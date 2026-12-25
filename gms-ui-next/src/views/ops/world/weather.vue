<script setup lang="ts">
defineOptions({ name: 'MapleOpsWeather' })

import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useOperation } from '@maple/utils/operation'
import { useWorld, num, str, select, toggle, type Field, type Row } from './world'
import { skies } from './skies'
import Records from './Records.vue'
import WeatherElement from './weatherelement.vue'
import WeatherLive from './WeatherLive.vue'
import WeatherSettings from './WeatherSettings.vue'

const { can, canOpen, t, query, api, write, writing } = useWorld('weather')
const rule = useOperation('weatherelement')
const tab = ref('quick')
const { result: state, load, loading } = query(() => api.get<Row>('/weather/v1/state'))
const remaining = ref(0)
let timer: number
watch(state, data => { remaining.value = Number(data?.overrideRemainingSecs ?? 0) })
onMounted(() => {
  void load()
  timer = window.setInterval(() => { if (remaining.value > 0) remaining.value-- }, 1000)
})
onBeforeUnmount(() => window.clearInterval(timer))
const regions = 'EL_NATH RIEN MUSHROOM_SHRINE ELLINIA PERION KERNING_CITY SHOWA ORBIS MU_LUNG ARIANT SLEEPYWOOD AQUA_ROAD LEAFRE LUDIBRIUM FLORINA AMORIA LITH_HARBOUR MAGATIA NAUTILUS HENESYS EREVE TEMPLE_OF_TIME ELLIN_FOREST NEW_LEAF_CITY FORMOSA ZIPANGU DEFAULT'
const region = computed(() => select('regionName', t('区域','Region'), regions.split(' ').map(value => ({ value, label: value })), 'DEFAULT'))
const profiles = computed(() => skies(t).slice(0, 9))
const regionFields = computed<Field[]>(() => [
  region.value,
  { ...select('forcedProfile', t('固定天气，清空为随机','Fixed sky, clear to randomize'), profiles.value), nullable: true, initial: null },
  { key: 'tintRgb', kind: 'rgb', label: t('夜间色调','Night tint'), nullable: true },
  str('biasCsv', t('9 项天气倍率，逗号分隔','9 comma-separated weights'), 255),
  toggle('enabled', t('启用','Enabled')), str('remark', t('备注','Notes'))
])
function checkBias(data: Row) {
  const csv = String(data.biasCsv ?? '').trim()
  const weights = csv.split(',')
  if (csv && (weights.length !== 9 || weights.some(v => !v.trim() || !Number.isFinite(Number(v)) || Number(v) < 0))) {
    return t('请输入 9 个非负倍率，以英文逗号分隔', 'Enter 9 non-negative comma-separated weights')
  }
}
const seasonFields = computed(() => [
  select('season', t('季节','Season'), ['SPRING','SUMMER','AUTUMN','WINTER'].map((value, i) => ({
    value, label: t(['春','夏','秋','冬'][i], value)
  }))),
  select('profileId', t('天气','Sky'), profiles.value), num('weight', t('权重','Weight'), 0, 2147483647, 1)
])
const mapping = computed(() => [num('mapId',t('地图 ID','Map ID')), region.value, str('remark', t('备注','Notes'))])
const revision = ref(0)
function reload() {
  void write('publish', t('重载天气配置并广播到所有在线角色？','Reload weather and broadcast to every online player?'),
    () => api.post('/weather/v1/reload', {}), async () => { revision.value++; await load() })
}
</script>

<template>
  <section class="page-panel world-ops">
    <div class="world-bar">
      <strong>{{ t('世界天气', 'World weather') }}</strong>
      <el-button :loading="loading" @click="load">{{ t('刷新状态','Refresh status') }}</el-button>
      <el-button v-if="can('publish')" type="primary" :loading="writing" @click="reload">{{ t('重载并广播','Reload and broadcast') }}</el-button>
    </div>
    <div v-if="state" class="world-data">
      <b>{{ t('游戏时钟','Game time') }} {{ state.clock }}</b><span>{{ t('现实时间','Wall time') }} {{ state.wallClock }}</span>
      <span>{{ state.season }} · {{ state.sky }} · {{ t('夜色','Night') }} {{ state.nightLevel }}</span>
      <span>{{ t('覆盖剩余','Override remaining') }} {{ remaining }} s</span>
      <span>{{ t('区域 / 季节权重 / 地图 / 覆盖','Regions / weights / maps / overrides') }} {{ state.regions }} / {{ state.seasonWeights }} / {{ state.mapRegions }} / {{ state.overrideRecords }}</span>
      <code>{{ state.equivalentCommand }}</code>
    </div>
    <el-tabs v-model="tab">
      <el-tab-pane name="quick" :label="t('即时切换','Live controls')" />
      <el-tab-pane name="override" :label="t('全局覆盖','Override')" />
      <el-tab-pane name="intensity" :label="t('强度档位','Intensity')" />
      <el-tab-pane name="climate" :label="t('气候与现象','Climate & effects')" />
      <el-tab-pane v-if="canOpen('/game/weatherElement') && rule.can('list')" name="elements" :label="t('元素规则','Element rules')" />
      <el-tab-pane name="behavior" :label="t('战斗行为','Combat')" />
      <el-tab-pane name="timing" :label="t('时序','Timing')" />
      <el-tab-pane name="region" :label="t('区域','Regions')" />
      <el-tab-pane name="seasonWeight" :label="t('季节权重','Season weights')" />
      <el-tab-pane name="mapRegion" :label="t('地图映射','Map regions')" />
    </el-tabs>
    <div :key="tab + revision">
      <WeatherLive v-if="tab === 'quick' || tab === 'override'" :mode="tab" @changed="load" />
      <WeatherSettings v-else-if="tab === 'intensity' || tab === 'climate' || tab === 'timing' || tab === 'behavior'" :mode="tab" @changed="load" />
      <WeatherElement v-else-if="tab === 'elements' && canOpen('/game/weatherElement') && rule.can('list')" />
      <Records v-else-if="tab === 'region'" slug="weather" path="/weather/v1/region" :fields="regionFields" :check="checkBias" :title="t('天气区域','Weather regions')" />
      <Records v-else-if="tab === 'seasonWeight'" slug="weather" path="/weather/v1/seasonWeight" :fields="seasonFields" :title="t('季节权重','Season weights')" />
      <Records v-else-if="tab === 'mapRegion'" slug="weather" path="/weather/v1/mapRegion" :fields="mapping" :title="t('地图与区域','Map regions')" />
    </div>
  </section>
</template>
