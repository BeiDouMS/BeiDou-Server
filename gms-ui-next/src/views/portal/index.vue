<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { Lock, User } from '@element-plus/icons-vue'
import Appearance from '@maple/components/Appearance.vue'
import { hasPlayerSession, isPreview, savePlayerSession, startPreview } from './session'
import { failure, login, type PlayerError } from './api'
import { usePlayerText } from './liveText'
import Articles from './Articles.vue'

const { t } = usePlayerText()
const router = useRouter()
const route = useRoute()
const resume = isPreview()
const signedIn = ref(hasPlayerSession())
const username = ref('')
const password = ref('')
const busy = ref(false)
const error = ref<PlayerError>()
let request: AbortController | undefined
// Cancel before a lazy-loaded admin page resolves, not only after unmount.
onBeforeRouteLeave(() => request?.abort())
onBeforeUnmount(() => request?.abort())

function enterPreview() {
  if (busy.value) return
  startPreview()
  void router.push('/portal/center')
}

async function submit() {
  if (busy.value) return
  if (!username.value || !password.value) return
  busy.value = true
  error.value = undefined
  const controller = request = new AbortController()
  try {
    const session = await login(username.value, password.value, controller.signal)
    if (controller.signal.aborted) return
    savePlayerSession(session)
    signedIn.value = true
    await router.replace('/portal/me')
  } catch (e) {
    if (!controller.signal.aborted) error.value = failure(e)
  } finally {
    busy.value = false
    password.value = ''
  }
}

function openCenter() {
  signedIn.value = hasPlayerSession()
  void router.push(signedIn.value ? '/portal/me' : '/portal?expired=1')
}
</script>

<template>
  <main class="maple-scene entrance">
    <section class="maple-window guest">
      <header class="maple-title"><span>{{ t('title') }}</span><div><Appearance /></div></header>
      <div class="parchment">
        <div class="brand"><img src="@maple/assets/xiao.svg" width="62" alt="萧"><h1>{{ t(signedIn ? 'signedIn' : 'playerLogin') }}</h1></div>
        <el-button v-if="signedIn" type="primary" class="wide" @click="openCenter">{{ t('enterLive') }}</el-button>
        <form v-else @submit.prevent="submit">
          <el-input v-model.trim="username" id="player-account" :aria-label="t('account')" :placeholder="t('account')"
            autocomplete="username" :prefix-icon="User" :disabled="busy" required />
          <el-input v-model="password" id="player-password" type="password" show-password :disabled="busy" required
            :aria-label="t('password')" :placeholder="t('password')" autocomplete="current-password" :prefix-icon="Lock" />
          <p v-if="error" role="alert">{{ error.detail || t(error.key) }}</p>
          <p v-else-if="route.query.expired === '1'" role="alert">{{ t('expired') }}</p>
          <el-button type="primary" native-type="submit" size="large" :loading="busy" data-testid="player-login">{{ t('submit') }}</el-button>
        </form>
        <el-button plain type="primary" class="wide" :disabled="busy" @click="enterPreview">{{ t(resume ? 'back' : 'enter') }}</el-button>
        <p>{{ t('hint') }}</p>
        <Articles />
      </div>
      <router-link to="/login">{{ t('admin') }} ↗</router-link>
    </section>
  </main>
</template>

<style scoped>
.entrance { display: flex; justify-content: flex-end; align-items: center; padding: 24px clamp(32px,10vw,260px) 24px 15px; }
.guest { width: min(100%,412px); min-width: 0; text-align: center; }
.maple-title { padding: 0 6px 0 12px; }
.parchment { padding: 18px 24px 12px; }
.brand img { width: 46px; height: 46px; }
.brand { display: flex; align-items: center; justify-content: center; gap: 12px; margin-bottom: 10px; }
form { display: grid; gap: 9px; }
h1 { font-size: 18px; font-weight: 600; }
.wide { width: 100%; margin: 8px 0 4px; }
p,a { font-size: 13px; line-height: 1.6; }
p { color: var(--muted); margin-bottom: 10px; }
p[role="alert"] { color: var(--el-color-danger); overflow-wrap: anywhere; margin-bottom: 0; }
a { display: block; padding: 8px; border-top: 1px solid var(--line); background: var(--frame); }
a:hover { text-decoration: underline; }
@media (max-width: 720px) { .entrance { padding: 36px 12px 24px; justify-content: center; } .parchment { padding: 12px; } }
</style>
