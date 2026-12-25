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
        <router-link class="portal-link" to="/portal">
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
.login-window { width: min(100%,380px); }
header { padding: 0 6px 0 12px; }
form { padding: 20px 28px 24px; }
img { display: block; width: 62px; height: 62px; margin: auto; }
h1 { text-align: center; font-size: 18px; font-weight: 600; margin: 6px 0; }
p { font-size: 13px; text-align: center; color: var(--muted); margin-bottom: 20px; }
label { display: block; font-size: 13px; margin: 12px 0 5px; font-weight: 500; }
.el-button { margin-top: 20px; font-size: 15px; width: 100%; }
footer { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; padding: 6px 14px; border-top: 1px solid var(--line); background: var(--frame); }
footer a { font-size: 13px; }
footer .portal-link { display: inline-flex; align-items: center; gap: 6px; min-height: 32px; padding: 3px 6px; }
footer a:hover { text-decoration: underline; }
@media (max-width: 720px) {
  .sign-in { padding: 90px 14px 30px; justify-content: center; }
  form { padding: 16px 22px 22px; }
  img { width: 54px; height: 54px; }
}
</style>
