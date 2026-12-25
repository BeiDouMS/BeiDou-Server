const LOCK_KEY = 'screen-lock'
const LOCK_PATH_KEY = 'screen-lock-path'

interface LockState {
  isLock: boolean
  lockPath: string
}

export const useLockStore = defineStore('lock', {
  state: (): LockState => ({
    isLock: JSON.parse(sessionStorage.getItem(LOCK_KEY) || 'false'),
    lockPath: sessionStorage.getItem(LOCK_PATH_KEY) || '/index'
  }),
  actions: {
    // 锁定屏幕，同时记录当前路径
    lockScreen(currentPath: string) {
      this.lockPath = currentPath || '/index'
      sessionStorage.setItem(LOCK_PATH_KEY, this.lockPath)
      this.isLock = true
      sessionStorage.setItem(LOCK_KEY, 'true')
    },
    // 解锁屏幕，清除路径
    unlockScreen() {
      this.isLock = false
      sessionStorage.setItem(LOCK_KEY, 'false')
      this.lockPath = '/index'
      sessionStorage.setItem(LOCK_PATH_KEY, '/index')
    }
  }
})

export default useLockStore
