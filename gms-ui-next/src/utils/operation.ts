import { i18n } from '@maple/locales'
import { useUserStore } from '@maple/store/modules/user'
import { usePermissionStore } from '@maple/store/modules/permission'
import api from './request'

type Action = 'list' | 'edit' | 'remove' | 'publish' | 'export'

// The module test harness has only the game identity. The host installs
// its own action check before mounting any protected view.
let allowed = (_permission: string) => true
export function setOperationScope(check: (permission: string) => boolean) {
  allowed = check
}

export function useOperation(slug: string) {
  const user = useUserStore()
  const menus = usePermissionStore()
  function can(action: Action): boolean {
    if (!user.can('game:' + slug + ':list') || !allowed('maple:' + slug + ':open')) return false
    return action === 'list' || (allowed('maple:' + slug + ':' + action) && user.can('game:' + slug + ':' + action))
  }
  const canOpen = (path: string) => menus.menus.some(item => item.path === path)
  const t = (zh: string, en: string) => i18n.global.locale.value === 'en-US' ? en : zh
  return { can, canOpen, api, t }
}

// Both the RuoYi session and the game identity must authorize the action.
export function useNativeAction(slug: string) {
  const user = useUserStore()
  const prefix = 'maple:' + slug + ':'
  return (action: string, gamePermission: string) => {
    if (!user.can(gamePermission) || !allowed(prefix + 'open')) return false
    if (action === 'list') return true
    if (slug === 'products' && action === 'publish' && !allowed(prefix + 'edit')) return false
    if (slug === 'cdk' && action === 'export' && !allowed(prefix + 'codes')) return false
    if (slug === 'quests' && action === 'retry' && !allowed(prefix + 'artisan')) return false
    return allowed(prefix + action)
  }
}
