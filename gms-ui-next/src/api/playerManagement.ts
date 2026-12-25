import request, { requestId } from '@maple/utils/request'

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

export type GrantReceipt = {
  requestId: string
  state: 'PROCESSING' | 'ACCEPTED' | 'UNKNOWN' | 'CHECKED'
  grant: Grant
}

function validateReceipt(receipt: GrantReceipt): GrantReceipt {
  const g = receipt?.grant
  if (!/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/.test(receipt?.requestId) ||
    !['PROCESSING', 'ACCEPTED', 'UNKNOWN', 'CHECKED'].includes(receipt.state) ||
    !g || !kinds.includes(g.type) || !Number.isInteger(g.playerId) || g.playerId < 0 ||
    (g.playerId > 0 && (typeof g.player !== 'string' || !g.player.trim()))) {
    throw new TypeError('Invalid grant receipt')
  }
  return receipt
}

export async function latestGrant() {
  const data = await request.get<GrantReceipt | null>('/management/v1/grants/latest')
  return data === null ? null : validateReceipt(data)
}

export async function submitGrant(grant: Grant, previous: string) {
  const id = requestId()
  const receipt = validateReceipt(await request.post<GrantReceipt>(
    '/management/v1/grants', { previous, grant }, { requestId: id }))
  const echoed = receipt.grant as Record<string, unknown>
  // The DTO stores rates as Java floats and may include nulls for unused fields.
  const same = Object.entries(grant).every(([key, value]) =>
    key === 'rate' ? typeof value === 'number' && typeof echoed[key] === 'number' && Math.fround(echoed[key]) === Math.fround(value)
      : echoed[key] === value)
  if (!same || receipt.requestId !== id || receipt.state === 'CHECKED') throw new TypeError('Unmatched grant receipt')
  return receipt
}

export async function checkGrant(requestId: string) {
  const value = validateReceipt(await request.post<GrantReceipt>('/management/v1/grants/check', { requestId }))
  if (value.requestId !== requestId || value.state !== 'CHECKED') throw new TypeError('Grant not checked')
  return value
}
