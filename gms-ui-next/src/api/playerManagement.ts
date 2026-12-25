import request from '@/utils/request'

export interface OnlinePlayer {
  id: number
  world: number
  name: string
  map: number
  job: number
  jobName: string
  level: number
  gm: number
}
export interface PlayerFilters { id?: number; name?: string; map?: number }
export type Target = { scope: 'all' } | { scope: 'one'; player: OnlinePlayer }
export const kinds = [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 11, 12] as const
export type Kind = typeof kinds[number]
export const stats = ['str', 'dex', 'int', 'luk', 'hp', 'mp', 'pAtk', 'mAtk', 'pDef', 'mDef',
  'acc', 'avoid', 'hands', 'speed', 'jump', 'upgradeSlot', 'expire'] as const
export type Stat = typeof stats[number]
export type Equipment = Record<Stat, number>
export type Grant = { playerId: number; worldId?: number; player?: string } & (
  | { type: 0 | 1 | 2 | 3 | 4 | 11 | 12; quantity: number }
  | { type: 5; id: number; quantity: number }
  | ({ type: 6; id: number } & Equipment)
  | { type: 7 | 8 | 9; rate: number }
)

export function integer(value: string, min: number, max = 2147483647) {
  const n = Number(value)
  return /^-?\d+$/.test(value) && Number.isSafeInteger(n) && n >= min && n <= max
}

export async function players(pageNo: number, pageSize: number, query: PlayerFilters, signal: AbortSignal) {
  const page = await request.post<{ records: OnlinePlayer[]; totalRow: number | string }>(
    '/character/v1/online/list', { ...query, pageNo, pageSize, world: 0 }, { signal })
  const totalRow = Number(page?.totalRow)
  // Player ID 0 switches the legacy endpoint to ALL worlds. Never let it come from a row.
  if (!Array.isArray(page?.records) || !integer(String(page.totalRow), 0) || page.records.length > pageSize ||
    page.records.length > totalRow || page.records.some(row => !row || row.world !== 0 ||
      !Number.isInteger(row.id) || row.id < 1 || row.id > 2147483647 || typeof row.name !== 'string' ||
      !row.name.trim() || ![row.map, row.job, row.level, row.gm].every(Number.isInteger))) {
    throw new TypeError('Invalid online player page')
  }
  return { records: page.records, totalRow }
}

export async function equipmentDefaults(id: number, signal: AbortSignal) {
  const data = await request.post<Record<string, unknown>>('/common/v1/getEquipmentInfoByItemId', { id }, { signal })
  const values = {} as Record<Stat, string>
  for (const key of stats) {
    // Jackson serializes getPAtk as patk, while the grant DTO explicitly requests pAtk.
    const value = data[key] ?? data[key.toLowerCase()]
    if (typeof value !== 'number' || !Number.isSafeInteger(value)) throw new TypeError('Invalid equipment template')
    // The template can contain an absolute timestamp. gainEquip expects a relative duration in minutes.
    values[key] = key === 'expire' && value > 0 ? '' : String(value)
  }
  return values
}

export async function submitGrant(grant: Grant) {
  // GiveController returns ResultBody.success() without a per-player delivery receipt.
  const result = await request.post<unknown>('/give/v1/resource', grant)
  if (result != null) throw new TypeError('Unexpected grant response')
}
