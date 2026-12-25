<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { attributes, expirationText, type Character, type Item, type Operation,
  type Change } from '@/api/inventory'
import messages from './messages'

const props = defineProps<{ player: Character; item: Item; action: Operation; saving: boolean }>()
const emit = defineEmits<{ cancel: []; confirm: [change: Change] }>()
const { t, locale } = useI18n({ useScope: 'local', messages })
const original = props.item
const quantity = ref(String(original.quantity))
const mode = ref<'keep' | 'permanent' | 'timed'>('keep')
const until = ref<number | null>(null)
const confirmation = ref('')
const reviewing = ref(false)
const editing = props.action === 'edit'
const expiry = computed(() => mode.value === 'keep' ? original.expiration : mode.value === 'permanent' ? -1 : Number(until.value))
const originalTime = computed(() => expirationText(original, locale.value, t('permanent')))
const diff = computed(() => {
  const list: { key: string; from: number | string; to: number | string }[] = []
  if (props.action === 'edit' && Number(quantity.value) !== original.quantity) {
    list.push({ key: 'quantity', from: original.quantity, to: Number(quantity.value) })
  }
  if (expiry.value !== original.expiration) {
    const to = expiry.value === -1 ? t('permanent') : new Date(expiry.value).toLocaleString(locale.value, { hour12: false })
    list.push({ key: 'expiration', from: originalTime.value, to })
  }
  return list
})
const stale = ref(false)
function expired() { return mode.value === 'timed' && (!Number.isSafeInteger(expiry.value) || expiry.value <= Date.now()) }
const invalid = computed(() => {
  if (!editing) return ''
  if (props.action === 'edit' && (!/^\d+$/.test(quantity.value) || Number(quantity.value) < 1 || Number(quantity.value) > 32767)) return 'invalidQty'
  if (expired() || stale.value) return 'badTime'
  return diff.value.length ? '' : 'unchanged'
})
function save() {
  if (props.saving) return
  if (props.action === 'remove') {
    if (confirmation.value === String(original.itemId)) emit('confirm', { action: 'remove' })
    return
  }
  if (!editing || invalid.value) return
  if (expired()) { stale.value = true; reviewing.value = false; return }
  if (!reviewing.value) { reviewing.value = true; return }
  const expiration = expiry.value
  if (props.action === 'edit') emit('confirm', { action: 'edit', quantity: Number(quantity.value), expiration })
}
</script>

<template>
  <el-dialog :model-value="true" append-to-body width="min(94vw, 640px)" top="5vh"
    :title="t(reviewing ? 'review' : action)"
    :show-close="!saving" :close-on-click-modal="false" :close-on-press-escape="!saving" @close="emit('cancel')">
    <div class="scroll">
      <div class="identity">
        <strong>{{ player.characterName }} · #{{ player.characterId }} · {{ t('world', { id: player.world }) }}</strong>
        <div>{{ item.itemName || t('notNamed') }} · {{ item.itemId }} × {{ item.quantity }}</div>
        <small>{{ t('slot') }} {{ item.position }} · {{ t('instance') }} {{ item.id }} · {{ originalTime }}</small>
      </div>
      <template v-if="action === 'remove'">
        <el-alert type="warning" :closable="false" :title="t('irreversible')" />
        <label>{{ t('typeId', { id: item.itemId }) }}
          <el-input id="inv-delete-id" v-model="confirmation" inputmode="numeric" :disabled="saving" autocomplete="off" />
        </label>
      </template>
      <template v-else-if="reviewing">
        <table data-testid="inv-changes">
          <thead><tr><th>{{ t('field') }}</th><th>{{ t('before') }}</th><th>{{ t('after') }}</th></tr></thead>
          <tbody><tr v-for="row in diff" :key="row.key"><td>{{ t(row.key) }}</td><td>{{ row.from }}</td><td>{{ row.to }}</td></tr></tbody>
        </table>
      </template>
      <template v-else>
        <template v-if="action === 'view'">
          <p v-if="!item.editable && !player.online">{{ t('protected') }}</p>
          <div class="grid">
            <div>{{ t('owner') }}<strong>{{ item.owner || '—' }}</strong></div>
            <div>{{ t('gift') }}<strong>{{ item.giftFrom || '—' }}</strong></div>
            <div>{{ t('flag') }}<strong>{{ item.flag }}</strong></div>
            <div v-if="item.petId > 0">{{ t('petId') }}<strong>{{ item.petId }}</strong></div>
          </div>
        </template>
        <template v-else>
          <label v-if="action === 'edit'">{{ t('quantity') }}
            <el-input id="inv-quantity" v-model.trim="quantity" inputmode="numeric" />
          </label>
          <div class="expiry">
            <el-radio-group v-model="mode" :aria-label="t('expiration')" @change="stale = false">
              <el-radio value="keep">{{ t('keep') }}</el-radio>
              <el-radio value="permanent">{{ t('permanent') }}</el-radio>
              <el-radio value="timed">{{ t('timed') }}</el-radio>
            </el-radio-group>
            <template v-if="mode === 'timed'">
              <el-date-picker v-model="until" type="datetime" value-format="x" :editable="false"
                :placeholder="t('expiration')" @change="stale = false" />
              <small>{{ t('local') }}</small>
            </template>
          </div>
        </template>
        <template v-if="item.equipment">
          <h4>{{ t('stats') }} · {{ t(item.equipment.locked ? 'yes' : 'no') }}
            <span v-if="item.equipment.ringId > 0">{{ t('ringId') }} {{ item.equipment.ringId }}</span></h4>
          <div class="grid">
            <label v-for="key in attributes" :key="key">{{ t(key) }}<strong>{{ item.equipment[key] }}</strong></label>
          </div>
        </template>
      </template>
    </div>
    <template #footer>
      <p v-if="editing && invalid" role="status" :class="{ error: invalid !== 'unchanged' }">{{ t(invalid) }}</p>
      <div class="buttons">
        <el-button :disabled="saving" @click="emit('cancel')">{{ t(action === 'view' ? 'close' : 'cancel') }}</el-button>
        <el-button v-if="reviewing" :disabled="saving" @click="reviewing = false">{{ t('back') }}</el-button>
        <el-button v-if="action === 'remove'" type="danger" data-testid="inv-confirm-delete" :loading="saving"
          :disabled="confirmation !== String(item.itemId)" @click="save">{{ t('confirmRemove') }}</el-button>
        <el-button v-else-if="editing" type="primary" :data-testid="reviewing ? 'inv-confirm' : 'inv-review'" :loading="saving"
          :disabled="!!invalid" @click="save">{{ t(reviewing ? 'confirm' : 'review') }}</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.scroll { overflow-y: auto; max-height: min(62vh, calc(100dvh - 226px)); padding: 0 3px 3px; overflow-wrap: anywhere; }
.identity { background: var(--soft); color: var(--ink); padding: 10px 12px; line-height: 1.65; margin-bottom: 10px; }
small { display: block; color: var(--muted); }
.grid { display: grid; grid-template-columns: repeat(auto-fit,minmax(min(124px,100%),1fr)); gap: 9px; }
.scroll > label, .grid > label, .grid > div { display: grid; text-align: left; gap: 4px; font-size: 13px; }
.scroll > label, .grid > label { margin-top: 4px; }
.grid > div, label:has(strong) { background: var(--paper); padding: 7px; }
h4 { font-size: 13px; border-top: 1px solid var(--line); padding-top: 10px; margin: 11px 0 6px; }
.expiry { margin: 6px 0; }
.expiry :deep(.el-radio) { margin-right: 16px; }
.error, .error small { color: var(--el-color-danger); }
.buttons { display: flex; flex-wrap: wrap; gap: 8px; justify-content: end; }
.buttons .el-button { margin: 0; }
table { width: 100%; table-layout: fixed; border-collapse: collapse; }
td, th { padding: 8px; text-align: left; overflow-wrap: anywhere; border: 1px solid var(--line); }
th { background: var(--frame); }
p { margin: 0 0 8px; color: var(--muted); }
</style>
