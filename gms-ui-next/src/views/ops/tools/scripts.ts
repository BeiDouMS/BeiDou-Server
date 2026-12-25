import { ElMessageBox } from 'element-plus'
import api from '@maple/utils/request'

export type ScriptFile = { title: string; path: string; currentKey: string }
export function keyOf(file: ScriptFile) {
  return { currentKey: file.currentKey, title: file.title }
}
export function isHash(value: string) {
  return /^[a-f0-9]{64}$/.test(value)
}
export function confirmDiscard(t: (zh: string, en: string) => string) {
  return ElMessageBox.confirm(t('将丢弃尚未保存的修改。继续？', 'Discard unsaved changes?'), t('请核对', 'Check changes'), {
    type: 'warning', confirmButtonText: t('丢弃', 'Discard'), cancelButtonText: t('取消', 'Cancel')
  }).then(() => true, () => false)
}

// The server uses directory positions as keys. Check every segment before mutating a selected file.
export async function checkPath(file: ScriptFile) {
  const parts = file.path.split('/')
  let currentKey = ''
  for (const title of parts) {
    const rows = await api.post<Array<{ key: string; title: string }>>('/file/v1/tree', { currentKey })
    const match = rows.find(row => row.title === title)
    if (!match) throw new Error('File moved')
    currentKey = match.key
  }
  if (currentKey !== file.currentKey) throw new Error('File index changed')
}
