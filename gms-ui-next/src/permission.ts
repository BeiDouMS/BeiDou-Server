import { isPreview, hasPlayerSession } from '@maple/views/portal/session'
import { router } from '@maple/router'
import { safeDestination } from '@maple/router/catalog'
import { useUserStore } from '@maple/store/modules/user'
import { useTagsViewStore } from '@maple/store/modules/tagsView'
import { ElMessage } from 'element-plus'
import { isNavigationFailure, NavigationFailureType } from 'vue-router'
import { onExpired, setPlayerSite, isPlayerSite } from '@maple/utils/request'

export function installGuards() {
  const user = useUserStore()
  const tags = useTagsViewStore()
  router.beforeEach(async (to, from) => {
    setPlayerSite(!!to.meta.portal)
    if (to.meta.portal && !from.meta.portal) ElMessage.closeAll()
    // The public site never restores the admin token or asks for admin information.
    if (to.meta.portal) {
      if (to.meta.player && !hasPlayerSession()) return '/portal'
      return to.meta.preview && !isPreview() ? '/portal' : true
    }
    const authenticated = await user.restore()
    if (to.path === '/login') return authenticated ? safeDestination(to.query.redirect) : true
    if (!authenticated) return { path: '/login', query: { redirect: to.path }, replace: true }
    return user.canOpen(to.path) || '/dashboard/workplace'
  })
  router.afterEach((to, _, failure) => {
    if (failure && !isNavigationFailure(failure, NavigationFailureType.cancelled)) {
      setPlayerSite(!!router.currentRoute.value.meta.portal)
    }
    if (!failure && !to.meta.portal && user.isAdmin) tags.addView(to.path)
  })
  router.onError(() => setPlayerSite(!!router.currentRoute.value.meta.portal))
  onExpired(() => {
    const current = router.currentRoute.value.path
    user.clear()
    // During initial verification the above guard handles the original destination.
    if (!isPlayerSite() && !router.currentRoute.value.meta.portal && current !== '/' && current !== '/login') {
      void router.replace({ path: '/login', query: { redirect: current } })
    }
  })
}
