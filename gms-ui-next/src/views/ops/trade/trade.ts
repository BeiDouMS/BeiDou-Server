import { computed, onScopeDispose, reactive, ref, shallowRef } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useOperation } from '@maple/utils/operation'
import { sessionRevision } from '@maple/utils/auth'
import './trade.css'

export type TradeSlug = 'cashshop' | 'npcshop' | 'windowcashshop' | 'drop' | 'globaldrop' | 'gachapon' | 'sponsortiers' | 'sponsorlist'
type Write = 'edit' | 'remove' | 'publish'
export type Page<T> = { records: T[]; totalRow: number }
export const integer = (value: unknown, min = 0, max = 2147483647): value is number =>
  typeof value === 'number' && Number.isSafeInteger(value) && value >= min && value <= max
export function pageData<T>(value: Page<T>) {
  if (!Array.isArray(value?.records) || !integer(value.totalRow, 0, Number.MAX_SAFE_INTEGER)) throw new Error('Invalid page')
  return value
}
export function rows<T>(value: T[]) {
  if (!Array.isArray(value)) throw new Error('Invalid list')
  return value
}

// 同一页签离开再返回时，仍要等本会话正在提交的操作结束。不留令牌或业务数据。
const pending = reactive(new Set<string>())
export function useTrade(slug: TradeSlug) {
  const op = useOperation(slug)
  const { can, t } = op
  const revision = sessionRevision()
  const key = revision + ':' + slug
  const busy = computed(() => pending.has(key))
  let active = true
  const current = () => active && revision === sessionRevision()
  onScopeDispose(() => { active = false })
  const invalid = (text = t('请核对必填项和数值范围', 'Check required fields and number ranges')) => {
    ElMessage.warning({ message: text, grouping: true })
  }

  async function commit(action: Write, description: string, send: () => Promise<unknown>, done: () => void, notify = true) {
    if (busy.value || !current() || !can(action)) return
    pending.add(key)
    try {
      const yes = await ElMessageBox.confirm(description, t('确认操作', 'Confirm action'), {
        type: 'warning', closeOnClickModal: false,
        confirmButtonText: t('确认执行', 'Confirm'), cancelButtonText: t('取消', 'Cancel')
      }).then(() => true, () => false)
      if (!yes || !current() || !can(action)) return
      try {
        await send()
      } catch {
        if (current()) ElMessage.warning(t('未确认操作结果，请刷新核对后再试', 'Result unconfirmed. Refresh and verify before retrying.'))
        return
      }
      if (current()) {
        if (notify) ElMessage.success(t('服务端已处理请求', 'Request processed by the server'))
        done()
      }
    } finally {
      pending.delete(key)
    }
  }
  return { ...op, busy, commit, invalid }
}

// 读取结果以最后一次查询为准。取消请求时不显示失败 UI。
export function useRead<T>() {
  const loading = ref(false)
  const failed = ref(false)
  const data = shallowRef<T>()
  let controller: AbortController | undefined
  function clear() {
    controller?.abort()
    data.value = undefined
    failed.value = false
    loading.value = false
  }
  async function load(fetch: (signal: AbortSignal) => Promise<T>, success?: (result: T) => void) {
    clear()
    const revision = sessionRevision()
    const { signal } = controller = new AbortController()
    const current = () => !signal.aborted && revision === sessionRevision()
    loading.value = true
    try {
      const result = await fetch(signal)
      if (current()) {
        data.value = result
        success?.(result)
      }
    } catch {
      if (current()) failed.value = true
    } finally {
      if (!signal.aborted) loading.value = false
    }
  }
  onScopeDispose(clear)
  return { data, loading, failed, load, clear }
}

export function usePage<T>(query: (pageNo: number, pageSize: number, signal: AbortSignal) => Promise<Page<T>>, size = 20) {
  const read = useRead<Page<T>>()
  const pageNo = ref(1)
  const pageSize = ref(size)
  const records = computed(() => read.data.value?.records ?? [])
  const total = computed(() => read.data.value?.totalRow ?? 0)
  function reload(page = pageNo.value) {
    pageNo.value = page
    void read.load(async signal => pageData(await query(page, pageSize.value, signal)), result => {
      if (!result.records.length && page > 1) {
        const last = Math.max(1, Math.ceil(result.totalRow / pageSize.value))
        if (last < page) reload(last)
      }
    })
  }
  function resize(next: number) {
    pageSize.value = next
    reload(1)
  }
  return { ...read, pageNo, pageSize, records, total, reload, resize }
}
