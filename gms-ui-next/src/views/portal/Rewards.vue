<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import GameIcon from '@/components/GameIcon.vue'
import { demoCode, messages, offers, startingDust, type Offer, type RewardSection } from './rewards'

type Character = { id: string, name: string }
type Preview = { actor: Character, item: Offer }
type Entry = Preview & { time: string }

const props = defineProps<{ section: RewardSection, character: Character }>()
const { t } = useI18n({ useScope: 'local', messages })
const pending = ref<Preview>()
const feedback = ref<Entry>()
const ledger = ref<Entry[]>([])
const records = computed(() => ledger.value.filter(row => row.actor.id === props.character.id))
const balance = computed(() => records.value.reduce((sum, row) => sum + row.item.dust, startingDust))
const available = computed(() => offers.filter(item => item.group === props.section))

function lock(item: Offer) {
  if (records.value.some(row => row.item.id === item.id)) return 'recorded'
  if (item.group === 'member' && records.value.some(row => row.item.group === 'member')) return 'chosen'
  if (balance.value + item.dust < 0) return 'insufficient'
  return ''
}

function delta(item: Offer) {
  return (item.dust > 0 ? '+' : '−') + Math.abs(item.dust) + ' ' + t('currency')
}

function preview(item: Offer) {
  if (pending.value || !props.character.id || props.section !== item.group || lock(item)) return
  feedback.value = undefined
  pending.value = { item, actor: { id: props.character.id, name: props.character.name } }
}

function confirmDemo() {
  const intent = pending.value
  pending.value = undefined
  if (!intent || intent.actor.id !== props.character.id || props.section !== intent.item.group || lock(intent.item)) return
  const entry = { ...intent, time: new Date().toTimeString().slice(0, 8) }
  ledger.value.unshift(entry)
  feedback.value = entry
}

// The host keeps this panel mounted, including when another portal page is shown.
watch([() => props.character.id, () => props.character.name, () => props.section], () => {
  pending.value = undefined
  feedback.value = undefined
}, { flush: 'sync' })
</script>

<template>
  <section class="rewards" data-testid="rewards">
    <template v-if="section">
      <div class="summary">
        <div class="balance">
          <GameIcon kind="star" width="23" />
          {{ t('dust') }} <b data-testid="reward-balance">{{ balance }}</b>
        </div>
        <span data-testid="reward-count">{{ t('count', { n: records.length }) }}</span>
      </div>
      <p class="hint">{{ t('tips.' + section) }}</p>
      <template v-if="section === 'history'">
        <div v-if="!records.length" class="empty">
          <GameIcon kind="book" width="44" />
          <strong>{{ t('empty') }}</strong>
          <p>{{ t('emptyTip') }}</p>
        </div>
        <ul v-else class="ledger">
          <li v-for="entry in records" :key="entry.item.id" data-testid="reward-record">
            <GameIcon :kind="entry.item.icon" />
            <div>
              <strong>{{ t('titles.' + entry.item.id) }}</strong>
              <p>{{ entry.time }} · {{ t('categories.' + entry.item.group) }} · {{ entry.actor.name }}</p>
            </div>
            <b :class="{ spend: entry.item.dust < 0 }">{{ delta(entry.item) }}</b>
          </li>
        </ul>
      </template>
      <template v-else>
        <div class="choices" :class="{ tiers: section === 'charge' }">
          <article v-for="item in available" :key="item.id" :class="{ ticket: item.group === 'cdk' }">
            <div class="slot"><GameIcon :kind="item.icon" width="34" /></div>
            <div class="description">
              <strong>{{ t('titles.' + item.id) }}</strong>
              <p>{{ t('descriptions.' + item.id) }}</p>
              <code v-if="item.group === 'cdk'">{{ demoCode }}</code>
            </div>
            <div class="action">
              <b v-if="item.group !== 'charge'" :class="{ spend: item.dust < 0 }">{{ delta(item) }}</b>
              <el-button type="primary" :data-testid="'reward-' + item.id" :disabled="!!lock(item) || !character.id"
                @click="preview(item)">
                {{ t(lock(item) || 'actions.' + item.group) }}
              </el-button>
            </div>
          </article>
        </div>
        <p v-if="feedback" class="feedback" role="status" data-testid="reward-feedback">
          {{ t('saved', { name: feedback.actor.name, item: t('titles.' + feedback.item.id) }) }}
        </p>
        <p class="note">{{ t('note') }}</p>
      </template>
      <el-dialog v-if="pending" :model-value="true" :title="t('confirmation')" append-to-body
        width="min(386px, 94vw)" :close-on-click-modal="false" @close="pending = undefined">
        <div class="review">
          <div class="item"><GameIcon :kind="pending.item.icon" width="34" />
            <strong>{{ t('titles.' + pending.item.id) }}</strong>
          </div>
          <div><span>{{ t('actor') }}</span><strong>{{ pending.actor.name }}</strong></div>
          <div><span>{{ t('after') }}</span><strong>{{ balance }} → {{ balance + pending.item.dust }}</strong></div>
          <p>{{ t('notice') }}</p>
        </div>
        <template #footer>
          <el-button data-testid="reward-cancel" @click="pending = undefined">{{ t('cancel') }}</el-button>
          <el-button type="primary" data-testid="reward-confirm" @click="confirmDemo">{{ t('confirm') }}</el-button>
        </template>
      </el-dialog>
    </template>
  </section>
</template>

<style scoped>
.rewards {
  --rim: #9db8d0;
  --inset: #fff;
  --paper: #fffdf5;
  --stripe: #e6f3ff;
  --blue: #245e91;
  --orange: #a04d0b;
  container-type: inline-size;
  min-width: 0;
  color: var(--ink);
  font-size: 13px;
  line-height: 1.55;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
html.dark .rewards {
  --rim: #54718c;
  --inset: #35475a;
  --paper: #222e39;
  --stripe: #223c53;
  --blue: #a9d8ff;
  --orange: #ffc482;
}
.summary, article, .ledger, .empty {
  border: 1px solid var(--rim);
  box-shadow: inset 0 0 0 2px var(--inset);
  border-radius: 6px;
}
.summary, .balance, .action, .ledger li, .review div {
  display: flex;
  align-items: center;
  gap: 8px;
}
.summary {
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 2px 12px;
  background: var(--stripe);
  color: var(--blue);
  padding: 5px 12px;
}
.summary b { color: var(--orange); font-size: 18px; }
.hint { margin: 12px 2px 10px; }
.choices { display: grid; gap: 8px; }
article {
  display: grid;
  gap: 6px 12px;
  grid-template-columns: 48px minmax(0, 1fr) auto;
  align-items: center;
  padding: 12px;
  background: var(--paper);
}
.slot {
  display: grid;
  place-items: center;
  width: 48px;
  aspect-ratio: 1;
  background: var(--stripe);
  border: 1px solid var(--rim);
  border-radius: 5px;
  box-shadow: inset 0 2px 3px #213e6729, 0 1px var(--inset);
}
.description strong, .empty strong, .ledger strong { font-size: 14px; }
.description p, .ledger p, .note, .empty p { color: var(--muted); font-size: 12px; }
.description p { margin-top: 2px; }
.action { gap: 14px; justify-content: space-between; }
.action b, .ledger b { color: var(--blue); white-space: nowrap; }
.action .spend, .ledger .spend { color: var(--orange); }
.action .el-button { min-width: 100px; }
.ticket { padding-block: 20px; }
.ticket .action { flex-direction: column; border-left: 1px dashed var(--rim); padding-left: 18px; gap: 6px; }
code { display: block; font: bold 18px/1.5 Consolas, monospace; letter-spacing: .05em; color: var(--blue); }
.note { margin-top: 12px; }
.feedback { margin-top: 10px; color: var(--blue); font-weight: 600; }
.empty { display: grid; justify-items: center; gap: 4px; background: var(--paper); padding: 26px 10px; text-align: center; }
.ledger { list-style: none; margin: 0; padding: 0 10px; background: var(--paper); }
.ledger li { padding: 8px 2px; }
.ledger li + li { border-top: 1px dashed var(--rim); }
.ledger b { margin-left: auto; }
.ledger :deep(svg), .balance :deep(svg) { flex-shrink: 0; }
.review { color: var(--ink); line-height: 1.6; overflow-wrap: anywhere; }
.review div { justify-content: space-between; padding: 3px 0; }
.review .item { justify-content: start; margin-bottom: 10px; border-bottom: 1px solid var(--line); padding-bottom: 8px; }
.review p { font-size: 13px; color: var(--muted); margin-top: 12px; }
@container (min-width: 570px) {
  .tiers { grid-template-columns: repeat(3, minmax(0, 1fr)); }
  .tiers article { grid-template-columns: 1fr; justify-items: center; text-align: center; padding-block: 18px; gap: 10px; }
}
@container (max-width: 490px) {
  article { grid-template-columns: 48px minmax(0, 1fr); padding: 10px; }
  .action, .ticket .action {
    grid-column: 1 / -1;
    flex-direction: row;
    padding: 8px 0 0;
    border-left: none;
    border-top: 1px dashed var(--rim);
  }
  .tiers .action { justify-content: end; }
  .ledger li { display: grid; grid-template-columns: 28px minmax(0, 1fr); gap: 0 8px; }
  .ledger b { grid-column: 2; margin: 0; }
}
</style>
