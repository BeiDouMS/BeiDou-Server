<template>
  <main class="maple-scene sign-in">
    <section class="maple-window login-window">
      <header class="maple-title">
        <span>{{ t('product') }}</span>
        <div><Appearance /></div>
      </header>
      <form class="parchment" @submit.prevent="submit">
        <img src="@/assets/xiao.svg" alt="萧" width="98" height="98">
        <h1>{{ t('adminLogin') }}</h1>
        <p>{{ t('loginHint') }}</p>
        <label for="username">{{ t('username') }}</label>
        <el-input id="username" v-model.trim="username" autocomplete="username" :prefix-icon="User" size="large" :disabled="busy" />
        <label for="password">{{ t('password') }}</label>
        <el-input id="password" v-model="password" autocomplete="current-password" :prefix-icon="Lock" size="large"
          type="password" show-password :disabled="busy" />
        <el-button type="primary" size="large" :loading="busy" native-type="submit">{{ t('login') }}</el-button>
      </form>
      <footer>
        <router-link class="maple-button blue" to="/portal">
          <GameIcon kind="bag" width="23" />{{ t('portal') }}
        </router-link>
        <a :href="legacyUrl(home.path)" target="_blank" rel="noopener noreferrer">{{ t('legacy') }} ↗</a>
      </footer>
    </section>
  </main>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { User, Lock } from '@element-plus/icons-vue'
import { home, safeDestination } from '@/router/catalog'
import { useUserStore } from '@/store/modules/user'
import { legacyUrl } from '@/utils/legacy'
import GameIcon from '@/components/GameIcon.vue'
import Appearance from '@/components/Appearance.vue'

const { t } = useI18n()
const username = ref('')
const password = ref('')
const busy = ref(false)
const user = useUserStore()
const router = useRouter()
const route = useRoute()
let current: AbortController | undefined
onBeforeRouteLeave(() => current?.abort())
async function submit() {
  if (busy.value) return
  if (!username.value || !password.value) return ElMessage.warning(t('required'))
  const attempt = new AbortController()
  current = attempt
  busy.value = true
  try {
    if (await user.login(username.value, password.value, attempt.signal) && !attempt.signal.aborted) {
      await router.replace(safeDestination(route.query.redirect))
    }
  } catch { /* request reports API failures */ }
  finally { current = undefined; busy.value = false; password.value = '' }
}
</script>

<style scoped>
.sign-in { display: flex; justify-content: flex-end; align-items: center; padding: 44px clamp(40px,12vw,290px) 44px 20px; }
.login-window { width: min(100%,402px); box-shadow: inset 0 0 0 4px var(--frame),inset 0 0 0 5px var(--rim),0 4px #27364344,0 16px 45px #13324d52; }
header { padding: 1px 10px 1px 15px; font-size: 16px; }
form { margin: 4px 0; padding: 18px 32px 24px; border-radius: 4px; border: 1px solid var(--edge); }
img { display: block; margin: auto; filter: drop-shadow(0 3px 1px #69441547); }
h1 { text-align: center; font-size: 23px; margin: 7px 0; }
p { font-size: 13px; text-align: center; color: var(--muted); margin-bottom: 20px; }
label { display: block; font-size: 14px; margin: 13px 0 6px; font-weight: bold; }
.el-button { margin-top: 22px; font-size: 17px; width: 100%; }
footer { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; padding: 9px 14px; background: var(--frame); }
footer a { font-weight: 600; font-size: 13px; }
@media (max-width: 720px) {
  .sign-in { padding: 90px 14px 30px; justify-content: center; }
  form { padding: 16px 22px 22px; }
  img { width: 78px; height: 78px; }
}
</style>
