import { computed } from 'vue'
import { defineStore } from 'pinia'
import { catalog } from '@/router/catalog'
import { useUserStore } from './user'

export const usePermissionStore = defineStore('permission', () => {
  const user = useUserStore()
  const menus = computed(() => catalog.filter(item => user.canOpen(item.path)))
  const groups = computed(() => [...new Set(menus.value.map(item => item.group))])
  function filter(query: string, group = '') {
    const term = query.trim().toLowerCase()
    return menus.value.filter(item => (!group || item.group === group) &&
      [item.zh, item.en, item.path].some(value => value.toLowerCase().includes(term)))
  }
  return { menus, groups, filter }
})
