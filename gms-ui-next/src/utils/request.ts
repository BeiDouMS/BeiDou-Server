import axios, { type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import { i18n, translate } from '@maple/locales'
import { getToken, sessionRevision } from './auth'
import { isOriginRejection } from './origin'

const client = axios.create({
  baseURL: import.meta.env.VITE_API_BASE || (import.meta.env.DEV ? '/api' : '/'),
  timeout: 15000
})
type Envelope<T> = { code: number, data: T, message?: string, responseId?: string }
type Options = Pick<AxiosRequestConfig, 'params' | 'signal' | 'timeout'> & { candidate?: string; requestId?: string }
// In the RuoYi shell the two credentials are routed to separate authentication layers.
let gateway: { baseURL: string, session: () => string | undefined, expired: () => void } | undefined
export function useManagementGateway(baseURL: string, session: () => string | undefined, expired: () => void) {
  gateway = { baseURL, session, expired }
}
let expire = () => {}
export function onExpired(callback: () => void) { expire = callback }
let onPlayerSite = false
export function setPlayerSite(active: boolean) { onPlayerSite = active }
export function isPlayerSite() { return onPlayerSite }

function fail(message: string): never {
  if (!onPlayerSite) ElMessage.error({ message, grouping: true })
  throw new Error(message)
}

export function requestId() {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  bytes[6] = (bytes[6] & 15) | 64
  bytes[8] = (bytes[8] & 63) | 128
  const s = Array.from(bytes, n => n.toString(16).padStart(2, '0')).join('')
  return [s.slice(0, 8), s.slice(8, 12), s.slice(12, 16), s.slice(16, 20), s.slice(20)].join('-')
}

async function send<T>(method: string, url: string, data?: unknown, options?: Options, binary = false, raw = false): Promise<T> {
  const outerSession = gateway?.session()
  if (gateway && !outerSession) {
    gateway.expired()
    return fail(translate('expired'))
  }
  const token = getToken()
  // Only commit a newly issued token after /info has verified its administrator.
  const bearer = options?.candidate || token
  const revision = sessionRevision()
  function assertSession() {
    if (options?.signal?.aborted || revision !== sessionRevision() || token !== getToken() || outerSession !== gateway?.session()) throw new Error('Stale session')
  }
  function unauthorized(): never {
    if (token) expire()
    return fail(translate(token ? 'expired' : 'forbidden'))
  }
  const body = raw || data == null || data instanceof FormData ? data : { requestId: options?.requestId ?? requestId(), data }
  const response = await client.request<Envelope<T> | Blob>({
    params: options?.params, signal: options?.signal, url, method, data: body, responseType: binary ? 'blob' : 'json',
    ...(options?.timeout && { timeout: options.timeout }),
    ...(gateway && { baseURL: gateway.baseURL }),
    headers: {
      'Accept-Language': i18n.global.locale.value,
      ...(outerSession && { Authorization: 'Bearer ' + outerSession }),
      ...(bearer && { [gateway ? 'X-Game-Authorization' : 'Authorization']: 'Bearer ' + bearer })
    }
  }).catch(error => {
    assertSession()
    if (axios.isCancel(error)) throw error
    if (error.response?.status === 401) return unauthorized()
    if (error.response?.status === 403) {
      return fail(translate(isOriginRejection(error.response.data) ? 'originRejected' : 'forbidden'))
    }
    return fail(error.response?.data?.message || translate(error.response ? 'failed' : 'network'))
  })
  assertSession()
  let result = response.data
  // Never save a permission denial or expired session as an exported configuration.
  if (result instanceof Blob && result.type.includes('json')) {
    result = JSON.parse(await result.text()) as Envelope<T>
    assertSession()
  }
  if (result instanceof Blob) {
    if (onPlayerSite) throw new Error('Inactive admin view')
    return result as T
  }
  // The outer RuoYi envelope uses msg. Game sessions use HTTP 401 or message.
  if (gateway && result?.code === 401 && 'msg' in result) {
    gateway.expired()
    return fail(translate('expired'))
  }
  if (result?.code === 401) return unauthorized()
  if (result?.code === 403) return fail(translate('forbidden'))
  if (result?.code !== 20000) return fail(result?.message || translate('failed'))
  if (onPlayerSite && url !== '/account/v1/info') throw new Error('Inactive admin view')
  return result.data
}

export default {
  get: <T>(url: string, options?: Options) => send<T>('GET', url, undefined, options),
  post: <T>(url: string, data: unknown, options?: Options) => send<T>('POST', url, data, options),
  put: <T>(url: string, data: unknown, options?: Options) => send<T>('PUT', url, data, options),
  postRaw: <T>(url: string, data: unknown, options?: Options) => send<T>('POST', url, data, options, false, true),
  delete: <T>(url: string, options?: Options) => send<T>('DELETE', url, undefined, options),
  download: (url: string, options?: Options) => send<Blob>('GET', url, undefined, options, true)
}
