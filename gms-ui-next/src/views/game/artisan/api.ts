import request from '@maple/utils/request'

export type Settlement = {
  retryable?: boolean, selectedOnEntry: boolean, pityBefore?: number, pityAfter?: number,
  settlementId: string, characterId: number, accountId: number, boss: string, createdAt: string,
  status: 'PENDING' | 'SETTLED', result?: string | null, operatorId?: number | null, reason?: string | null
}
type Hunt = { id: string, name: string }
export type Snapshot = {
  characterId: number, accountId: number, name: string, tier: number, step: number, target: string,
  daily: number, weekly: number, boxes: number, contracts: number, energy: number,
  tickets: number, leaves: number, credit: number, upgrade: number, forge: number, seal: number, star: number,
  bosses: (Hunt & { miss: number, material: number, papers: number, learned: boolean, locked: boolean, today: boolean })[]
}
export type Rules = {
  enabled: boolean, dailyLimit: number, weeklyLimit: number, boxes: number, contracts: number, reset: string,
  bosses: (Hunt & { family: number, chance: number, pity: number })[],
  forge: { tier: number, tickets: number, leaves: number, credit: number }[],
  weapon: { step: number, level: number, upgrade: number, forge: number, seal: number,
    credit: number, energy: number, permille: number }[]
}
export type Simulation = { days: number, party: boolean, weeksD: number[], weeksW: number[] }

const base = '/management/v1/artisan/'
export const getRules = (signal: AbortSignal) => request.get<Rules>(base + 'rules', { signal })
export const getSnapshot = (characterId: number, signal: AbortSignal) =>
  request.get<Snapshot>(base + 'snapshot', { params: { characterId }, signal })
export const getAudit = (characterId: number, signal: AbortSignal) =>
  request.get<Settlement[]>(base + 'audit', { params: { characterId, limit: 50 }, signal })
export const simulate = (days: number, party: boolean, signal: AbortSignal) =>
  request.get<Simulation>(base + 'simulate', { params: { days, party }, signal })
export const retrySettlement = (settlementId: string, reason: string, signal: AbortSignal) =>
  request.post<Settlement>(base + 'retry', { settlementId, reason }, { signal })
