<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import GameIcon from '@/components/GameIcon.vue'
import { failure, hero, inventory, progress, type Hero, type Item, type Inventory, type PlayerError, type Progress } from './api'
import { usePlayerText } from './liveText'
import type { personal } from './portal'
import Articles from './Articles.vue'

const props = defineProps<{ section: typeof personal[number][0], character: Hero }>()
const emit = defineEmits<{ updated: [hero: Hero] }>()
const { t, locale } = usePlayerText()
const busy = ref(false)
const error = ref<PlayerError>()
const revision = ref(0)
const bag = ref<Inventory>()
const quests = ref<Progress>()
const group = computed(() => props.section === 'equipment' ? 'inventory' : props.section)
const questLabels = ['questsCompleted', 'questsActive', 'partyVisits', 'partyCompletions'] as const
const stats = ['str', 'dex', 'intelligence', 'luk', 'watk', 'matk', 'upgradeSlots'] as const
const number = (value: number) => value?.toLocaleString(locale.value) ?? '—'
const fields = computed(() => {
  const c = props.character
  return {
    server: c.worldName || c.world, location: c.map, job: c.jobName || c.job, funds: number(c.meso),
    hp: number(c.hp) + ' / ' + number(c.maxHp), mp: number(c.mp) + ' / ' + number(c.maxMp),
    exp: number(c.exp), fame: number(c.fame)
  }
})
const filter = ref('')
const kind = ref(0)
const picked = ref(0)
const page = ref(1)
const size = 24
const filtered = computed(() => {
  const items = props.section === 'equipment' ? bag.value?.equipment : bag.value?.inventory
  const term = filter.value.toLowerCase().trim()
  return (items || []).filter(item => (!kind.value || item.type === kind.value)
    && ((item.name || '').toLowerCase().includes(term) || String(item.id).includes(term)))
})
const rows = computed(() => filtered.value.slice((page.value - 1) * size, page.value * size))
const selected = computed(() => rows.value[picked.value])
function icon(item: Item) {
  if (item.type === 1 || props.section === 'equipment') return Math.floor(item.id / 10000) === 100 ? 'helm' : 'sword'
  return ({ 2: 'potion', 3: 'chest', 4: 'scroll', 5: 'gift' } as Record<number, string>)[item.type] || 'bag'
}
watch(() => props.section, () => {
  filter.value = ''
  kind.value = 0
})
watch([filter, kind, revision, () => props.section], () => { page.value = 1; picked.value = 0 })
watch(page, () => { picked.value = 0 })
watch([group, revision], async ([view], _, cleanup) => {
  const controller = new AbortController()
  const { signal } = controller
  cleanup(() => controller.abort())
  busy.value = true
  error.value = undefined
  bag.value = undefined
  quests.value = undefined
  try {
    const id = props.character.id
    if (view === 'profile') {
      const row = await hero(id, signal)
      if (row?.id !== id) throw new Error()
      if (!signal.aborted) emit('updated', row)
    } else if (view === 'inventory') {
      const data = await inventory(id, signal)
      if (!Array.isArray(data?.inventory) || !Array.isArray(data.equipment)) throw new Error()
      if (!signal.aborted) bag.value = data
    } else {
      const data = await progress(id, signal)
      if (!questLabels.every(key => Number.isFinite(data?.[key]))) throw new Error()
      if (!signal.aborted) quests.value = data
    }
  } catch (e) {
    if (!signal.aborted) error.value = failure(e)
  } finally {
    if (!signal.aborted) busy.value = false
  }
}, { immediate: true })
</script>

<template>
  <div class="character-panel">
    <div class="tools">
      <span v-if="busy">{{ t('loading') }}</span>
      <span v-else-if="error" role="alert">{{ error.detail || t(error.key) }}</span>
      <template v-else-if="bag">
        <el-input v-model="filter" clearable :placeholder="t('search')" :aria-label="t('search')" />
        <el-select v-if="section === 'inventory'" v-model="kind" :aria-label="t('inventory')">
          <el-option v-for="n in 6" :key="n" :value="n - 1" :label="t(n === 1 ? 'all' : 'type' + (n - 1))" />
        </el-select>
      </template>
      <el-button :disabled="busy" @click="revision++">{{ t(error ? 'retry' : 'refresh') }}</el-button>
    </div>

    <template v-if="!busy && !error">
      <template v-if="section === 'profile'">
        <dl>
          <div v-for="(value, key) in fields" :key="key"><dt>{{ t(key) }}</dt><dd>{{ value }}</dd></div>
        </dl>
        <Articles />
      </template>
      <template v-else-if="quests">
        <div v-for="key in questLabels" :key="key" class="quest">
          <GameIcon :kind="key.startsWith('party') ? 'map' : 'scroll'" width="36" />
          <div>{{ t(key) }}</div><b>{{ number(quests[key]) }}</b>
        </div>
      </template>
      <template v-else-if="bag">
        <p>{{ t('tips') }} · {{ t('slots') }} {{ filtered.length }}</p>
        <div v-if="rows.length" class="slots">
          <button v-for="(item, index) in rows" :key="item.type + '/' + item.slot + '/' + index"
            :aria-label="item.name || String(item.id)" :title="item.name || String(item.id)"
            :class="{ picked: picked === index }" @click="picked = index">
            <GameIcon :kind="icon(item)" width="32" />
            <b v-if="section === 'inventory'">{{ item.quantity }}</b>
          </button>
        </div>
        <p v-else class="empty">{{ t('noItems') }}</p>
        <el-pagination v-if="filtered.length > size" v-model:current-page="page" :page-size="size" :pager-count="5"
          :total="filtered.length" layout="prev, pager, next" size="small" />
        <div v-if="selected" class="detail">
          <GameIcon :kind="icon(selected)" width="44" />
          <div>
            <strong>{{ selected.name || selected.id }} · #{{ selected.id }}</strong>
            <p>{{ section === 'inventory' ? t('qty') + ' × ' + selected.quantity : t('equipped') }}
              · {{ t('slot') }} {{ selected.slot }}</p>
            <div class="stats">
              <template v-for="key in stats" :key="key">
                <span v-if="selected[key] != null">{{ t(key) }} {{ selected[key] }}</span>
              </template>
            </div>
          </div>
        </div>
      </template>
    </template>
  </div>
</template>

<style scoped src="./center.css"></style>
<style scoped>
.tools, .stats { display: flex; flex-wrap: wrap; gap: 6px 12px; align-items: center; }
.tools, dl, .el-pagination { margin: 0 0 12px; }
.tools .el-button { margin-left: auto; }
.tools .el-input { flex: 1 1 190px; }
.tools .el-select { width: 122px; }
.empty, .stats { margin-top: 8px; font-size: 13px; }
.stats { color: var(--accent); }
.slots b { font-size: 11px; text-shadow: 0 0 3px var(--el-bg-color); }
dl div, .detail { min-width: 0; overflow-wrap: anywhere; }
dd { padding-right: 5px; }
.el-pagination { overflow: auto; }
</style>
