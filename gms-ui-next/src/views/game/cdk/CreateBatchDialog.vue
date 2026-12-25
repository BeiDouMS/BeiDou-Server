<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { bagOptions, createBatch, type Bag, type CreateBatch } from '@maple/api/cdk'
import { requestId } from '@maple/utils/request'
import { empty, parseRewards, whole } from './rewards'
import messages from './messages'

const emit = defineEmits<{ cancel: []; started: [key: string]; created: [id: string, key: string] }>()
const { t } = useI18n({ useScope: 'local', messages })
const open = ref(true)
const draft = reactive({
  batchName: '', rechargeAmount: 0, giftBagId: '0', count: 1, maxExchange: 1,
  exchangeStart: '', exchangeEnd: '', remark: ''
})
const fields = ref(empty())
const raw = ref(JSON.stringify(fields.value))
const jsonInvalid = ref(false)
const currencies = ['nx', 'maple', 'meso'] as const
const attributes = ['item', 'qty', 'seconds'] as const
const itemFields = ['id', 'qty', 'period'] as const
watch(fields, () => { raw.value = JSON.stringify(fields.value) }, { deep: true, flush: 'sync' })
function jsonInput(value: string) {
  const parsed = parseRewards(value)
  jsonInvalid.value = !parsed
  if (parsed) fields.value = parsed
  raw.value = value
}
const bags = ref<Bag[]>([])
const bagLoading = ref(false)
const bagFailed = ref(false)
let query: AbortController | undefined
const chosen = shallowRef<Bag>()
const usingBag = computed(() => draft.giftBagId !== '0')
function allows(bag: Bag) {
  const { exchangeStart: start, exchangeEnd: end } = draft
  if (!start && !end) return true
  return bag.exchangeMode === 2 && !!start && !!end && !!bag.exchangeStart && !!bag.exchangeEnd &&
    start <= bag.exchangeStart && end >= bag.exchangeEnd
}
const options = computed(() => {
  const list = bags.value.filter(b => b.id !== chosen.value?.id && allows(b))
  if (chosen.value) list.unshift(chosen.value)
  return list
})
function choose(id: string) {
  chosen.value = bags.value.find(b => b.id === id)
}
async function loadBags(term = '') {
  query?.abort()
  query = new AbortController()
  const { signal } = query
  bagLoading.value = true
  bagFailed.value = false
  try {
    const data = await bagOptions(term.trim(), signal)
    if (!signal.aborted) bags.value = data
  } catch {
    if (!signal.aborted) { bagFailed.value = true; bags.value = [] }
  } finally {
    if (!signal.aborted) bagLoading.value = false
  }
}
onMounted(() => loadBags())
let active = true
onBeforeUnmount(() => { active = false; query?.abort() })

const error = computed(() => {
  if (!draft.batchName.trim() || !whole(draft.rechargeAmount)) return 'inputError'
  if (!whole(draft.count, 1, 10000) || !whole(draft.maxExchange, 1) ||
    !whole(draft.count * draft.maxExchange, 1)) return 'countError'
  if (draft.exchangeStart && draft.exchangeEnd && draft.exchangeEnd <= draft.exchangeStart) return 'dateError'
  if (usingBag.value) return chosen.value?.id === draft.giftBagId && allows(chosen.value) ? '' : 'bagRange'
  const reward = parseRewards(raw.value)
  if (!reward) return 'rewardError'
  return draft.rechargeAmount || reward.nx || reward.maple || reward.meso || reward.items.length ? '' : 'noReward'
})
const review = shallowRef<CreateBatch>()
const busy = ref(false)
const uncertain = ref(false)
const key = requestId()
function preview() {
  if (error.value || review.value || busy.value) return
  review.value = {
    ...draft, batchName: draft.batchName.trim(), remark: draft.remark.trim(),
    exchangeStart: draft.exchangeStart || null, exchangeEnd: draft.exchangeEnd || null,
    rewardJson: usingBag.value ? '{}' : raw.value, bagRevision: chosen.value?.revision ?? ''
  }
}
async function submit() {
  if (!review.value || busy.value) return
  busy.value = true
  emit('started', key)
  try {
    const id = await createBatch(review.value, key)
    if (active) emit('created', id, key)
  } catch {
    uncertain.value = true
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <el-dialog v-model="open" append-to-body width="min(94vw,760px)" top="4vh" :title="t(review ? 'review' : 'add')"
    :show-close="!busy" :close-on-click-modal="false" :close-on-press-escape="!busy" @close="emit('cancel')">
    <div class="body">
      <template v-if="review">
        <dl data-testid="cdk-summary">
          <div><dt>{{ t('name') }}</dt><dd>{{ review.batchName }}</dd></div>
          <div><dt>{{ t('amount') }}</dt><dd>{{ review.rechargeAmount }}</dd></div>
          <div><dt>{{ t('count') }}</dt><dd>{{ review.count }}</dd></div>
          <div><dt>{{ t('max') }}</dt><dd>{{ review.maxExchange }}</dd></div>
          <div><dt>{{ t('total') }}</dt><dd>{{ review.count * review.maxExchange }}</dd></div>
          <div><dt>{{ t('start') }}</dt><dd>{{ review.exchangeStart || t('from') }}</dd></div>
          <div><dt>{{ t('end') }}</dt><dd>{{ review.exchangeEnd || t('until') }}</dd></div>
          <div v-if="review.remark"><dt>{{ t('remark') }}</dt><dd>{{ review.remark }}</dd></div>
          <template v-if="chosen">
            <div><dt>{{ t('bag') }}</dt><dd>#{{ chosen.id }} {{ chosen.name }}</dd></div>
            <div><dt>{{ t('bagWindow') }}</dt><dd>{{ chosen.exchangeMode === 1 ? t('permanent')
              : chosen.exchangeStart + ' – ' + chosen.exchangeEnd }}</dd></div>
            <div><dt>{{ t('bagVersion') }}</dt><dd>{{ chosen.revision.slice(0, 12) }}</dd></div>
          </template>
          <div v-else><dt>{{ t('reward') }}</dt><dd>{{ review.rewardJson }}</dd></div>
        </dl>
        <p>{{ t('attention') }}</p>
        <el-alert v-if="uncertain" :title="t('createFailed')" type="warning" :closable="false">
          {{ t('request') }} {{ key }}
        </el-alert>
      </template>
      <el-form v-else label-position="top" @submit.prevent>
        <h3>{{ t('basics') }}</h3>
        <div class="grid">
          <el-form-item :label="t('name')" required><el-input id="cdk-name" v-model="draft.batchName" maxlength="64" /></el-form-item>
          <el-form-item :label="t('amount')" required><el-input-number id="cdk-amount" v-model="draft.rechargeAmount" :controls="false" /></el-form-item>
          <el-form-item :label="t('count')" required><el-input-number id="cdk-count" v-model="draft.count" :controls="false" /></el-form-item>
          <el-form-item :label="t('max')" required><el-input-number id="cdk-max" v-model="draft.maxExchange" :controls="false" /></el-form-item>
          <el-form-item :label="t('start')"><el-date-picker v-model="draft.exchangeStart" type="datetime"
            :placeholder="t('from')" value-format="YYYY-MM-DD HH:mm:ss" /></el-form-item>
          <el-form-item :label="t('end')"><el-date-picker v-model="draft.exchangeEnd" type="datetime"
            :placeholder="t('until')" value-format="YYYY-MM-DD HH:mm:ss" /></el-form-item>
        </div>
        <p>{{ t('clock') }}</p>
        <el-form-item :label="t('remark')"><el-input id="cdk-remark" v-model="draft.remark" :placeholder="t('optional')" maxlength="255" /></el-form-item>
        <el-form-item :label="t('bag')">
          <el-select v-model="draft.giftBagId" data-testid="bag-select" filterable remote :reserve-keyword="false"
            :placeholder="t('bagSearch')" :remote-method="loadBags" :loading="bagLoading" @change="choose">
            <el-option value="0" :label="t('noBag')" />
            <el-option v-for="bag in options" :key="bag.id" :value="bag.id" :disabled="!allows(bag)"
              :label="'#' + bag.id + ' · ' + bag.name + ' · ' + t(bag.exchangeMode === 1 ? 'permanent' : 'limited')" />
          </el-select>
        </el-form-item>
        <p>{{ t('bagSearch') }} · {{ t('bagHint') }}</p>
        <p v-if="chosen?.exchangeMode === 2">{{ chosen.exchangeStart }} – {{ chosen.exchangeEnd }}</p>
        <p v-if="bagFailed">{{ t('bagFailed') }} <el-button link type="primary" @click="loadBags()">{{ t('retry') }}</el-button></p>
        <el-alert v-if="usingBag" type="info" :closable="false" :title="t('bagOnly')" />
        <template v-else>
          <h3>{{ t('reward') }}</h3>
          <div class="grid amounts">
            <el-form-item v-for="k in currencies" :key="k" :label="t(k)">
              <el-input-number :id="'cdk-' + k" v-model="fields[k]" :controls="false" :disabled="jsonInvalid" />
            </el-form-item>
          </div>
          <div v-for="(item, index) in fields.items" :key="index" class="items">
            <el-form-item v-for="(field, n) in itemFields" :key="field" :label="t(attributes[n])">
              <el-input-number v-model="item[field]" :controls="false" :disabled="jsonInvalid" />
            </el-form-item>
            <el-button type="danger" plain :disabled="jsonInvalid" @click="fields.items.splice(index, 1)">{{ t('remove') }}</el-button>
          </div>
          <el-button :disabled="jsonInvalid || fields.items.length >= 20" @click="fields.items.push({ id: 0, qty: 1, period: 0 })">
            {{ t('addItem') }}
          </el-button>
          <p>{{ t('itemHelp') }}</p>
          <el-form-item :label="t('json')">
            <el-input id="cdk-json" :model-value="raw" type="textarea" :rows="3" spellcheck="false" @input="jsonInput" />
          </el-form-item>
        </template>
        <p v-if="error" class="warning" role="status">{{ t(error) }}</p>
      </el-form>
    </div>
    <template #footer>
      <div class="buttons">
        <el-button :disabled="busy" @click="open = false">{{ t(uncertain ? 'close' : 'cancel') }}</el-button>
        <el-button v-if="review && !uncertain" :disabled="busy" @click="review = undefined">{{ t('edit') }}</el-button>
        <el-button v-if="review" type="primary" data-testid="cdk-confirm" :loading="busy" @click="submit">
          {{ t(uncertain ? 'retryCreate' : 'confirm') }}
        </el-button>
        <el-button v-else type="primary" data-testid="cdk-review" :disabled="!!error" @click="preview">{{ t('review') }}</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.body { max-height: 66vh; overflow-y: auto; padding-inline: 3px 10px; overflow-wrap: anywhere; }
.grid, .items { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: 0 14px; }
.amounts { grid-template-columns: repeat(3,minmax(0,1fr)); }
.items { grid-template-columns: repeat(3,minmax(0,1fr)) auto; align-items: end; gap: 6px; }
.items .el-button { margin-bottom: 12px; }
h3 { color: var(--ink); font-size: 15px; padding: 6px 0; margin-bottom: 10px; border-bottom: 1px solid var(--line); }
.el-form-item { min-width: 0; margin-bottom: 12px; }
.body :deep(.el-input-number), .body :deep(.el-date-editor.el-input) { width: 100%; }
.body :deep(.el-form-item__label) { margin-bottom: 4px; }
p { color: var(--muted); font-size: 13px; margin: 6px 0 12px; line-height: 1.55; }
.warning { color: var(--el-color-danger); }
.buttons, dl div { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 6px; }
.buttons .el-button { margin: 0; }
dl div { justify-content: space-between; border-bottom: 1px solid var(--line); padding: 8px 0; }
dt { color: var(--muted); }
dd { color: var(--ink); font-weight: 600; margin: 0; }
@media(max-width: 560px) {
  .grid { grid-template-columns: minmax(0,1fr); }
  .items { grid-template-columns: repeat(2,minmax(0,1fr)); }
}
</style>
