import router from './router'
import { menuPath } from '@maple/router/catalog'
import { hasPlayerSession, isPreview } from '@maple/views/portal/session'
import { isPlayerSite, setPlayerSite } from '@maple/utils/request'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import NProgress from 'nprogress'
import 'nprogress/nprogress.css'
import { getToken } from '@/utils/auth'
import { isPathMatch } from '@/utils/validate'
import { isRelogin } from '@/utils/request'
import useUserStore from '@/store/modules/user'
import useLockStore from '@/store/modules/lock'
import useSettingsStore from '@/store/modules/settings'
import usePermissionStore from '@/store/modules/permission'

NProgress.configure({ showSpinner: false })

const whiteList = ['/login', '/register']

const isWhiteList = (path: string): boolean => {
  return whiteList.some((pattern: string) => isPathMatch(pattern, path))
}

router.beforeEach(async (to, from) => {
  NProgress.start()
  setPlayerSite(!!to.meta.portal)
  if (to.meta.portal) {
    if (!from.meta.portal) {
      ElMessage.closeAll()
      ElMessageBox.close()
      ElNotification.closeAll()
    }
    if (to.meta.player && !hasPlayerSession()) return '/portal'
    return to.meta.preview && !isPreview() ? '/portal' : true
  }
  const token = getToken()
  if (token) {
    to.meta.title && useSettingsStore().setTitle(to.meta.title as string)
    const isLock = useLockStore().isLock
    if (to.path === '/login') {
      NProgress.done()
      return { path: '/' }
    }
    if (isWhiteList(to.path)) {
      return true
    }
    if (isLock && to.path !== '/lock') {
      NProgress.done()
      return { path: '/lock' }
    }
    if (!isLock && to.path === '/lock') {
      NProgress.done()
      return { path: '/' }
    }
    if (usePermissionStore().initialized && to.path.startsWith('/maple/')) {
      // Preserve bookmarked links to the first thirteen pages of this same site.
      const destination = menuPath(to.path.slice('/maple'.length))
      if (destination !== to.path) return { path: destination, query: to.query, hash: to.hash, replace: true }
    }
    if (!usePermissionStore().initialized) {
      isRelogin.show = true
      try {
        // 拉取user_info信息
        await useUserStore().getInfo()
        isRelogin.show = false
        // 根据roles权限生成可访问的路由
        await usePermissionStore().generateRoutes()
        // 重新导航到目标路由，确保动态路由已注册
        return { path: to.path, hash: to.hash, query: to.query, replace: true }
      } catch (err) {
        isRelogin.show = false
        if (isPlayerSite() || getToken() !== token) return false
        await useUserStore().logOut().catch(() => {})
        if (isPlayerSite() || getToken()) return false
        ElMessage.error(err instanceof Error ? err.message : typeof err === 'string' ? err : '登录信息加载失败')
        return { path: '/' }
      }
    }
    return true
  } else {
    // 没有token
    if (isWhiteList(to.path)) {
      // 在免登录白名单，直接进入
      return true
    }
    NProgress.done()
    return { path: '/login', query: { redirect: to.fullPath } }
  }
})

router.afterEach(() => {
  setPlayerSite(!!router.currentRoute.value.meta.portal)
  NProgress.done()
})
