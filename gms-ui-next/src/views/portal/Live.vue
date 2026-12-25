<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import Appearance from '@maple/components/Appearance.vue'
import GameIcon from '@maple/components/GameIcon.vue'
import { personal, services, type Screen } from './portal'
import { expireSession, failure, heroes, logout, me, type Account, type Hero, type PlayerError } from './api'
import { clearPlayerSession, playerSession } from './session'
import { usePlayerText } from './liveText'
import Articles from './Articles.vue'
import CharacterPanel from './CharacterPanel.vue'
import Commerce from './Commerce.vue'

const { t } = usePlayerText()
const router = useRouter()
const groups = [{ key: 'personal', items: personal }, { key: 'services', items: services }]
const active = ref<Screen>('profile')
const service = computed(() => services.find(([id]) => id === active.value)?.[0])
const personalTab = computed(() => personal.find(([id]) => id === active.value)?.[0])
const actor = ref<number>()
const current = computed(() => characters.value.find(row => row.id === actor.value))
const characters = ref<Hero[]>([])
const account = ref<Account>()
const reading = ref(false)
const busy = ref(false)
const error = ref<PlayerError>()
const session = playerSession()
let timer: number | undefined
const controller = new AbortController()

function scheduleExpiry() {
  if (!session || playerSession()?.token !== session.token) return expireSession(session?.token)
  timer = window.setTimeout(scheduleExpiry, Math.max(1, Math.min(session.expiresAt - Date.now(), 2147483647)))
}
async function load() {
  if (busy.value) return
  busy.value = true
  error.value = undefined
  try {
    const [info, list] = await Promise.all([me(controller.signal), heroes(controller.signal)])
    if (!info?.id || !Array.isArray(list)) throw new Error()
    account.value = info
    characters.value = list
    actor.value = list[0]?.id
  } catch (e) {
    error.value = failure(e)
  } finally {
    busy.value = false
  }
}
function updateHero(row: Hero) {
  if (current.value?.id === row.id) Object.assign(current.value, row)
}
function leave() {
  if (session && playerSession()?.token === session.token) {
    // Capture the player token before discarding local access, even if logout is offline.
    void logout().catch(() => undefined)
    clearPlayerSession(session.token)
  }
  void router.replace('/portal')
}
onMounted(() => {
  scheduleExpiry()
  if (session) void load()
})
onBeforeUnmount(() => {
  clearTimeout(timer)
  controller.abort()
})
</script>

<template>
  <main class="maple-scene center" data-testid="live-center">
    <div class="wrap">
      <header class="maple-window bar">
        <img src="@maple/assets/xiao.svg" width="50" alt="萧">
        <h1>{{ t('title') }}<small v-if="account">{{ account.nick || account.name }}</small></h1>
        <div class="actions">
          <Appearance />
          <button class="maple-button" @click="reading = true">{{ t('journal') }}</button>
          <button class="maple-button blue" data-testid="player-logout" @click="leave">{{ t('signOut') }}</button>
        </div>
      </header>
      <section v-if="busy || error || !current || !account" class="maple-window waiting">
        <p v-if="busy">{{ t('loading') }}</p>
        <p v-else-if="error" role="alert">{{ error.detail || t(error.key) }}</p>
        <template v-else>
          <GameIcon kind="helm" width="54" />
          <h2>{{ t('noHeroes') }}</h2>
          <p>{{ t('createHero') }}</p>
        </template>
        <el-button v-if="!busy" type="primary" @click="load">{{ t(error ? 'retry' : 'refresh') }}</el-button>
      </section>
      <div v-else class="body">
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
              <el-option v-for="row in characters" :key="row.id" :value="row.id"
                :label="row.name + ' · ' + (row.worldName || row.world) + ' · Lv.' + row.level" />
            </el-select>
          </div>
          <div class="parchment identity">
            <GameIcon kind="helm" width="54" />
            <div>
              <h3>{{ current.name }}</h3>
              <span>Lv.{{ current.level }} · {{ current.jobName || current.job }} · {{ current.worldName || current.world }}</span>
            </div>
            <small>{{ t('saved') }}</small>
          </div>
          <div class="panel">
            <CharacterPanel v-if="personalTab" :key="current.id" :character="current" :section="personalTab"
              @updated="updateHero" />
            <Commerce v-else-if="service" :key="current.id" :account-id="account.id" :character="current"
              :section="service" @history="active = 'history'" />
          </div>
        </section>
      </div>
      <el-dialog v-model="reading" :title="t('journal')" width="min(92vw,550px)" destroy-on-close append-to-body>
        <Articles v-if="reading" />
      </el-dialog>
    </div>
  </main>
</template>
<style scoped src="./center.css"></style>
<style scoped>
.waiting {
  display: grid; justify-items: center; text-align: center; gap: 8px; margin-top: 8px;
  padding: 28px 12px; background: var(--paper); min-width: 0; overflow-wrap: anywhere;
}
.el-select { width: 246px; }
@media (max-width: 540px) {
  .el-select { width: min(100%, 192px); }
}
</style>
