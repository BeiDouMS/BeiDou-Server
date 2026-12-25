<template>
  <main class="maple-scene center">
    <div class="wrap">
      <header class="maple-window bar">
        <img src="@maple/assets/xiao.svg" width="50" alt="萧">
        <h1>{{ t('title') }}<small>{{ t('sample') }}</small></h1>
        <div class="actions">
          <Appearance />
          <button class="maple-button" @click="reading = true">{{ t('journal') }}</button>
          <button class="maple-button blue" @click="leave">{{ t('leave') }}</button>
        </div>
      </header>
      <div class="body">
        <nav class="maple-window">
          <section v-for="group in groups" :key="group.key">
            <h2 class="maple-title">{{ t(group.key) }}</h2>
            <button v-for="[key,icon] in group.items" :key="key" class="maple-button" :class="{ selected: active === key }"
              :data-testid="'nav-' + key" :aria-pressed="active === key" @click="active = key">
              <GameIcon :kind="icon" width="21" />{{ t(key) }}
            </button>
          </section>
        </nav>
        <section class="maple-window content">
          <div class="maple-title">
            <h2>{{ t(active) }}</h2>
            <el-select v-model="actor" :aria-label="t('choose')" data-testid="character">
              <el-option v-for="row in characters" :key="row.id" :value="row.id" :label="row.name + ' · Lv.' + row.level" />
            </el-select>
          </div>
          <div class="parchment identity">
            <GameIcon kind="helm" width="54" />
            <div>
              <h3>{{ current.name }}</h3>
              <span>Lv.{{ current.level }} · {{ t(current.job) }} · {{ t(current.world) }}</span>
            </div>
            <small>{{ t('resetHint') }}</small>
          </div>
          <div class="panel">
            <template v-if="active === 'profile'">
              <dl>
                <div v-for="key in fields" :key="key"><dt>{{ t(key) }}</dt><dd>{{ values[key] }}</dd></div>
              </dl>
              <div class="meter"><strong>{{ t('exp') }}</strong><el-progress :percentage="current.exp" :stroke-width="13" color="#70b534" /></div>
              <Journal />
            </template>
            <div v-else-if="active === 'progress'">
              <div v-for="([key,total], index) in progress" :key="key" class="quest">
                <GameIcon kind="map" width="36" />
                <div>{{ t(key) }}<el-progress :show-text="false" :percentage="current.progress[index] * 100 / total" :stroke-width="10" /></div>
                <b>{{ current.progress[index] }} / {{ total }}</b>
              </div>
            </div>
            <template v-else-if="active === 'inventory' || active === 'equipment'">
              <p>{{ t('tips') }} · {{ t('slots') }} {{ items.length }} / {{ count }}</p>
              <div class="slots">
                <template v-for="n in count" :key="n">
                  <button v-if="items[n-1]" :aria-label="t('items.' + items[n-1].kind)" :class="{ picked: n === picked }" @click="picked = n">
                    <GameIcon :kind="items[n-1].kind" width="36" />
                    <b v-if="active === 'inventory'">{{ items[n-1].qty }}</b>
                  </button>
                  <span v-else />
                </template>
              </div>
              <div v-if="selected" class="detail">
                <GameIcon :kind="selected.kind" width="48" />
                <div><strong>{{ t('items.' + selected.kind) }}</strong>
                  <p>{{ active === 'inventory' ? t('qty') + ' × ' + selected.qty : t('equipped') }}</p>
                </div>
              </div>
            </template>
            <Rewards v-show="!!service" :character="current" :section="service" />
          </div>
        </section>
      </div>
      <el-dialog v-model="reading" :title="t('journal')" width="min(92vw,480px)" append-to-body>
        <Journal />
      </el-dialog>
    </div>
  </main>
</template>
<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import Appearance from '@maple/components/Appearance.vue'
import GameIcon from '@maple/components/GameIcon.vue'
import Rewards from './Rewards.vue'
import Journal from './Journal.vue'
import { characters, messages, personal, services, type Screen } from './portal'
import { endPreview } from './session'

const { t } = useI18n({ useScope: 'local', messages })
const groups = [{ key: 'personal', items: personal }, { key: 'services', items: services }]
const active = ref<Screen>('profile')
const service = computed(() => services.find(([id]) => id === active.value)?.[0] ?? '')
const actor = ref<string>(characters[0].id)
const current = computed(() => characters.find(row => row.id === actor.value) ?? characters[0])
const fields = ['server', 'location', 'job', 'funds', 'hp', 'mp'] as const
const values = computed(() => {
  const c = current.value
  return { server: t(c.world), location: t(c.map), job: t(c.job), funds: c.funds.toLocaleString(), hp: c.hp, mp: c.mp }
})
const progress = [['daily', 7], ['party', 3], ['explore', 12]] as const
const reading = ref(false)
const items = computed(() => active.value === 'inventory'
  ? current.value.inventory.map(([kind, qty]) => ({ kind, qty }))
  : current.value.equipment.map(kind => ({ kind, qty: 1 })))
const count = computed(() => active.value === 'inventory' ? 24 : 8)
const picked = ref(1)
const selected = computed(() => items.value[picked.value-1])
watch([active, actor], () => { picked.value = 1 })
const router = useRouter()
function leave() {
  endPreview()
  void router.replace('/portal')
}
</script>
<style scoped src="./center.css"></style>
