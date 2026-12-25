import { getCodeImg } from '@/api/login'
import type { LoginForm } from '@/types/api/login'

/** 只有服务端明确关闭验证码，才允许无验证码提交。 */
export function useAdminCaptcha(form: Pick<LoginForm, 'code' | 'uuid'>) {
  const captchaEnabled = ref(true)
  const refreshing = ref(false)
  const expired = ref(false)
  let deadline = 0
  let timer: number | undefined
  let disposed = false
  const codeUrl = ref('')
  const ready = computed(() => !refreshing.value && (!captchaEnabled.value || !!codeUrl.value))

  function clearCaptcha() {
    window.clearTimeout(timer)
    form.code = ''
    form.uuid = ''
    codeUrl.value = ''
  }

  async function refreshCaptcha() {
    if (refreshing.value || disposed) return
    const start = Date.now()
    expired.value = false
    refreshing.value = true
    clearCaptcha()
    try {
      const response = await getCodeImg()
      if (disposed) return
      captchaEnabled.value = response?.captchaEnabled !== false
      if (!captchaEnabled.value) return
      const { img, uuid } = response
      if (typeof img !== 'string' || !img || typeof uuid !== 'string' || !uuid.trim()) return
      // 对齐若依 Constants.CAPTCHA_EXPIRATION，从发出请求开始保守计时。
      deadline = start + 120_000
      if (deadline <= Date.now()) return expire()
      form.uuid = uuid
      const mime = img.startsWith('iVBOR') ? 'png' : img.startsWith('R0lG') ? 'gif' : 'jpeg'
      codeUrl.value = 'data:image/' + mime + ';base64,' + img
      timer = window.setTimeout(expire, deadline - Date.now())
    } catch {
      // request.ts 处理请求错误，页面保留刷新入口。
      captchaEnabled.value = true
    } finally {
      refreshing.value = false
    }
  }

  function expire() {
    expired.value = true
    clearCaptcha()
  }

  function canSubmit() {
    // 后台标签页或休眠可能延迟定时器。
    if (captchaEnabled.value && codeUrl.value && Date.now() >= deadline) expire()
    return ready.value
  }

  onBeforeUnmount(() => {
    disposed = true
    window.clearTimeout(timer)
  })
  void refreshCaptcha()
  return { captchaEnabled, ready, refreshing, codeUrl, expired, refreshCaptcha, clearCaptcha, canSubmit }
}
