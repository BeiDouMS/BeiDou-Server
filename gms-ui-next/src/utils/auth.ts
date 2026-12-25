const key = 'bd.admin.session'
let revision = 0
export const sessionRevision = () => revision
export const getToken = () => sessionStorage.getItem(key)
export function setToken(token?: string) {
  revision++
  if (token) sessionStorage.setItem(key, token)
  else sessionStorage.removeItem(key)
}
