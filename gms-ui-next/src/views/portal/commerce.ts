import { failure, playerRequest, PlayerError, uniqueKey } from './api'

type Kind = 'TOPUP' | 'GIFT' | 'EXCHANGE' | 'MEMBER'
type OrderState = 'AWAITING_PAYMENT' | 'REVIEW' | 'PENDING_DELIVERY' | 'DELIVERED' | 'REJECTED' | 'CANCELLED'
export type Product = {
  id: number, kind: Kind, title: string, description: string, price: number, amount: number,
  durationDays: number, version: number, enabled?: boolean
}
export type Catalog = {
  characterId: number, balance: number, totalSponsor: number, membershipUntil: string | null, products: Product[]
}
export type Order = {
  orderNo: string, kind: Kind | 'CDK', title: string, characterId: number, price: number, amount: number,
  status: OrderState, createdAt: string, updatedAt: string, reason?: string | null, packageIds?: string | null
}
export type Action = { type: 'buy', product: Product } | { type: 'redeem', code: string }
  | { type: 'cancel' | 'deliver', order: Order }

export const pageSize = 10
const prefix = '/commerce'
export async function getCatalog(characterId: number, signal: AbortSignal) {
  const result = await playerRequest<Catalog>(prefix + '/catalog?characterId=' + characterId, { signal })
  if (result?.characterId !== characterId || !Array.isArray(result.products)) throw new PlayerError('unavailable')
  return result
}
export async function getOrders(characterId: number, page: number, signal: AbortSignal) {
  const result = await playerRequest<{ records: Order[], totalRow: number }>(
    prefix + '/orders?characterId=' + characterId + '&page=' + page + '&size=' + pageSize, { signal })
  if (!Array.isArray(result?.records) || !Number.isSafeInteger(result.totalRow)
    || result.records.some(order => order.characterId !== characterId)) throw new PlayerError('unavailable')
  return result
}

// Only opaque request IDs survive a reload. Never store the code or the request body.
export function retrySlot(accountId: number, cid: number, product?: Product) {
  const operation = product ? product.id + '.' + product.version : 'cdk'
  return ['bd.portal.retry', accountId, cid, operation].join('.')
}

export async function submitOrder(accountId: number, characterId: number, action: Action) {
  let slot = ''
  let key = ''
  let path: string
  let data: object
  if (action.type === 'buy' || action.type === 'redeem') {
    slot = retrySlot(accountId, characterId, action.type === 'buy' ? action.product : undefined)
    key = sessionStorage.getItem(slot) || uniqueKey()
    sessionStorage.setItem(slot, key)
    path = action.type === 'buy' ? '/orders' : '/cdk'
    data = action.type === 'buy'
      ? { characterId, productId: action.product.id, version: action.product.version, idempotencyKey: key }
      : { characterId, code: action.code, idempotencyKey: key }
  } else {
    if (action.order.characterId !== characterId) throw new PlayerError('denied')
    path = '/orders/' + encodeURIComponent(action.order.orderNo) + '/' + action.type
    data = {}
  }
  function clearRetry() {
    if (slot && sessionStorage.getItem(slot) === key) sessionStorage.removeItem(slot)
  }
  try {
    const order = await playerRequest<Order>(prefix + path, { data })
    if (!order?.orderNo || order.characterId !== characterId || !order.status) throw new PlayerError('unknown', true)
    clearRetry()
    return order
  } catch (e) {
    const error = failure(e)
    if (!error.uncertain && error.key !== 'expired') clearRetry()
    throw error
  }
}
