<script setup lang="ts">
defineOptions({ name: 'MapleOpsElemental' })

import { computed, onMounted, ref, watch } from 'vue'
import Fields from './Fields.vue'
import { num, useWorld, type Field, type Row } from './world'

const { api, can, t, query, write, valid, writing } = useWorld('elemental')
const path = '/elemental/v1/config'
const { result, load, loading, failed } = query(() => api.get<Record<string, string>>(path))
const draft = ref<Row>({})
const fields = computed<Field[]>(() => [
  { key: 'enabled', label: t('启用元素系统', 'Enable elements'), kind: 'boolean' },
  { key: 'secondary_line_enabled', label: t('启用副属性', 'Secondary line'), kind: 'boolean' },
  num('switch_cooldown_ms', t('切换冷却（毫秒）','Switch cooldown (ms)'), 0, 600000),
  num('power_divisor', t('元素力除数','Power divisor'), 1, 100000, 220, 4),
  num('power_diminish', t('收益衰减','Diminishing returns'), 0, 10, 0.3, 4),
  num('off_element_ratio', t('非本系折算','Off-element ratio'), 0, 1, 0.25, 4),
  num('base_bonus_ratio', t('基础加成','Base bonus'), 0, 1.2, 0.15, 4),
  num('same_origin_bonus', t('同源加成','Same origin bonus'), 0, 5, 0.15, 4),
  num('weak_base_mult', t('弱点倍率','Weakness multiplier'), 0, 10, 1.5, 4),
  num('resist_base_mult', t('抗性倍率','Resistance multiplier'), 0, 1, 0.5, 4),
  num('break_immune_pen', t('破免穿透','Immunity penetration'), 0, 1, 0.3, 4),
  num('break_immune_mult', t('破免倍率','Immunity break multiplier'), 0, 10, 0.25, 4)
])
watch(result, data => {
  if (data) draft.value = Object.fromEntries(fields.value.map(f => {
    const value = data[f.key]
    return [f.key, value == null ? null : f.kind === 'boolean' ? ['true','1'].includes(value) : Number(value)]
  }))
})
function save() {
  if (!valid(fields.value, draft.value)) return
  const body = Object.fromEntries(fields.value.map(f => [f.key, String(draft.value[f.key])]))
  void write('edit', t('保存全部元素参数并立即重载？','Save all elemental settings and reload now?'), async () => {
    result.value = await api.post<Record<string, string>>(path, body)
  })
}
function preview(power: number) {
  const denom = Number(draft.value.power_divisor) + Number(draft.value.power_diminish) * power
  return denom > 0 ? (power * 100 / denom).toFixed(2) + '%' : '—'
}
onMounted(load)
</script>
<template>
  <section v-loading="loading" class="page-panel world-ops">
    <div class="world-bar"><strong>{{ t('元素战斗配置','Elemental combat settings') }}</strong>
      <el-button :disabled="writing" @click="load">{{ t('重新读取','Reload') }}</el-button>
      <el-button v-if="can('edit')" type="primary" :loading="writing" :disabled="!result || failed" @click="save">{{ t('保存并生效','Save and apply') }}</el-button>
    </div>
    <Fields v-if="result" :row="draft" :fields="fields" :disabled="!can('edit') || writing || failed" />
    <div class="world-data">{{ t('元素力加成预览','Power bonus preview') }}
      <b v-for="power in [50,150,300]" :key="power">{{ power }} → {{ preview(power) }}</b>
    </div>
  </section>
</template>
