import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { home, catalog } from '@maple/router/catalog'

export const useTagsViewStore = defineStore('maple-tagsView', () => {
  const visitedViews = ref([home])
  // Forms and dialogs must be unmounted on leave, especially account creation.
  const cachedViews = computed(() => visitedViews.value.flatMap(item =>
    item.view?.name === 'CommandInfo' || item.view?.name === 'Workplace' ? [item.view.name] : []))
  function addView(path: string) {
    const item = catalog.find(v => v.path === path && v.view)
    if (item && !visitedViews.value.some(v => v.path === path)) visitedViews.value.push(item)
  }
  function close(path: string, active: string) {
    const index = visitedViews.value.findIndex(item => item.path === path)
    if (index < 1) return active
    visitedViews.value.splice(index, 1)
    return path === active ? visitedViews.value[Math.min(index, visitedViews.value.length - 1)].path : active
  }
  function reset(keep?: string) {
    visitedViews.value = visitedViews.value.filter(v => v.path === home.path || v.path === keep)
  }
  return { visitedViews, cachedViews, addView, close, reset }
})
