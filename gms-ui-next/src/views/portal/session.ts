// UI demo state only. Never use this value for authorization or send it to an API.
const key = 'bd.portal.preview'
export const isPreview = () => sessionStorage.getItem(key) === 'demo'
export const startPreview = () => sessionStorage.setItem(key, 'demo')
export const endPreview = () => sessionStorage.removeItem(key)

export type PlayerSession = { token: string, expiresAt: number }
const playerKey = 'bd.portal.session'

function valid(session: PlayerSession | null): session is PlayerSession {
  return !!session && typeof session.token === 'string' && !!session.token.trim()
    && Number.isSafeInteger(session.expiresAt) && session.expiresAt > Date.now()
}

export function playerSession(): PlayerSession | null {
  const stored = sessionStorage.getItem(playerKey)
  if (!stored) return null
  try {
    const session: PlayerSession = JSON.parse(stored)
    if (valid(session)) return session
  } catch { /* Discard a damaged local session. */ }
  sessionStorage.removeItem(playerKey)
  return null
}

export function hasPlayerSession(): boolean {
  return playerSession() !== null
}

export function savePlayerSession(session: PlayerSession) {
  if (!valid(session)) throw new Error('Invalid player session')
  sessionStorage.setItem(playerKey, JSON.stringify({ token: session.token, expiresAt: session.expiresAt }))
}

export function clearPlayerSession(token: string) {
  if (playerSession()?.token === token) sessionStorage.removeItem(playerKey)
}
