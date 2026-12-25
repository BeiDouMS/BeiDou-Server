// Old Arco uses createWebHistory. Never pass the new session through a link.
const base = import.meta.env.VITE_LEGACY_BASE || (import.meta.env.DEV ? 'http://localhost:8787' : location.origin)
export const deepLinks = import.meta.env.VITE_LEGACY_HISTORY === 'true'
  || (import.meta.env.DEV && import.meta.env.VITE_LEGACY_HISTORY !== 'false')
export function legacyUrl(path: string) {
  const url = new URL(base, location.origin)
  if (!/^https?:$/.test(url.protocol) || !/^\/[a-zA-Z0-9/]*$/.test(path)) throw new Error('legacyUrl')
  // Spring's default static hosting only exposes the old root. Deep links require history fallback.
  url.pathname = url.pathname.replace(/\/$/, '') + (deepLinks ? path : '/')
  url.search = ''
  url.hash = ''
  return url.href
}
