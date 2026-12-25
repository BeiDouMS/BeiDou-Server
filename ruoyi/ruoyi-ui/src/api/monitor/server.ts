import request from '@/utils/request'
import type { ServerMonitor } from '@/types/api/monitor/server'
import type { AjaxResult } from '@/types'

// 获取服务信息
export function getServer(): Promise<AjaxResult<ServerMonitor>> {
  return request({
    url: '/monitor/server',
    method: 'get'
  })
}
