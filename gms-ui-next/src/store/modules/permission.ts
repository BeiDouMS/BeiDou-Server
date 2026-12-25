import { computed } from 'vue'
import { defineStore } from 'pinia'
import { catalog } from '@maple/router/catalog'
import { useUserStore } from './user'

let visible = (_path: string) => true
export function setMenuScope(allowed: (path: string) => boolean) { visible = allowed }
export const usePermissionStore = defineStore('maple-permission', () => {
  const user = useUserStore()
  const menus = computed(() => catalog.filter(item => visible(item.path) && user.canOpen(item.path)))
  const groups = computed(() => [...new Set(menus.value.map(item => item.group))])
  function filter(query: string, group = '') {
    const term = query.trim().toLowerCase()
    return menus.value.filter(item => (!group || item.group === group) &&
      [item.zh, item.en, item.path].some(value => value.toLowerCase().includes(term)))
  }
  return { menus, groups, filter }
})
