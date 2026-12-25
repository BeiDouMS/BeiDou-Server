<template>
  <main class="maple-auth login">
    <section class="auth-panel" aria-labelledby="login-title">
      <header class="auth-header">
        <img :src="logo" alt="" width="44" height="44" />
        <div>
          <h1 id="login-title">{{ settings.title }}</h1>
          <p>管理员登录 · 使用若依账号</p>
        </div>
      </header>
      <el-form ref="loginRef" class="login-form" :model="form" :rules="rules" label-position="top" @submit.prevent="handleLogin">
        <el-form-item label="管理员账号" prop="username">
          <el-input v-model.trim="form.username" size="large" autocomplete="username" placeholder="若依管理员账号" :disabled="loading">
            <template #prefix><svg-icon icon-class="user" /></template>
          </el-input>
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input ref="passwordRef" v-model="form.password" type="password" size="large" autocomplete="current-password"
            placeholder="管理员密码" show-password :disabled="loading">
            <template #prefix><svg-icon icon-class="password" /></template>
          </el-input>
        </el-form-item>
        <el-form-item v-if="captchaEnabled" label="验证码" prop="code">
          <div class="auth-challenge">
            <el-input ref="codeRef" v-model.trim="form.code" size="large" autocomplete="off" placeholder="填写算式结果"
              aria-label="验证码" :disabled="!ready || loading" />
            <button class="auth-code" type="button" aria-label="刷新验证码" title="刷新验证码"
              :disabled="loading || refreshing" @click="refreshCaptcha">
              <img v-if="codeUrl" :src="codeUrl" alt="验证码" @error="clearCaptcha" />
              <span v-else role="status">{{ refreshing ? '加载中…' : expired ? '点击换一题' : '点击重试' }}</span>
            </button>
          </div>
        </el-form-item>
        <p v-if="!ready && !refreshing" class="login-tip" role="alert">
          {{ expired ? '验证码已过期，请点击换一题。' : '验证码加载失败，请点击重试。若反复失败，请检查管理端服务。' }}
        </p>
        <p v-else-if="errorTip" class="login-tip" role="alert">{{ errorTip }}</p>
        <div class="login-options">
          <el-checkbox v-model="rememberUsername" :disabled="loading" @change="forgetIfUnchecked">记住用户名</el-checkbox>
          <button type="button" class="login-help" @click="help = true">登录帮助</button>
        </div>
        <el-button type="primary" size="large" native-type="submit" :loading="loading" :disabled="!ready">
          {{ loading ? '登录中…' : '登录' }}
        </el-button>
      </el-form>
      <footer>
        <router-link to="/portal"><svg-icon icon-class="people" />玩家中心</router-link>
        <router-link v-if="registrationEnabled" to="/register">注册账号</router-link>
      </footer>
    </section>
    <TownDeck />
    <el-dialog v-model="help" title="管理员登录帮助" width="min(420px, 92vw)" append-to-body>
      <div class="login-guide">
        <p>这里使用若依管理员账号。进入游戏管理后再验证游戏管理身份。玩家请从「玩家中心」登录。</p>
        <p v-if="captchaEnabled">验证码为算式时，只填计算结果。每次提交后请看新图，点击图片可以换题。</p>
        <template v-if="localGuide">
          <p>{{ localGuide.start }}</p>
          <p>{{ localGuide.instructions }}</p>
          <code>{{ localGuide.command }}</code>
          <p>{{ localGuide.reminder }}</p>
        </template>
        <p>忘记密码或账号已锁定，请联系系统管理员，避免连续尝试。</p>
      </div>
    </el-dialog>
  </main>
</template>

<script setup lang="ts">
import Cookies from 'js-cookie'
import type { FormInstance, InputInstance } from 'element-plus'
import type { LoginForm } from '@/types/api/login'
import { useAdminCaptcha } from '@/composables/useAdminCaptcha'
import useUserStore from '@/store/modules/user'
import settings from '@/settings'
import logo from '@/assets/xiao.svg'
import '@/assets/maple-auth.css'
import TownDeck from '@/towns/TownDeck.vue'

const userStore = useUserStore()
const route = useRoute()
const router = useRouter()
const loginRef = ref<FormInstance>()
const passwordRef = ref<InputInstance>()
const codeRef = ref<InputInstance>()
const help = ref(false)
const localGuide = import.meta.env.DEV && ['127.0.0.1', 'localhost', '[::1]'].includes(location.hostname) ? {
  start: '电脑重启后，双击服务端 tools/ruoyi083 下的 Start-Admin.cmd。启动完成后会打开管理登录页。',
  instructions: '首次登录使用 admin。双击同目录的 Show-InitialPassword.cmd，或从服务端根目录运行下方 PowerShell 命令。',
  command: '.\\tools\\ruoyi083\\Show-InitialPassword.ps1',
  reminder: '在创建环境的 Windows 账号下按住按钮查看初始密码。请勿共享屏幕或凭据。改密后请使用新密码。'
} : undefined
const errorTip = ref('')
const loading = ref(false)
const registrationEnabled = false // 开启入口前需在系统参数中允许注册
const remembered = Cookies.get('username') || ''
const rememberUsername = ref(!!remembered)
Cookies.remove('password')
Cookies.remove('rememberMe')

const form = reactive<LoginForm>({ username: remembered, password: '', code: '', uuid: '' })
const rules = {
  username: [{ required: true, whitespace: true, trigger: 'blur', message: '请输入管理员账号' }],
  password: [{ required: true, trigger: 'blur', message: '请输入密码' }],
  code: [{ required: true, trigger: 'blur', message: '请输入验证码' }]
}
const { captchaEnabled, ready, refreshing, codeUrl, expired, refreshCaptcha, clearCaptcha, canSubmit } = useAdminCaptcha(form)

function forgetIfUnchecked() {
  if (!rememberUsername.value) Cookies.remove('username')
}

// 登录接口成功时会立即写令牌。请求未完成前不允许切换到另一身份的页面。
let signingIn = false
onBeforeRouteLeave(() => !signingIn)

async function handleLogin() {
  if (loading.value || !ready.value) return
  loading.value = true
  try {
    const valid = await loginRef.value?.validate().catch(() => false)
    if (!valid || !canSubmit() || route.path !== '/login') return
    errorTip.value = ''
    signingIn = true
    try {
      await userStore.login(form)
    } catch (error) {
      signingIn = false
      const reason = error instanceof Error ? error.message : ''
      const wrongCode = captchaEnabled.value && /验证码|captcha/i.test(reason)
      if (!wrongCode) form.password = ''
      if (wrongCode) {
        errorTip.value = '验证码有误或已过期，请重新填写，算式只填结果。'
      } else if (/锁定|次数/.test(reason)) {
        errorTip.value = '请按系统提示稍后再试，或联系管理员。'
      } else if (/用户不存在|密码错误|账号或密码/.test(reason)) {
        errorTip.value = '请核对若依管理员账号和密码。首次登录可查看登录帮助。'
      } else {
        errorTip.value = '未能登录，请检查管理端服务或联系管理员。'
      }
      if (captchaEnabled.value) await refreshCaptcha()
      loading.value = false
      await nextTick()
      if (wrongCode) codeRef.value?.focus()
      else passwordRef.value?.focus()
      return
    } finally {
      signingIn = false
    }
    form.password = ''
    if (rememberUsername.value) {
      Cookies.set('username', form.username.trim(), { expires: 30, sameSite: 'strict', secure: location.protocol === 'https:' })
    } else {
      forgetIfUnchecked()
    }
    const { redirect, ...query } = route.query
    const destination = typeof redirect === 'string' && /^\/(?![\/\\])/.test(redirect) ? redirect : '/'
    const { path, hash, query: params } = router.resolve(destination)
    await router.replace({ path, hash, query: { ...params, ...query } })
  } finally {
    loading.value = false
  }
}
</script>
