<script setup lang="ts">
defineOptions({ name: 'MapleOpsWeatherelement' })

import { computed, ref } from 'vue'
import { useWorld, num, select, options, str, toggle, type Field } from './world'
import { skies } from './skies'
import Records from './Records.vue'

const { can, t, api, writing, write } = useWorld('weatherelement')
const grid = ref<InstanceType<typeof Records>>()
const path = '/weatherElement/v1'
const fields = computed<Field[]>(() => [
  select('skyId', t('天气','Sky'), skies(t)),
  select('element', t('元素','Element'), options([t('中性','Neutral'), t('物理','Physical'), t('火','Fire'), t('冰','Ice'), t('雷','Lightning'),
    t('毒','Poison'), t('圣','Holy'), t('暗','Dark')]), 2),
  select('scope', t('作用域','Scope'), options([t('角色技能','Skills'),t('怪物受伤','Incoming to monster'),t('怪物输出','Monster attacks')])),
  num('multiplier', t('倍率','Multiplier'), 0.5, 2, 1, 2),
  toggle('enabled', t('启用','Enabled')), str('remark', t('备注','Notes'))
])
function reload() {
  void write('publish', t('重载天气元素规则？','Reload weather element rules?'),
    () => api.post(path + '/reload', {}), () => grid.value?.load())
}
</script>
<template>
  <section class="page-panel world-ops">
    <div v-if="can('publish')" class="world-bar">
      <el-button :loading="writing" @click="reload">{{ t('重载元素规则','Reload element rules') }}</el-button>
    </div>
    <Records ref="grid" slug="weatherelement" :title="t('天气元素规则','Weather element rules')" :path="path" :fields="fields" />
  </section>
</template>
