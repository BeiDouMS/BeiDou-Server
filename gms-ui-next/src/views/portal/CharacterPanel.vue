<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import GameIcon from '@maple/components/GameIcon.vue'
import { failure, hero, progress, type Hero, type PlayerError, type Progress } from './api'
import { usePlayerText } from './liveText'
import type { personal } from './portal'
import Articles from './Articles.vue'

const props = defineProps<{ section: typeof personal[number][0], character: Hero }>()
const emit = defineEmits<{ updated: [hero: Hero] }>()
const { t, locale } = usePlayerText()
const busy = ref(false)
const error = ref<PlayerError>()
const revision = ref(0)
const quests = ref<Progress>()
const questLabels = ['questsCompleted', 'questsActive', 'partyVisits', 'partyCompletions'] as const
const number = (value: number) => value?.toLocaleString(locale.value) ?? '—'
const fields = computed(() => {
  const c = props.character
  return {
    server: c.worldName || c.world, location: c.map, job: c.jobName || c.job, funds: number(c.meso),
    hp: number(c.hp) + ' / ' + number(c.maxHp), mp: number(c.mp) + ' / ' + number(c.maxMp),
    exp: number(c.exp), fame: number(c.fame)
  }
})
watch([() => props.section, revision], async ([view], _, cleanup) => {
  const controller = new AbortController()
  const { signal } = controller
  cleanup(() => controller.abort())
  busy.value = true
  error.value = undefined
  quests.value = undefined
  try {
    const id = props.character.id
    if (view === 'profile') {
      const row = await hero(id, signal)
      if (row?.id !== id) throw new Error()
      if (!signal.aborted) emit('updated', row)
    } else if (view === 'progress') {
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
    </template>
  </div>
</template>

<style scoped src="./center.css"></style>
<style scoped>
.tools { display: flex; flex-wrap: wrap; gap: 5px 10px; align-items: center; }
.tools, dl { margin: 0 0 8px; }
.tools .el-button { margin-left: auto; }
.tools span { min-width: 0; overflow-wrap: anywhere; }
</style>
