import { getCodeImg } from '@/api/login'
import type { LoginForm } from '@/types/api/login'

/** 只有服务端明确关闭验证码，才允许无验证码提交。 */
export function useAdminCaptcha(form: Pick<LoginForm, 'code' | 'uuid'>) {
  const captchaEnabled = ref(true)
  const refreshing = ref(false)
  const codeUrl = ref('')
  const ready = computed(() => !refreshing.value && (!captchaEnabled.value || !!codeUrl.value))

  function clearCaptcha() {
    form.code = ''
    form.uuid = ''
    codeUrl.value = ''
  }

  async function refreshCaptcha() {
    if (refreshing.value) return
    refreshing.value = true
    clearCaptcha()
    try {
      const response = await getCodeImg()
      captchaEnabled.value = response.captchaEnabled !== false
      if (captchaEnabled.value && response.img && response.uuid) {
        form.uuid = response.uuid
        codeUrl.value = 'data:image/gif;base64,' + response.img
      }
    } catch {
      // request.ts 处理请求错误，页面保留刷新入口。
      captchaEnabled.value = true
    } finally {
      refreshing.value = false
    }
  }

  void refreshCaptcha()
  return { captchaEnabled, ready, refreshing, codeUrl, refreshCaptcha, clearCaptcha }
}
