<template>
  <main class="maple-auth login">
    <section class="auth-panel" aria-labelledby="login-title">
      <header class="auth-header">
        <img :src="logo" alt="" width="44" height="44" />
        <h1 id="login-title">{{ settings.title }}</h1>
      </header>
      <el-form ref="loginRef" class="login-form" :model="form" :rules="rules" label-position="top" @submit.prevent="handleLogin">
        <el-form-item label="管理员账号" prop="username">
          <el-input v-model.trim="form.username" size="large" autocomplete="username" placeholder="账号" :disabled="loading">
            <template #prefix><svg-icon icon-class="user" /></template>
          </el-input>
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="form.password" type="password" size="large" autocomplete="current-password"
            placeholder="密码" show-password :disabled="loading">
            <template #prefix><svg-icon icon-class="password" /></template>
          </el-input>
        </el-form-item>
        <el-form-item v-if="captchaEnabled" label="验证码" prop="code">
          <div class="auth-challenge">
            <el-input v-model.trim="form.code" size="large" autocomplete="off" placeholder="输入验证码"
              aria-label="验证码" :disabled="!ready || loading" />
            <button class="auth-code" type="button" aria-label="刷新验证码" title="刷新验证码"
              :disabled="loading || refreshing" @click="refreshCaptcha">
              <img v-if="codeUrl" :src="codeUrl" alt="验证码" @error="clearCaptcha" />
              <span v-else role="status">{{ refreshing ? '加载中…' : '点击重试' }}</span>
            </button>
          </div>
        </el-form-item>
        <el-checkbox v-model="rememberUsername" :disabled="loading" @change="forgetIfUnchecked">记住用户名</el-checkbox>
        <el-button type="primary" size="large" native-type="submit" :loading="loading" :disabled="!ready">
          {{ loading ? '登录中…' : '登录' }}
        </el-button>
      </el-form>
      <footer>
        <router-link to="/portal"><svg-icon icon-class="people" />玩家中心</router-link>
        <router-link v-if="registrationEnabled" to="/register">注册账号</router-link>
      </footer>
    </section>
  </main>
</template>

<script setup lang="ts">
import Cookies from 'js-cookie'
import type { FormInstance } from 'element-plus'
import type { LoginForm } from '@/types/api/login'
import { useAdminCaptcha } from '@/composables/useAdminCaptcha'
import useUserStore from '@/store/modules/user'
import settings from '@/settings'
import logo from '@/assets/xiao.svg'
import '@/assets/maple-auth.css'

const userStore = useUserStore()
const route = useRoute()
const router = useRouter()
const loginRef = ref<FormInstance>()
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
const { captchaEnabled, ready, refreshing, codeUrl, refreshCaptcha, clearCaptcha } = useAdminCaptcha(form)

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
    if (!valid || !ready.value || route.path !== '/login') return
    signingIn = true
    try {
      await userStore.login(form)
    } catch {
      if (captchaEnabled.value) void refreshCaptcha()
      return
    } finally {
      signingIn = false
      form.password = ''
    }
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
