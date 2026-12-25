import request from '@maple/utils/request'

export interface Batch {
  id: string
  batchName: string
  rechargeAmount: number
  giftBagId: string
  totalCount: number
  usedCount: number
  maxExchange: number
  exchangeStart: string | null
  exchangeEnd: string | null
  remark: string
  enabled: number
  createBy: string
  createTime: string
}
export interface Bag {
  id: string
  name: string
  revision: string
  exchangeMode: 1 | 2
  exchangeStart: string | null
  exchangeEnd: string | null
}
export interface Code {
  id: string
  code: string
  exchangeCount: number
  maxExchange: number
  status: 0 | 1 | 2
}
export interface CreateBatch extends Pick<Batch, 'batchName' | 'rechargeAmount' | 'giftBagId' | 'maxExchange' |
  'exchangeStart' | 'exchangeEnd' | 'remark'> {
  count: number
  bagRevision: string
  rewardJson: string
}
interface Page<T> { rows: T[]; total: number }
const base = '/management/v1/cdk/'
function validId(id: unknown): id is string {
  return typeof id === 'string' && /^[1-9]\d{0,18}$/.test(id)
}
function checkPage<T extends { id: string }>(page: Page<T>, size: number) {
  if (!Array.isArray(page?.rows) || !Number.isSafeInteger(page.total) || page.total < page.rows.length ||
    page.rows.length > size || page.rows.some(row => !validId(row?.id))) throw new TypeError('Invalid page')
  return page
}
export async function listBatches(query: string, pageNo: number, signal: AbortSignal) {
  const data = await request.post<Page<Batch>>(base + 'list', { query, pageNo, pageSize: 20 }, { signal })
  return checkPage(data, 20)
}
export async function bagOptions(query: string, signal: AbortSignal) {
  const data = await request.post<Bag[]>(base + 'bags', { query }, { signal })
  if (!Array.isArray(data) || data.some(bag => !validId(bag?.id) || !/^[0-9a-f]{64}$/.test(bag.revision) ||
    typeof bag.name !== 'string' || ![1, 2].includes(bag.exchangeMode))) throw new TypeError('Invalid bags')
  return data
}
export async function createBatch(form: CreateBatch, requestId: string) {
  const result = await request.post<{ id: string }>(base + 'create', form, { requestId })
  if (!validId(result?.id)) throw new TypeError('Invalid batch')
  return result.id
}
export async function removeBatch(id: string, confirmation: string) {
  if (confirmation !== id || !validId(id) || await request.post(base + 'remove', { id, confirmation }) !== true) {
    throw new TypeError('Unconfirmed removal')
  }
}
export async function readCodes(batch: Batch, pageNo: number, download: boolean, signal: AbortSignal) {
  const data = await request.post<Page<Code>>(base + (download ? 'export' : 'codes'),
    download ? { id: batch.id } : { id: batch.id, pageNo, pageSize: 20 }, { signal })
  const { rows, total } = checkPage(data, download ? 10000 : 20)
  if (total !== batch.totalCount || (download && total !== rows.length) ||
    rows.some(row => !/^[0-9A-F]{20}$/.test(row.code) || ![0, 1, 2].includes(row.status))) {
    throw new TypeError('Invalid grant codes')
  }
  return rows
}
