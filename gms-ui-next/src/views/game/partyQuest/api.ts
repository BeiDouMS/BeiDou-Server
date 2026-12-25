import request from '@maple/utils/request'

export interface Chain {
  chainKey: string
  nameZh: string
  entryMap: number | null
  stageCount: number
  stageMaps: number[]
  bossMobs: number[]
  hasBoss: boolean
  timeLimitMin: number
  rewardNpc: string
  rewardItems: number[]
  dailyLimit: number
  enabled: boolean
  remark?: string | null
}

export interface VisitFilter {
  chainKey?: string
  cid?: number
  name?: string
  eventType?: string
}

export interface Visit {
  id: number | string
  worldId: number
  channelId: number
  chainKey: string
  characterId: number
  characterName: string | null
  eventType: string
  durationMs: number
  detail: string | null
  eventAt: number | string
}

export interface Target {
  level: string
  name: string
  size: string
  note: string
  status: string
}

export function getChains() {
  return request.get<Chain[]>('/partyQuest/v1/getChains')
}

// setConfig replaces the remark, so a partial config must never be posted.
export function setConfig(config: Pick<Chain, 'chainKey' | 'dailyLimit' | 'enabled'> & { remark: string }) {
  return request.post<boolean>('/partyQuest/v1/setConfig', config)
}

export function getVisits(query: VisitFilter & { offset: number; limit: number }) {
  return request.post<Visit[]>('/partyQuest/v1/getVisits', query)
}

export function getTargets() {
  return request.get<Target[]>('/partyQuest/v1/getTargetList')
}
