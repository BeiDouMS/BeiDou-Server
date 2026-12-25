// Isolated per tab. Player and game sessions use different keys and credentials.
const TokenKey = 'bd.ruoyi.session'
export function getToken(): string | undefined {
  return sessionStorage.getItem(TokenKey) || undefined
}
export function setToken(token: string) {
  sessionStorage.removeItem('bd.maple.session')
  sessionStorage.setItem(TokenKey, token)
}
export function removeToken() {
  sessionStorage.removeItem(TokenKey)
  sessionStorage.removeItem('bd.maple.session')
}
