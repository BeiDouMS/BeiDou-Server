import request from '@maple/utils/request'

export const categories = [
  [-1, 'worn'], [1, 'equipment'], [2, 'use'], [3, 'setup'], [4, 'etc'], [5, 'cash']
] as const
export type Category = typeof categories[number][0]
export const attributes = [
  'upgradeSlots', 'level', 'vicious', 'itemLevel', 'itemExp',
  'str', 'dex', 'int', 'luk', 'hp', 'mp', 'pAtk', 'mAtk', 'pDef', 'mDef',
  'acc', 'avoid', 'hands', 'speed', 'jump'
] as const
export type Attribute = typeof attributes[number]
export type Stats = Record<Attribute, number>
export type Equipment = Stats & { locked: number; ringId: number }
export interface Character { characterId: number; characterName: string; world: number; online: boolean }
export interface Item {
  id: string; characterId: number; itemId: number; itemName: string; inventoryType: Category
  position: number; quantity: number; owner: string; petId: number; flag: number
  expiration: number; expirationRaw: string; giftFrom: string; revision: string
  editable: boolean; removable: boolean; equipment: Equipment | null
}

export type Operation = 'view' | 'edit' | 'equipment' | 'remove'
export type Change = { action: 'remove' } | { action: 'edit'; quantity: number; expiration: number }
  | { action: 'equipment'; equipment: Stats; expiration: number }
const base = '/management/v1/inventory/'
const positive = (n: number) => Number.isInteger(n) && n > 0 && n <= 2147483647

export async function characters(query: { characterId?: number; characterName: string }, page: number, signal: AbortSignal) {
  const data = await request.get<{ records: Character[]; total: number }>(base + 'characters',
    { params: { ...query, page, pageSize: 10 }, signal })
  if (!Array.isArray(data?.records) || !Number.isSafeInteger(data.total) || data.total < data.records.length ||
    data.records.length > 10 || data.records.some(c => !positive(c?.characterId) || typeof c.online !== 'boolean' ||
      !Number.isInteger(c.world) || typeof c.characterName !== 'string' || !c.characterName.trim())) {
    throw new Error('Invalid character list')
  }
  return data
}

export async function inventory(characterId: number, inventoryType: Category, signal: AbortSignal) {
  const data = await request.get<{ online: boolean; items: Item[] }>(base + 'items',
    { params: { characterId, inventoryType }, signal })
  if (!Array.isArray(data?.items) || typeof data.online !== 'boolean' || data.items.length > 1000 ||
    data.items.some(row => !row || row.characterId !== characterId || row.inventoryType !== inventoryType ||
      !positive(row.itemId) || typeof row.id !== 'string' || !/^[1-9]\d{0,18}$/.test(row.id) ||
      !Number.isSafeInteger(row.expiration) || !Number.isInteger(row.quantity) || !Number.isInteger(row.position) ||
      typeof row.revision !== 'string' || !row.revision || typeof row.editable !== 'boolean' ||
      typeof row.removable !== 'boolean' || (row.equipment && attributes.some(key => !Number.isInteger(row.equipment![key])))) ||
    new Set(data.items.map(row => row.id)).size !== data.items.length) throw new Error('Invalid inventory data')
  return data
}

export async function update(item: Item, change: Change) {
  const { action, ...values } = change
  const ok = await request.post<boolean>(base + action, {
    characterId: item.characterId, id: item.id, revision: item.revision, ...values
  })
  if (ok !== true) throw new Error('Unconfirmed inventory operation')
}

export function expirationText(item: Item, locale: string, permanent: string) {
  if (item.expiration === -1) return item.expirationRaw === '9223372036854775807' || item.expirationRaw === '-1'
    ? permanent : item.expirationRaw
  const date = new Date(item.expiration)
  return isNaN(date.valueOf()) ? item.expirationRaw : date.toLocaleString(locale, { hour12: false })
}
