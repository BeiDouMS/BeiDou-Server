import { onActivated, onBeforeUnmount, onDeactivated, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useOperation } from '@maple/utils/operation'

type Action = 'edit' | 'remove' | 'publish' | 'export'

export function useTool(slug: Parameters<typeof useOperation>[0]) {
  const op = useOperation(slug)
  const { t, can } = op
  const busy = ref(false)
  const failed = ref('')
  let active = true
  let generation = 0
  function leave() { active = false; generation++ }
  onBeforeUnmount(leave)
  onDeactivated(leave)
  onActivated(() => { active = true })

  function viewGuard() {
    const started = generation
    return () => active && started === generation
  }

  async function run(task: () => Promise<void>, action?: Action, prompt?: string) {
    const current = viewGuard()
    if (!current() || busy.value || !can('list') || (action && !can(action))) return
    busy.value = true
    let attempted = false
    try {
      if (action || prompt) {
        if (!prompt) return
        const confirmed = await ElMessageBox.confirm(prompt, t('核对操作', 'Check operation'), {
          type: 'warning', confirmButtonText: t('确认执行', 'Confirm'), cancelButtonText: t('取消', 'Cancel'),
          confirmButtonClass: action === 'remove' ? 'el-button--danger' : ''
        }).then(() => true, () => false)
        if (!confirmed || !current() || !can('list') || (action && !can(action))) return
      }
      failed.value = ''
      attempted = true
      await task()
    } catch {
      if (!attempted) return
      failed.value = action && action !== 'export'
        ? t('操作或回读未完成，请刷新核对结果后再试。', 'Operation or verification failed. Refresh and check the result before retrying.')
        : t('读取失败，请检查权限或稍后重试。', 'Read failed. Check permissions or retry later.')
    } finally {
      busy.value = false
    }
  }

  function done() {
    if (active) ElMessage.success(t('操作成功', 'Operation succeeded'))
  }
  function warn(message: string) { if (active) ElMessage.warning(message) }
  return { ...op, busy, failed, run, done, warn, viewGuard }
}
