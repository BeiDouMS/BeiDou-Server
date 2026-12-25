<script setup lang="ts">
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { equipmentDefaults, integer, kinds, stats, type Equipment, type Grant, type Kind, type Stat, type Target } from '@maple/api/playerManagement'
import messages from './messages'

const props = defineProps<{ target: Target; busy: boolean }>()
const emit = defineEmits<{ cancel: []; approve: [data: Grant] }>()
const { t } = useI18n({ useScope: 'local', messages })
const visible = ref(true)
const kind = ref<Kind>(0)
const item = ref('')
const value = ref('')
const gear = ref<Record<Stat, string>>()
const loading = ref(false)
const failed = ref(false)
const review = shallowRef<Grant>()
const acknowledged = ref(false)
const global = computed(() => props.target.scope === 'all')
const choices = computed(() => kinds.filter(n => !global.value || n <= 6))
const pet = computed(() => kind.value === 5 && Math.floor(Number(item.value) / 1000) === 5000)
const rate = computed(() => kind.value >= 7 && kind.value <= 9)
const risky = computed(() => global.value || kind.value === 11 || (kind.value < 5 && Number(value.value) < 0))
const field = computed(() => pet.value ? 'days' : kind.value === 5 ? 'amount' :
  rate.value ? 'rate' : kind.value > 9 ? 'value' : 'quantity')
const reviewedStats = computed(() => {
  const data = review.value
  if (data?.type !== 6) return []
  return stats.map(key => ({ key, value: key === 'expire' && data[key] <= 0 ? t('permanent') : data[key] }))
})
let request: AbortController | undefined

function clearTemplate() {
  request?.abort()
  gear.value = undefined
  failed.value = false
  loading.value = false
}
watch(kind, () => {
  item.value = ''
  value.value = ''
  clearTemplate()
}, { flush: 'sync' })
watch(item, () => {
  value.value = ''
  clearTemplate()
}, { flush: 'sync' })
onBeforeUnmount(() => request?.abort())

async function readTemplate() {
  if (loading.value || gear.value || kind.value !== 6 || !integer(item.value, 1000000, 1999999)) return
  request = new AbortController()
  const { signal } = request
  failed.value = false
  loading.value = true
  try {
    const defaults = await equipmentDefaults(Number(item.value), signal)
    if (!signal.aborted) gear.value = defaults
  } catch {
    if (!signal.aborted) failed.value = true
  } finally {
    if (!signal.aborted) loading.value = false
  }
}

const validation = computed(() => {
  const text = value.value
  switch (kind.value) {
    case 5:
      if (!integer(item.value, 2000000, 5999999)) return 'badItem'
      if (pet.value && global.value) return 'noPets'
      return integer(text, 1, 32767) ? '' : 'badCount'
    case 6:
      if (!integer(item.value, 1000000, 1999999)) return 'badEquip'
      if (!gear.value) return 'template'
      for (const key of stats) {
        const n = gear.value[key]
        if (key === 'expire' ? !integer(n, -1) : key === 'upgradeSlot'
          ? !integer(n, 0, 127) : !integer(n, -32768, 32767)) return 'badStat'
      }
      return ''
    case 7: case 8: case 9: {
      const n = Math.fround(Number(text))
      return /^(?:\d+\.?\d*|\.\d+)$/.test(text) && Number.isFinite(n) && n > 0 ? '' : 'badRate'
    }
    case 11: return integer(text, 0, 127) ? '' : 'badGm'
    case 12: return integer(text, -30000, 30000) ? '' : 'badFame'
    default: return integer(text, -2147483648) && Number(text) !== 0 ? '' : 'badQuantity'
  }
})

function preview() {
  if (review.value || props.busy || loading.value || !choices.value.includes(kind.value)) return
  if (validation.value) return
  const target = props.target
  const recipient = target.scope === 'all' ? { playerId: 0 } :
    { playerId: target.player.id, worldId: target.player.world, player: target.player.name }
  const type = kind.value
  const quantity = Number(value.value)
  acknowledged.value = false
  if (type === 6 && gear.value) {
    const attributes = {} as Equipment
    for (const key of stats) attributes[key] = Number(gear.value[key])
    review.value = { ...recipient, type, id: Number(item.value), ...attributes }
  } else if (type === 5) review.value = { ...recipient, type, id: Number(item.value), quantity }
  else if (type === 7 || type === 8 || type === 9) review.value = { ...recipient, type, rate: quantity }
  else if (type !== 6) review.value = { ...recipient, type, quantity }
}

function approve() {
  if (!review.value || props.busy || (risky.value && !acknowledged.value)) return
  emit('approve', review.value)
}
</script>

<template>
  <el-dialog v-model="visible" append-to-body width="min(94vw,550px)" top="6vh"
    :title="t(review ? 'check' : global ? 'everyone' : 'give')" :show-close="!busy"
    :close-on-click-modal="false" :close-on-press-escape="!busy" @close="emit('cancel')">
    <div class="body">
      <div class="target" :class="{ broad: global }">
        <span>{{ t('recipient') }}</span>
        <strong v-if="target.scope === 'one'">
          {{ target.player.name }} · #{{ target.player.id }} · {{ t('world', { id: target.player.world }) }}
        </strong>
        <strong v-else>{{ t('all') }}</strong>
        <p v-if="global">{{ t('broad') }}</p>
      </div>
      <template v-if="review">
        <dl data-testid="grant-summary">
          <div><dt>{{ t('type') }}</dt><dd>{{ t('kind' + review.type) }}</dd></div>
          <div v-if="'id' in review"><dt>{{ t('itemId') }}</dt><dd>{{ review.id }}</dd></div>
          <div v-if="'rate' in review"><dt>{{ t('rate') }}</dt><dd>× {{ review.rate }}</dd></div>
          <div v-if="'quantity' in review"><dt>{{ t(field) }}</dt><dd>{{ review.quantity }}</dd></div>
        </dl>
        <dl v-if="reviewedStats.length" class="stats">
          <div v-for="stat in reviewedStats" :key="stat.key">
            <dt>{{ t(stat.key) }}</dt><dd>{{ stat.value }}</dd>
          </div>
        </dl>
        <p class="hint">{{ t('verify') }}</p>
        <p v-if="kind < 5 && Number(value) < 0" class="warning">{{ t('subtract') }}</p>
        <el-checkbox v-if="risky" v-model="acknowledged" :disabled="busy">{{ t('acknowledge') }}</el-checkbox>
      </template>
      <el-form v-else label-position="top" @submit.prevent>
        <el-form-item :label="t('type')">
          <el-select v-model="kind" data-testid="grant-type">
            <el-option v-for="n in choices" :key="n" :value="n" :label="t('kind' + n)" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="kind === 5 || kind === 6" :label="t('itemId')">
          <div class="item">
            <el-input id="grant-item" v-model.trim="item" inputmode="numeric" @change="readTemplate" />
            <el-button v-if="kind === 6 && !gear" :loading="loading" :disabled="!integer(item,1000000,1999999)"
              @click="readTemplate">{{ t('template') }}</el-button>
          </div>
        </el-form-item>
        <template v-if="kind === 6">
          <p v-if="failed" class="error" role="alert">{{ t('templateFailed') }}</p>
          <template v-if="gear">
            <strong>{{ t('equipment') }}</strong>
            <p class="hint">{{ t('duration') }} {{ t('statRange') }}</p>
            <div class="inputs">
              <el-form-item v-for="key in stats" :key="key" :label="t(key)">
                <el-input :id="'grant-' + key" v-model.trim="gear[key]" />
              </el-form-item>
            </div>
          </template>
        </template>
        <el-form-item v-else :label="t(field)">
          <el-input id="grant-value" v-model.trim="value" />
        </el-form-item>
        <p v-if="kind < 5 || kind > 6" class="hint">{{ t(kind < 5 ? 'signed' : 'setValue') }}</p>
        <p v-if="validation && (validation === 'noPets' || validation === 'badEquip' && item ||
          validation === 'badItem' && item || value || gear)" class="error" role="alert">
          {{ t(validation) }}
        </p>
      </el-form>
    </div>
    <template #footer>
      <div class="buttons">
        <el-button :disabled="busy" @click="visible = false">{{ t('cancel') }}</el-button>
        <el-button v-if="review" :disabled="busy" @click="review = undefined">{{ t('back') }}</el-button>
        <el-button v-if="review" type="primary" data-testid="grant-confirm" :loading="busy"
          :disabled="busy || (risky && !acknowledged)" @click="approve">{{ t('confirm') }}</el-button>
        <el-button v-else type="primary" data-testid="grant-review" :disabled="loading || !!validation"
          @click="preview">{{ t('review') }}</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.body { max-height: 66dvh; overflow-y: auto; overflow-wrap: anywhere; }
.target { background: var(--soft); color: var(--ink); padding: 10px 12px; margin-bottom: 12px; border-radius: 3px; }
.target span { margin-right: 12px; color: var(--muted); }
.target p, .hint, .error { font-size: 13px; line-height: 1.55; margin: 4px 0; }
.broad { border-left: 3px solid var(--el-color-warning); }
.hint { color: var(--muted); }
.warning, .error { color: var(--el-color-danger); }
.item, .buttons { display: flex; gap: 8px; }
.item { width: 100%; }
.buttons { flex-wrap: wrap; justify-content: flex-end; }
.buttons .el-button { margin: 0; }
.el-form-item { margin-bottom: 12px; min-width: 0; }
.body :deep(.el-form-item__label) { line-height: 1.4; margin-bottom: 4px; }
.inputs, .stats { display: grid; grid-template-columns: repeat(3,minmax(0,1fr)); gap: 0 10px; }
dl, dd { margin: 0; font-variant-numeric: tabular-nums; }
dl div { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 3px;
  padding: 6px 0; border-bottom: 1px solid var(--line); }
dt { color: var(--muted); }
dd { color: var(--ink); font-weight: 600; }
.el-checkbox { height: auto; margin-block: 8px; white-space: normal; }
@media(max-width:560px) { .inputs,.stats { grid-template-columns: repeat(2,minmax(0,1fr)); } }
</style>
