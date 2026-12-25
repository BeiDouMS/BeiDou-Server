<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { amount, currencies, emptyReward, itemFields, parseReward, type Reward } from './reward'
import messages from './messages'

const props = defineProps<{ disabled: boolean }>()
const text = defineModel<string>({ required: true })
const { t } = useI18n({ useScope: 'local', messages })
const parsed = computed(() => parseReward(text.value, true))
const raw = ref(!parsed.value)
function asForm(source: Reward) {
  return {
    nx: String(source.nx), maple: String(source.maple), meso: String(source.meso),
    items: source.items.map(i => ({ id: String(i.id), qty: String(i.qty), period: String(i.period) }))
  }
}
const fields = ref(asForm(parsed.value || emptyReward()))
function switchEditor() {
  if (raw.value) {
    if (!parsed.value) return
    fields.value = asForm(parsed.value)
  }
  raw.value = !raw.value
}
watch(fields, value => {
  // Never normalize an untouched legacy JSON payload. Published products depend on its exact bytes.
  if (props.disabled || raw.value) return
  text.value = JSON.stringify({
    nx: amount(value.nx), maple: amount(value.maple), meso: amount(value.meso),
    items: value.items.map(i => ({ id: amount(i.id), qty: amount(i.qty), period: amount(i.period) }))
  })
}, { deep: true, flush: 'sync' })
</script>

<template>
  <div class="reward">
    <header>
      <strong>{{ t('rewards') }}</strong>
      <el-button data-testid="bag-json-mode" size="small" :disabled="raw && !parsed" @click="switchEditor">
        {{ t(raw ? 'useForm' : 'useJson') }}
      </el-button>
    </header>
    <el-input v-if="raw" id="bag-json" v-model="text" :readonly="disabled" type="textarea" :rows="5"
      spellcheck="false" :aria-label="t('rewards')" />
    <template v-else>
      <div class="money">
        <el-form-item v-for="key in currencies" :key="key" :label="t(key)">
          <el-input :id="'bag-' + key" v-model="fields[key]" inputmode="numeric" :readonly="disabled" />
        </el-form-item>
      </div>
      <div v-for="(item, i) in fields.items" :key="i" class="stack">
        <el-form-item v-for="key in itemFields" :key="key" :label="t(key)">
          <el-input :id="'bag-item-' + i + '-' + key" v-model="item[key]" inputmode="numeric" :readonly="disabled" />
        </el-form-item>
        <el-button v-if="!disabled" size="small" type="danger" plain @click="fields.items.splice(i, 1)">
          {{ t('drop') }}
        </el-button>
      </div>
      <el-button v-if="!disabled" data-testid="bag-add-item" size="small" :disabled="fields.items.length >= 20"
        @click="fields.items.push({ id: '', qty: '1', period: '0' })">{{ t('addItem') }}</el-button>
    </template>
    <p v-if="!parsed" role="alert" class="error">{{ t('invalidReward') }}</p>
    <p v-else-if="!parseReward(text)" class="hint">{{ t('emptyReward') }}</p>
    <p class="hint">{{ t('itemRules') }}</p>
  </div>
</template>

<style scoped>
.reward { padding-top: 10px; border-top: 1px solid var(--line); }
header { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 8px; }
.money, .stack { display: grid; grid-template-columns: repeat(3,minmax(0,1fr)); align-items: end; gap: 8px; }
.stack { grid-template-columns: minmax(0,1.3fr) minmax(0,1fr) minmax(0,1.2fr) auto; margin-bottom: 10px; }
.stack .el-form-item { margin: 0; }
.stack .el-button { align-self: end; margin: 0 0 4px; }
.hint, .error { font-size: 12px; line-height: 1.55; margin-top: 6px; color: var(--muted); }
.error { color: var(--el-color-danger); }
.el-textarea :deep(textarea) { font-family: ui-monospace, monospace; }
@media (max-width: 540px) {
  .money, .stack { grid-template-columns: repeat(2,minmax(0,1fr)); }
  .money { margin-bottom: 12px; }
  .money .el-form-item { margin: 0; }
  .stack { padding: 9px; background: var(--el-fill-color-light); }
}
</style>
