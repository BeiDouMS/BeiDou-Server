import { ref, onMounted, onBeforeUnmount } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { useUserStore } from '@maple/store/modules/user'
import request from '@maple/utils/request'
import messages from './operationsMessages'
import './operations.css'

export interface Page<T> { records: T[], totalRow: number }
export const commerce = '/management/v1/commerce/'
export const kinds = ['GIFT', 'EXCHANGE', 'MEMBER', 'TOPUP']
export const states = ['AWAITING_PAYMENT', 'REVIEW', 'PENDING_DELIVERY', 'DELIVERED', 'REJECTED', 'CANCELLED']
export const amountText = (cents: number) => '¥' + (cents / 100).toFixed(2)
export function useOperations(load: (signal: AbortSignal) => Promise<void>, close: () => void) {
  const user = useUserStore()
  const { t, te } = useI18n({ useScope: 'local', messages })
  const label = (key: string) => te(key) ? t(key) : key
  const pending = ref(false)
  const loading = ref(false)
  const failed = ref(false)
  let query: AbortController | undefined
  let active = false
  async function refresh() {
    query?.abort()
    const current = query = new AbortController()
    loading.value = true
    failed.value = false
    try { await load(current.signal) }
    catch { if (!current.signal.aborted) failed.value = true }
    finally { if (query === current) loading.value = false }
  }
  async function submit(path: string, data: unknown, prompt?: string) {
    if (pending.value) return
    pending.value = true
    try {
      if (prompt) await ElMessageBox.confirm(prompt, t('confirm'), { type: 'warning' })
      if (!active) return
      await request.post(path, data)
      if (!active) return
      close()
      ElMessage.success(t('saved'))
      await refresh()
    } catch { /* cancellation or error displayed by request */ }
    finally { pending.value = false }
  }
  onMounted(() => { active = true; void refresh() })
  onBeforeUnmount(() => { active = false; query?.abort(); close() })
  return { user, t, label, pending, loading, failed, refresh, submit }
}
