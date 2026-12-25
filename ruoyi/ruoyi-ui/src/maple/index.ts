import type { App } from 'vue'
import { watch } from 'vue'
import { i18n } from '@maple/locales'
import { setMenuPrefix } from '@maple/router/catalog'
import { useIntegratedSession } from '@maple/utils/auth'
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

export function canOpenGamePage(path: string) {
  const key = pagePermissions[path]
  const grants = useUserStore().permissions
  if (!key || !(grants.includes('*:*:*') || grants.includes(key))) return false
  const parent = usePermissionStore().addRoutes.find(route => route.path === '/maple')
  return !!parent && !parent.hidden && !!parent.children?.some((child: { hidden?: boolean, path: string, component?: unknown }) =>
    !child.hidden && '/' + child.path === path && !!child.component)
}

export function installMaple(app: App) {
  app.use(i18n)
  useIntegratedSession()
  setMenuPrefix('/maple')
  setMenuScope(canOpenGamePage)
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
