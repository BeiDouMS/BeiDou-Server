import { router } from '@maple/router'
import { i18n } from '@maple/locales'
import { isOriginRejection } from '@maple/utils/origin'
import { clearPlayerSession, playerSession, type PlayerSession } from './session'

export type Account = { id: number, name: string, nick?: string }
export type Hero = {
  id: number, name: string, level: number, world: number, worldName: string, job: number, jobName: string,
  map: number, hp: number, mp: number, maxHp: number, maxMp: number, meso: number, exp: number, fame: number
}
export type Item = {
  id: number, slot: number, type: number, quantity: number, name: string, upgradeSlots?: number,
  str?: number, dex?: number, intelligence?: number, luk?: number, watk?: number, matk?: number
}
export type Inventory = { inventory: Item[], equipment: Item[] }
export type Progress = { questsCompleted: number, questsActive: number, partyVisits: number, partyCompletions: number }
export type Article = { id: number, category: string, title: string, body: string, locale: string, updatedAt: string }

export class PlayerError extends Error {
  constructor(public key: string, public uncertain = false, public detail = '') {
    super(key)
  }
}

export function failure(error: unknown) {
  return error instanceof PlayerError ? error : new PlayerError('unavailable')
}

export function uniqueKey() {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  bytes[6] = (bytes[6] & 15) | 64
  bytes[8] = (bytes[8] & 63) | 128
  const hex = Array.from(bytes, n => n.toString(16).padStart(2, '0')).join('')
  return [hex.slice(0, 8), hex.slice(8, 12), hex.slice(12, 16), hex.slice(16, 20), hex.slice(20)].join('-')
}

const base = (import.meta.env.VITE_API_BASE || (import.meta.env.DEV ? '/api' : '/')).replace(/\/+$/, '') + '/portal/v1'
type Options = { data?: object, signal?: AbortSignal, anonymous?: boolean }
type ResponseBody<T> = { code: number, message?: string, data: T }

export function expireSession(token?: string) {
  if (token) clearPlayerSession(token)
  if (!playerSession() && router.currentRoute.value.meta.player) {
    void router.replace({ path: '/portal', query: { expired: '1' } })
  }
}

// Public articles, player credentials and the admin session must not share interceptors.
export async function playerRequest<T>(path: string, { data, signal, anonymous = false }: Options = {}): Promise<T> {
  const token = anonymous ? undefined : playerSession()?.token
  if (!anonymous && !token) {
    expireSession()
    throw new PlayerError('expired')
  }
  const controller = new AbortController()
  const abort = () => controller.abort()
  if (signal?.aborted) abort()
  signal?.addEventListener('abort', abort, { once: true })
  const timer = window.setTimeout(abort, 15000)
  try {
    const response = await fetch(base + path, {
      method: data ? 'POST' : 'GET', credentials: 'omit', redirect: 'error', cache: 'no-store',
      headers: {
        'Accept-Language': i18n.global.locale.value,
        ...(token && { Authorization: 'Bearer ' + token }),
        ...(data && { 'Content-Type': 'application/json' })
      },
      signal: controller.signal,
      body: data ? JSON.stringify({ requestId: uniqueKey(), data }) : undefined
    })
    // Read a rejected response only once. The CORS filter returns plain text.
    const rejection = response.status === 403 ? await response.text().catch(() => '') : undefined
    const result: ResponseBody<T> | null = rejection === undefined ? await response.json().catch(() => null) : null
    if (token && playerSession()?.token !== token) {
      expireSession(token)
      throw new PlayerError('expired')
    }
    if (response.status === 401 || result?.code === 401) {
      if (token) expireSession(token)
      throw new PlayerError(token ? 'expired' : 'loginFailed')
    }
    if (isOriginRejection(rejection)) throw new PlayerError('originRejected')
    if (response.status === 403 || result?.code === 403) throw new PlayerError('denied')
    if (!response.ok || result?.code !== 20000) {
      // The v1 exception handler also uses 40000 for unclassified runtime failures.
      // Only a known, explicit rejection permits the next submission to get a fresh key.
      const rejected = result && [400, 404, 409, 422, 429, 40001, 40002, 40004].includes(result.code)
      const uncertain = response.status >= 500 || response.status === 408 || !rejected
      const detail = !uncertain && typeof result?.message === 'string' ? result.message.slice(0, 180) : ''
      throw new PlayerError('unavailable', uncertain, detail)
    }
    return result.data
  } catch (error) {
    if (error instanceof PlayerError) throw error
    throw new PlayerError('networkError', true)
  } finally {
    clearTimeout(timer)
    signal?.removeEventListener('abort', abort)
  }
}

export const login = (username: string, password: string, signal: AbortSignal) =>
  playerRequest<PlayerSession>('/auth/login', { data: { username, password }, anonymous: true, signal })
export const logout = () => playerRequest<boolean>('/auth/logout', { data: {} })
export const me = (signal: AbortSignal) => playerRequest<Account>('/me', { signal })
export const heroes = (signal: AbortSignal) => playerRequest<Hero[]>('/characters', { signal })
export const hero = (id: number, signal: AbortSignal) => playerRequest<Hero>('/characters/' + id, { signal })
export const inventory = (id: number, signal: AbortSignal) =>
  playerRequest<Inventory>('/characters/' + id + '/inventory', { signal })
export const progress = (id: number, signal: AbortSignal) =>
  playerRequest<Progress>('/characters/' + id + '/progress', { signal })
export function articles(category: string, locale: string, signal: AbortSignal) {
  const params = new URLSearchParams({ category, locale })
  return playerRequest<Article[]>('/public/articles?' + params, { anonymous: true, signal })
}
