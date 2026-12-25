import type * as helpers from '@/utils/ruoyi'

// 与 main.ts 和 plugins/index.ts 中注册的全局方法保持一致。
declare module 'vue' {
  interface ComponentCustomProperties {
    useDict: typeof import('@/utils/dict').useDict
    download: typeof import('@/utils/request').download
    parseTime: typeof helpers.parseTime
    resetForm: typeof helpers.resetForm
    handleTree: typeof helpers.handleTree
    addDateRange: typeof helpers.addDateRange
    getConfigKey: typeof import('@/api/system/config').getConfigKey
    selectDictLabel: typeof helpers.selectDictLabel
    selectDictLabels: typeof helpers.selectDictLabels
    $tab: typeof import('@/plugins/tab').default
    $auth: typeof import('@/plugins/auth').default
    $cache: typeof import('@/plugins/cache').default
    $modal: typeof import('@/plugins/modal').default
    $download: typeof import('@/plugins/download').default
  }
}

declare module 'vue-router' {
  interface RouteMeta {
    activeMenu?: string
    link?: string
    title?: string
    portal?: boolean
    player?: boolean
    preview?: boolean
  }
}
