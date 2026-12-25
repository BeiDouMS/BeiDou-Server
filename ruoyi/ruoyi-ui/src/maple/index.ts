import type { App } from 'vue'
import { computed, watch } from 'vue'
import { i18n } from '@maple/locales'
import { setMenuResolver } from '@maple/router/catalog'
import { groupedPaths, operationPages } from '@maple/router/operations'
import { useIntegratedSession } from '@maple/utils/auth'
import { setOperationScope } from '@maple/utils/operation'
import { onExpired, useManagementGateway } from '@maple/utils/request'
import { setMenuScope } from '@maple/store/modules/permission'
import { useUserStore as useGame } from '@maple/store/modules/user'
import useUserStore from '@/store/modules/user'
import { getToken } from '@/utils/auth'
import usePermissionStore from '@/store/modules/permission'
import router from '@/router'
import '@maple/assets/base.css'
import '@maple/assets/maple.css'

export const pagePermissions: Record<string, string> = {
  '/dashboard/workplace': 'maple:workplace:open',
  '/account/list': 'maple:accounts:open',
  '/account/player': 'maple:players:open',
  '/game/inventory': 'maple:inventory:open',
  '/game/commandInfo': 'maple:commands:open',
  '/game/partyQuest': 'maple:quests:open',
  '/game/giftBag': 'maple:gifts:open',
  '/game/cdk': 'maple:cdk:open',
  '/management/content': 'maple:content:open',
  '/management/products': 'maple:products:open',
  '/management/orders': 'maple:orders:open',
  '/system/access': 'maple:access:open',
  '/system/audit': 'maple:audit:open',
}

for (const { path, slug } of operationPages) pagePermissions[path] = 'maple:' + slug + ':open'

type Menu = { hidden?: boolean, path: string, component?: unknown, children?: Menu[] }

// Consult the original tree (Vue Router flattens ParentView nodes and loses hidden ancestors).
function visiblePages(nodes: Menu[], parent = ''): Set<string> {
  const paths = new Set<string>()
  for (const item of nodes) {
    if (item.hidden || !item.path || !item.component) continue
    const current = item.path.startsWith('/') ? item.path : parent + '/' + item.path
    if (item.children?.length) {
      for (const path of visiblePages(item.children, current)) paths.add(path)
    } else paths.add(current)
  }
  return paths
}

// TopNav replaces sidebarRouters when a category is selected, even without navigation.
const visible = computed(() => visiblePages(usePermissionStore().defaultRoutes))
function hostPath(path: string) {
  const grouped = '/maple' + (groupedPaths[path] || path)
  return visible.value.has(grouped) ? grouped : '/maple' + path
}

export function canOpenGamePage(path: string) {
  const key = pagePermissions[path]
  const grants = useUserStore().permissions
  if (!key || !(grants.includes('*:*:*') || grants.includes(key))) return false
  return visible.value.has(hostPath(path))
}

export function installMaple(app: App) {
  app.use(i18n)
  useIntegratedSession()
  setMenuResolver(hostPath)
  setMenuScope(canOpenGamePage)
  setOperationScope(permission => {
    const grants = useUserStore().permissions
    return grants.includes('*:*:*') || grants.includes(permission)
  })
  useManagementGateway(import.meta.env.VITE_APP_BASE_API + '/maple-api', getToken, () => {
    useUserStore().clearSession()
    // A full navigation clears stale dynamic routes and caches. Never interrupt player pages.
    if (!router.currentRoute.value.meta.portal) location.replace(import.meta.env.BASE_URL + 'login')
  })
  onExpired(() => useGame().clear())
  watch(i18n.global.locale, lang => {
    document.documentElement.lang = lang
    localStorage.setItem('bd.lang', lang)
  })
}
