import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import * as auth from '@maple/api/login'
import { getToken, setToken } from '@maple/utils/auth'
import { isPlayerSite } from '@maple/utils/request'
import { translate } from '@maple/locales'
import { useTagsViewStore } from './tagsView'

export const useUserStore = defineStore('maple-user', () => {
  const name = ref('')
  const isAdmin = ref(false)
  const id = ref(0)
  const permissions = ref<string[]>([])
  const menus = ref<string[]>([])
  const root = computed(() => isAdmin.value && permissions.value.includes('*:*:*'))
  const can = (code: string) => isAdmin.value && (root.value || permissions.value.includes(code))
  const canOpen = (path: string) => isAdmin.value && (root.value || menus.value.includes(path))
  function clear() {
    id.value = 0
    permissions.value = []
    menus.value = []
    setToken()
    isAdmin.value = false
    name.value = ''
    useTagsViewStore().reset()
  }

  let pending: Promise<boolean> | undefined
  async function verify(candidate?: string, signal?: AbortSignal) {
    const info = await auth.getInfo(candidate, signal)
    if (signal?.aborted) return false
    if (info?.webadmin !== 1 || !Number.isInteger(info.id) || !Array.isArray(info.permissions) || !Array.isArray(info.menus) ||
        (!info.permissions.includes('*:*:*') && !info.menus.includes('/dashboard/workplace'))) {
      if (!isPlayerSite()) ElMessage.error(translate('forbidden'))
      clear()
      return false
    }
    if (candidate) setToken(candidate)
    name.value = info.name
    id.value = info.id
    permissions.value = info.permissions
    menus.value = info.menus
    isAdmin.value = true
    return true
  }
  function restore() {
    if (!getToken()) return Promise.resolve(false)
    if (isAdmin.value) return Promise.resolve(true)
    pending ??= verify().catch(() => { clear(); return false }).finally(() => { pending = undefined })
    return pending
  }
  async function login(username: string, password: string, signal: AbortSignal) {
    const result = await auth.login(username, password, signal)
    if (signal.aborted) return false
    if (!result?.token) {
      ElMessage.error(translate('failed'))
      return false
    }
    return verify(result.token, signal)
  }
  function logout() {
    // send() captures the bearer synchronously. A delayed response must not clear a new login.
    void auth.logout().catch(() => {})
    clear()
  }
  return { id, root, can, canOpen, name, isAdmin, clear, restore, login, logout }
})
