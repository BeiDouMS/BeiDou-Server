// The integrated console and the isolated UI tests have independent game sessions.
let key = 'bd.admin.session'
export function useIntegratedSession() {
  key = 'bd.maple.session'
  revision++
}
let revision = 0
export const sessionRevision = () => revision
export const getToken = () => sessionStorage.getItem(key)
export function setToken(token?: string) {
  revision++
  if (token) sessionStorage.setItem(key, token)
  else sessionStorage.removeItem(key)
}
