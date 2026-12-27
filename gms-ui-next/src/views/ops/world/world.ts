import { onBeforeUnmount, onDeactivated, onActivated, ref, shallowRef } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useOperation } from '@maple/utils/operation'
import './world.css'

export type Slug = 'autoban' | 'wildboss' | 'expeditionboss' | 'weather' | 'weatherelement' | 'elemental' | 'mobvac' | 'witchforest' | 'breakthroughstone' | 'dailycheckinconfig' | 'dailygiftconfig'
export type Action = 'edit' | 'remove' | 'publish'
export type Row = Record<string, unknown>
export type Option = { value: string | number; label: string }
export type Field = {
  key: string; label: string
  kind: 'number' | 'text' | 'switch' | 'boolean' | 'select' | 'time' | 'datetime' | 'read' | 'rgb'
  fixed?: boolean
  min?: number; max?: number; digits?: number; options?: Option[]
  nullable?: boolean; initial?: string | number | boolean | null; required?: boolean
}
export const num = (key: string, label: string, min = 0, max = 2147483647, initial = min, digits = 0): Field =>
  ({ key, label, kind: 'number', min, max, initial, digits })
export const str = (key: string, label: string, max = 128, required = false): Field =>
  ({ key, label, kind: 'text', max, required, initial: '' })
export const select = (key: string, label: string, options: Option[], initial = options[0]?.value): Field =>
  ({ key, label, kind: 'select', options, initial })
export const options = (labels: string[], start = 0): Option[] =>
  labels.map((label, i) => ({ value: start + i, label }))
export const toggle = (key: string, label: string): Field => ({ key, label, kind: 'switch', initial: 1 })
export const clock = (key: string, label: string): Field => ({ key, label, kind: 'time', nullable: true })
export function fieldsOnly(fields: Field[], source?: Row): Row {
  const data: Row = {}
  if (source?.id != null) data.id = source.id
  for (const f of fields) {
    if (f.kind === 'read') continue
    data[f.key] = source ? (source[f.key] ?? (f.kind === 'text' ? '' : null)) : f.initial ?? null
  }
  return data
}

export function invalidField(fields: Field[], row: Row): Field | undefined {
  return fields.find(f => {
    if (f.kind === 'read') return false
    const value = row[f.key]
    if (value == null && f.nullable) return false
    if (f.kind === 'rgb') return !Number.isSafeInteger(value) || Number(value) < 0 || Number(value) > 0xffffff
    if (f.kind === 'text') return typeof value !== 'string' || (!!f.required && !value.trim()) || value.length > (f.max ?? Infinity)
    if (f.kind === 'number') return typeof value !== 'number' || !Number.isFinite(value) ||
      (!f.digits && !Number.isSafeInteger(value)) || value < (f.min ?? -Infinity) || value > (f.max ?? Infinity)
    if (f.kind === 'select') return !f.options?.some(o => o.value === value)
    if (f.kind === 'switch') return value !== 0 && value !== 1
    if (f.kind === 'boolean') return typeof value !== 'boolean'
    return typeof value !== 'string' || !value
  })
}

// Drop stale reads. A confirmation left open during navigation cannot execute later.
export function useWorld(slug: Slug) {
  const op = useOperation(slug)
  const { t, can } = op
  const writing = ref(false)
  let epoch = 0
  let active = true
  function leave() { active = false; epoch++ }
  onDeactivated(leave)
  onBeforeUnmount(leave)
  onActivated(() => { active = true })

  function query<T>(fetch: () => Promise<T>) {
    const result = shallowRef<T>()
    const loading = ref(false)
    const failed = ref(false)
    const errorMessage = ref('')
    let sequence = 0
    async function load() {
      if (!can('list') || !active) return
      const run = ++sequence
      loading.value = true
      failed.value = false
      errorMessage.value = ''
      try {
        const data = await fetch()
        if (run === sequence && active) result.value = data
      } catch (error) {
        if (run === sequence) {
          failed.value = true
          errorMessage.value = error instanceof Error ? error.message : ''
        }
      } finally {
        if (run === sequence) loading.value = false
      }
    }
    return { result, load, loading, failed, errorMessage }
  }
  async function write(permission: Action, message: string, run: () => Promise<unknown>, after?: () => void | Promise<void>) {
    if (!active || writing.value || !can(permission)) return false
    const start = epoch
    writing.value = true
    try {
      await ElMessageBox.confirm(message, t('确认操作', 'Confirm action'), {
        type: 'warning', closeOnClickModal: false,
        confirmButtonText: t('确认', 'Confirm'), cancelButtonText: t('取消', 'Cancel')
      })
      if (epoch !== start || !can(permission)) return false
      const result = await run()
      if (epoch !== start) return false
      if (result === false || result === 0) {
        ElMessage.warning(t('服务端未执行变更，请刷新确认。', 'No changes applied. Refresh to verify.'))
        return false
      }
      ElMessage.success(t('操作完成', 'Action completed') + (typeof result === 'number' ? ' · ' + result : ''))
      await after?.()
      return true
    } catch {
      // Cancellation is silent. Request failures are reported by the shared client.
      return false
    } finally { writing.value = false }
  }
  function valid(fields: Field[], row: Row) {
    const invalid = invalidField(fields, row)
    if (invalid) ElMessage.warning(t('请检查字段', 'Check field') + ' · ' + invalid.label)
    return !invalid
  }
  return { ...op, writing, query, write, valid, isActive: () => active }
}
