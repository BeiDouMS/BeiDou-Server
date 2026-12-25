<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { fieldsOnly, clock, num, select, options, str, toggle, useWorld, type Field, type Row } from './world'
import Fields from './Fields.vue'
import Records from './Records.vue'

const p = defineProps<{ slug: 'witchforest' | 'breakthroughstone' }>()
const witch = p.slug === 'witchforest'
const { can, t, api, query, writing, write, valid } = useWorld(p.slug)
const base = '/witchConfig/v1/'
const tab = ref('items')
const status = ref<{ activeRewards: number; activeTiers: number; hasConfig: boolean; cycleMinutes: number }>()
const title = computed(() => witch ? t('魔女森林奖池','Witch Forest rewards') : t('突破石档位','Breakthrough tiers'))
const fields = computed<Field[]>(() => [
  ...(witch ? [select('poolType', t('奖池','Pool'), options([t('普通','Standard'), t('高级','Premium')]))] : []),
  num('itemId', t('道具 ID','Item ID'), 1, 2147483647, witch ? 2000000 : 2630800),
  ...(witch ? [num('qty', t('数量','Quantity'), 1), num('weight', t('权重','Weight'), 0, 2147483647, 100),
    num('grade', t('等级，4 为特殊','Grade, 4 = special'), 0, 4)]
    : [num('successRate', t('成功率 %','Success %'), 0, 100, 100), num('delta', t('增量','Increase'), 0, Number.MAX_SAFE_INTEGER, 500000),
      { key: 'itemName', kind: 'read' as const, label: t('道具名称','Item name') }]),
  clock('effectiveFrom', t('生效时间','Start time')), clock('effectiveTo', t('结束时间','End time')),
  toggle('enabled', t('启用','Enabled')), num('sortOrder', t('排序','Order')), str('remark', t('备注','Notes'))
])
const config = computed<Field[]>(() => [
  num('cost50', t('普通消耗','Standard cost'), 0, 2147483647, 50), num('cost100', t('高级消耗','Premium cost'), 0, 2147483647, 100),
  num('tenDrawCount', t('十连抽取次数','Multi-draw count'), 1, 2147483647, 10), num('cycleMinutes', t('轮换周期（分钟）','Rotation (min)'), 1, 2147483647, 5),
  clock('miracleFrom', t('奇迹时段开始','Miracle starts')), clock('miracleTo', t('奇迹时段结束','Miracle ends')),
  { key: 'endAt', kind: 'datetime', label: t('活动截止，空为常驻','End date, empty for permanent'), nullable: true },
  toggle('enabled', t('启用','Enabled')), str('remark', t('备注','Notes'))
])
const { result, load, loading, failed } = query(() => api.get<Row | null>(base + 'config/get'))
const draft = ref<Row>({})
watch(result, source => { draft.value = fieldsOnly(config.value, source ?? undefined) })
async function readConfig() {
  await load()
  if (!failed.value && result.value === null) draft.value = fieldsOnly(config.value)
}
function saveConfig() {
  const body = { ...draft.value }
  if (valid(config.value, body)) void write('edit', t('保存活动配置并应用？','Apply these activity settings?'),
    () => api.post(base + 'config/save', body), readConfig)
}
function removeConfig() {
  const id = draft.value.id
  if (Number.isSafeInteger(id) && Number(id) > 0) void write('remove', t('删除活动配置','Delete activity settings') + ' #' + id,
    () => api.delete(base + 'config/delete/' + id), readConfig)
}
function reload() {
  void write('publish', t('将同时重载魔女森林与突破石配置并更新轮换时间，确认继续？',
    'Reload both Witch Forest and breakthrough tiers and update the rotation?'), async () => {
    status.value = await api.post(base + 'reload', {})
  })
}
onMounted(() => { if (witch) void readConfig() })
</script>
<template>
  <section class="page-panel world-ops">
    <div class="world-bar">
      <strong>{{ t('活动配置','Event settings') }}</strong>
      <el-button v-if="can('publish')" :loading="writing" @click="reload">{{ t('重载缓存','Reload cache') }}</el-button>
    </div>
    <div v-if="status" class="world-data">
      <span>{{ t('奖项','Rewards') }} {{ status.activeRewards }}</span><span>{{ t('档位','Tiers') }} {{ status.activeTiers }}</span>
      <span>{{ t('活动配置','Activity settings') }} {{ status.hasConfig ? t('已配置','Configured') : t('默认','Default') }}</span>
      <span>{{ status.cycleMinutes }} {{ t('分钟','min') }}</span>
    </div>
    <el-tabs v-model="tab">
      <el-tab-pane name="items" :label="title">
        <Records :slug="slug" :title="title" :fields="fields" :path="base + (witch ? 'reward' : 'tier')" />
      </el-tab-pane>
      <el-tab-pane v-if="witch" name="config" :label="t('活动参数','Activity')">
        <div class="world-bar">
          <el-button :disabled="writing" :loading="loading" @click="readConfig">{{ t('刷新','Refresh') }}</el-button>
          <el-button v-if="can('edit')" type="primary" :disabled="loading || failed || result === undefined || writing" @click="saveConfig">{{ t('保存','Save') }}</el-button>
          <el-button v-if="can('remove') && draft.id" type="danger" plain :disabled="writing || loading || failed" @click="removeConfig">{{ t('删除配置','Delete configuration') }}</el-button>
        </div>
        <Fields v-if="result !== undefined" :fields="config" :row="draft" :disabled="!can('edit') || writing || loading || failed" />
      </el-tab-pane>
    </el-tabs>
  </section>
</template>
