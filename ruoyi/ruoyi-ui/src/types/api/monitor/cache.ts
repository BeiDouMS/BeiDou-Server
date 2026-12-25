/** 缓存条目 */
export interface SysCache {
  /** 缓存名称 */
  cacheName?: string;
  /** 缓存键名 */
  cacheKey?: string;
  /** 缓存内容 */
  cacheValue?: string;
  /** 备注 */
  remark?: string;
}

/** Redis INFO 根据运行平台与版本提供不同字段。 */
export interface CacheMonitor {
  info?: Record<string, string | undefined>
  dbSize?: number
  commandStats?: { name: string; value: string }[]
}
