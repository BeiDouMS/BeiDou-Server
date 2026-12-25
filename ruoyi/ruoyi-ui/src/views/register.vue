<template>
  <main class="maple-auth register">
    <section class="auth-panel" aria-labelledby="register-title">
      <header class="auth-header">
        <img :src="logo" alt="" width="44" height="44" />
        <div>
          <h1 id="register-title">注册管理账号</h1>
          <p>{{ settings.title }}</p>
        </div>
      </header>
      <el-form ref="registerRef" class="register-form" :model="form" :rules="rules" label-position="top"
        @submit.prevent="handleRegister">
        <el-form-item label="账号" prop="username">
          <el-input v-model.trim="form.username" size="large" autocomplete="username" placeholder="账号" :disabled="loading">
            <template #prefix><svg-icon icon-class="user" /></template>
          </el-input>
        </el-form-item>
        <el-form-item label="密码" prop="password" :rules="registerPwdValidator">
          <el-input v-model="form.password" type="password" size="large" autocomplete="new-password"
            placeholder="密码" show-password :disabled="loading">
            <template #prefix><svg-icon icon-class="password" /></template>
          </el-input>
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input v-model="form.confirmPassword" type="password" size="large" autocomplete="new-password"
            placeholder="确认密码" show-password :disabled="loading">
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
        <el-button type="primary" size="large" native-type="submit" :loading="loading" :disabled="!ready">
          {{ loading ? '注册中…' : '注册' }}
        </el-button>
      </el-form>
      <footer>
        <router-link to="/login">返回管理登录</router-link>
        <router-link to="/portal"><svg-icon icon-class="people" />玩家中心</router-link>
      </footer>
    </section>
  </main>
</template>

<script setup lang="ts">
import { ElMessage, ElMessageBox, type FormInstance } from 'element-plus'
import { register } from '@/api/login'
import settings from '@/settings'
import { usePasswordRule } from '@/utils/passwordRule'
import { useAdminCaptcha } from '@/composables/useAdminCaptcha'
import type { RegisterForm } from '@/types/api/login'
import logo from '@/assets/xiao.svg'
import '@/assets/maple-auth.css'

const router = useRouter()
const route = useRoute()
const registerRef = ref<FormInstance>()
const { registerPwdValidator } = usePasswordRule()
const loading = ref(false)
const form = reactive<RegisterForm>({ username: '', password: '', confirmPassword: '', code: '', uuid: '' })
function confirmPassword(_: unknown, value: string, callback: (error?: Error) => void) {
  callback(form.password === value ? undefined : new Error('两次输入的密码不一致'))
}
const rules = {
  username: [
    { required: true, whitespace: true, message: '请输入账号', trigger: 'blur' },
    { min: 2, max: 20, message: '账号长度须为 2 至 20 个字符', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, trigger: 'blur', message: '请再次输入密码' },
    { validator: confirmPassword, trigger: 'blur' }
  ],
  code: [{ required: true, trigger: 'blur', message: '请输入验证码' }]
}
const { captchaEnabled, ready, refreshing, codeUrl, refreshCaptcha, clearCaptcha, canSubmit } = useAdminCaptcha(form)
let submitting = false
onBeforeRouteLeave(() => !submitting)

async function handleRegister() {
  if (loading.value || !ready.value) return
  loading.value = true
  try {
    const valid = await registerRef.value?.validate().catch(() => false)
    if (!valid || !canSubmit() || route.path !== '/register') return
    const { username, password, code, uuid } = form
    const payload = { username, password, code, uuid }
    submitting = true
    try {
      const result = await register(payload)
      if (result?.code !== 200) {
        ElMessage.error('注册响应异常，请检查管理端服务。')
        if (captchaEnabled.value) void refreshCaptcha()
        return
      }
    } catch {
      if (captchaEnabled.value) void refreshCaptcha()
      return
    } finally {
      submitting = false
      form.password = ''
      form.confirmPassword = ''
    }
    await ElMessageBox.alert('账号 ' + username + ' 注册成功。', '注册成功', { type: 'success' }).catch(() => {})
    if (route.path === '/register') await router.replace('/login')
  } finally {
    loading.value = false
  }
}
</script>
