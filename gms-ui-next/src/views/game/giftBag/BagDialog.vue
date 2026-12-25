<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { lockedRewards, type BagAction, type BagFields, type Change } from '@maple/api/giftBag'
import { amount, currencies, emptyReward, parseReward } from './reward'
import RewardEditor from './RewardEditor.vue'
import messages from './messages'

const props = defineProps<{ action: BagAction; busy: boolean }>()
const emit = defineEmits<{ close: []; approve: [value: Change] }>()
const { t } = useI18n({ useScope: 'local', messages })
const { kind } = props.action
const row = props.action.kind === 'create' ? undefined : props.action.row
const readOnly = kind === 'view'
const locked = !!row && lockedRewards(row)
const title = kind === 'toggle' ? (row?.enabled ? 'disable' : 'enable') : kind
const editor = kind === 'edit' || kind === 'create'
const name = ref(row?.name ?? '')
const remark = ref(row?.remark ?? '')
const price = ref(String(row?.sponsorPrice ?? 0))
const mode = ref(row?.exchangeMode ?? 1)
const start = ref(row?.exchangeStart?.replace(' ', 'T') ?? '')
const end = ref(row?.exchangeEnd?.replace(' ', 'T') ?? '')
const json = ref(row ? row.rewardJson ?? '' : JSON.stringify(emptyReward()))
const review = ref<Change>()
const reward = computed(() => parseReward(json.value))
const summary = computed(() => !editor || !!review.value)

function serverDate(value: string) {
  if (!/^\d{4}-\d\d-\d\dT\d\d:\d\d(:\d\d)?$/.test(value) || value.slice(0, 4) < '1000') return ''
  return value.replace('T', ' ') + (value.length === 16 ? ':00' : '')
}
const invalid = computed(() => {
  if (!name.value.trim() || name.value.length > 64 || remark.value.length > 255) return 'badName'
  if (amount(price.value) === null) return 'badPrice'
  if (mode.value === 2 && (!serverDate(start.value) || !serverDate(end.value) ||
    serverDate(start.value) >= serverDate(end.value))) return 'badDates'
  if (!reward.value) return 'badReward'
  return ''
})

function prepare() {
  if (!editor || invalid.value || props.busy) return
  const data: BagFields = {
    name: name.value.trim(), remark: remark.value, sponsorPrice: Number(price.value),
    exchangeMode: mode.value, exchangeStart: mode.value === 1 ? null : serverDate(start.value),
    exchangeEnd: mode.value === 1 ? null : serverDate(end.value), rewardJson: json.value
  }
  review.value = row ? { kind: 'edit', data: { ...data, id: row.id, revision: row.revision } } : { kind: 'create', data }
}
function confirm() {
  if (props.busy || readOnly) return
  if (review.value) emit('approve', review.value)
  else if (row) {
    const data = { id: row.id, revision: row.revision }
    if (kind === 'toggle') emit('approve', { kind, data: { ...data, enabled: row.enabled ? 0 : 1 } })
    if (kind === 'remove') emit('approve', { kind, data })
  }
}
</script>

<template>
  <el-dialog :model-value="true" :title="t(title) + (row ? ' #' + row.id : '')" append-to-body
    width="min(660px, calc(100vw - 20px))" top="5vh" :show-close="!busy" :close-on-click-modal="false"
    :close-on-press-escape="!busy" @close="!busy && emit('close')">
    <div class="content">
      <el-form v-if="editor || readOnly" v-show="!review" label-position="top" @submit.prevent>
        <div class="pair">
          <el-form-item :label="t('name')" required>
            <el-input id="bag-name" v-model="name" maxlength="64" :readonly="readOnly" />
          </el-form-item>
          <el-form-item :label="t('price')">
            <el-input id="bag-price" v-model="price" inputmode="numeric" :readonly="readOnly" />
          </el-form-item>
        </div>
        <el-form-item :label="t('remark')">
          <el-input id="bag-remark" v-model="remark" maxlength="255" :readonly="readOnly" />
        </el-form-item>
        <p v-if="locked && editor" class="hint">{{ t('protected') }}</p>
        <el-form-item :label="t('validity')">
          <el-radio-group v-model="mode" :disabled="readOnly || locked">
            <el-radio-button :value="1">{{ t('permanent') }}</el-radio-button>
            <el-radio-button :value="2" data-testid="bag-limited">{{ t('limited') }}</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <div v-if="mode === 2" class="pair">
          <el-form-item :label="t('start')" required>
            <el-input id="bag-start" v-model="start" type="datetime-local" step="1" :readonly="readOnly || locked" />
          </el-form-item>
          <el-form-item :label="t('end')" required>
            <el-input id="bag-end" v-model="end" type="datetime-local" step="1" :readonly="readOnly || locked" />
          </el-form-item>
        </div>
        <RewardEditor v-model="json" :disabled="readOnly || locked" />
        <p v-if="editor && invalid && invalid !== 'badReward'" class="error">{{ t(invalid) }}</p>
      </el-form>
      <section v-if="summary && !readOnly" data-testid="bag-review">
        <strong>{{ t('reviewPrompt', { action: t(title), name: name.trim() }) }}</strong>
        <dl>
          <dt>{{ t('price') }}</dt><dd>{{ price }}</dd>
          <dt>{{ t('validity') }}</dt><dd>{{ mode === 1 ? t('permanent') :
            serverDate(start) + ' – ' + serverDate(end) + ' (UTC+8)' }}</dd>
          <dt>{{ t('remark') }}</dt><dd>{{ remark || '—' }}</dd>
          <template v-if="reward">
            <template v-for="key in currencies" :key="key"><dt>{{ t(key) }}</dt><dd>{{ reward[key] }}</dd></template>
            <template v-for="(entry, i) in reward.items" :key="i">
              <dt>{{ t('id') }} {{ entry.id }}</dt>
              <dd>×{{ entry.qty }} · {{ entry.period ? t('seconds', { n: entry.period }) : t('permanent') }}</dd>
            </template>
          </template>
          <template v-else><dt>{{ t('rewards') }}</dt><dd>{{ json || '—' }}</dd></template>
        </dl>
        <p :class="kind === 'remove' ? 'error' : 'hint'">{{ t(kind + 'Note') }}</p>
      </section>
    </div>
    <template #footer>
      <div class="actions">
        <el-button :disabled="busy" @click="emit('close')">{{ t(readOnly ? 'close' : 'cancel') }}</el-button>
        <el-button v-if="review" :disabled="busy" @click="review = undefined">{{ t('back') }}</el-button>
        <el-button v-if="!summary" data-testid="bag-prepare" type="primary" :disabled="!!invalid || busy"
          @click="prepare">{{ t('review') }}</el-button>
        <el-button v-else-if="!readOnly" data-testid="bag-confirm" :type="kind === 'remove' ? 'danger' : 'primary'"
          :disabled="busy" :loading="busy" @click="confirm">{{ t('confirm') }}</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.content { max-height: 66vh; overflow-y: auto; padding: 2px 6px 2px 2px; overflow-wrap: anywhere; }
.pair { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); gap: 0 12px; }
.content :deep(.el-form-item) { margin-bottom: 10px; min-width: 0; }
.content :deep(.el-form-item__label) { margin-bottom: 4px; }
.content :deep(input) { min-width: 0; }
.hint, .error { color: var(--muted); font-size: 13px; margin: 7px 0; line-height: 1.5; }
.error { color: var(--el-color-danger); }
dl { display: grid; grid-template-columns: minmax(90px, 35%) minmax(0,1fr); padding: 10px; gap: 6px 12px;
  background: var(--el-fill-color-light); border: 1px solid var(--line); margin: 12px 0; }
dt { color: var(--muted); }
dd { margin: 0; }
.actions { display: flex; justify-content: flex-end; gap: 8px; flex-wrap: wrap; }
.actions .el-button { margin: 0; }
@media (max-width: 560px) {
  .pair { grid-template-columns: minmax(0,1fr); }
}
</style>
