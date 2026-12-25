import request from '@maple/utils/request'

export interface BagFields {
  name: string
  remark: string
  sponsorPrice: number
  exchangeMode: 1 | 2
  exchangeStart: string | null
  exchangeEnd: string | null
  rewardJson: string
}

export interface GiftBag extends Omit<BagFields, 'rewardJson'> {
  id: number
  revision: string
  enabled: 0 | 1
  rewardJson: string | null
  batches: number
  products: number
  published: number
}
export type BagAction = { kind: 'create' } | { kind: 'view' | 'edit' | 'toggle' | 'remove'; row: GiftBag }
type Ref = Pick<GiftBag, 'id' | 'revision'>
export type Change = { kind: 'create'; data: BagFields } | { kind: 'edit'; data: BagFields & Ref } |
  { kind: 'toggle'; data: Ref & Pick<GiftBag, 'enabled'> } | { kind: 'remove'; data: Ref }
export interface BagQuery { page: number; size: number; search: string; enabled?: 0 | 1 }

const path = '/management/v1/giftbags/'
const count = (n: number) => Number.isSafeInteger(n) && n >= 0

export async function listBags(params: BagQuery, signal: AbortSignal) {
  const data = await request.get<{ records: GiftBag[]; totalRow: number }>(path + 'list', { params, signal })
  if (!count(data?.totalRow) || !Array.isArray(data?.records) ||
    data.records.length > Math.min(params.size, data.totalRow) ||
    data.records.some(row => !row || !count(row.id) || !row.id ||
      typeof row.revision !== 'string' || !row.revision || typeof row.name !== 'string' ||
      typeof row.remark !== 'string' || ![0, 1].includes(row.enabled) || ![1, 2].includes(row.exchangeMode) ||
      (row.rewardJson !== null && typeof row.rewardJson !== 'string') ||
      !count(row.batches) || !count(row.products) || !count(row.published) || row.published > row.products)) {
    throw new TypeError('Invalid gift bag list')
  }
  return data
}

export async function changeBag(change: Change) {
  const id = await request.post<number>(path + change.kind, change.data)
  if (!count(id) || !id || (change.kind !== 'create' && change.data.id !== id)) {
    throw new TypeError('Invalid gift bag result')
  }
  return id
}

export function lockedRewards(row: GiftBag) {
  return row.batches > 0 || row.published > 0
}
export function canChange(row: GiftBag, kind: BagAction['kind']) {
  if (kind === 'remove') return !row.products && !row.batches
  if (kind === 'toggle') return !row.enabled || !lockedRewards(row)
  return true
}
