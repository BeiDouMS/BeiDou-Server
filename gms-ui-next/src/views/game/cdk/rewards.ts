export interface Item { id: number; qty: number; period: number }
export interface Rewards { nx: number; maple: number; meso: number; items: Item[] }
export const empty = (): Rewards => ({ nx: 0, maple: 0, meso: 0, items: [] })
export function whole(n: unknown, min = 0, max = 2147483647): n is number {
  return typeof n === 'number' && Number.isInteger(n) && n >= min && n <= max
}

// The schema contains only objects, an array and whole numbers. Count the original keys too,
// so JSON.parse cannot silently replace an earlier reward with a duplicate key.
export function parseRewards(raw: string): Rewards | undefined {
  if (raw.length > 16384 || /[.eE][+-]?\d/.test(raw.replace(/"(?:\\.|[^"\\])*"/g, ''))) return
  try {
    const root = JSON.parse(raw)
    if (!root || typeof root !== 'object' || Array.isArray(root) ||
      Object.keys(root).some(key => !['nx', 'maple', 'meso', 'items'].includes(key))) return
    const { nx = 0, maple = 0, meso = 0, items = [] } = root
    if (!whole(nx) || !whole(maple) || !whole(meso) || !Array.isArray(items) || items.length > 20) return
    let keys = Object.keys(root).length
    const entries: Item[] = []
    for (const row of items) {
      if (!row || typeof row !== 'object' || Object.keys(row).some(k => !['id', 'qty', 'period'].includes(k))) return
      keys += Object.keys(row).length
      const { id, qty = 1, period = 0 } = row
      if (!whole(id, 1000000, 4999999) || !whole(qty, 1, id < 2000000 ? 1 : 32767) || !whole(period)) return
      entries.push({ id, qty, period })
    }
    if ((raw.match(/"(?:\\.|[^"\\])*"\s*:/g) ?? []).length !== keys) return
    return { nx, maple, meso, items: entries }
  } catch {
    return
  }
}
