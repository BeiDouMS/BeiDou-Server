export const currencies = ['nx', 'maple', 'meso'] as const
export const itemFields = ['id', 'qty', 'period'] as const
export type Currency = typeof currencies[number]
type Stack = Record<typeof itemFields[number], number>
export type Reward = Record<Currency, number> & { items: Stack[] }
export const emptyReward = (): Reward => ({ nx: 0, maple: 0, meso: 0, items: [] })
export const amount = (value: string) => /^\d+$/.test(value) && Number(value) <= 2147483647 ? Number(value) : null

function unsigned(value: unknown, fallback = 0): number {
  if (value === undefined) return fallback
  return typeof value === 'number' && Number.isInteger(value) && value >= 0 && value <= 2147483647 ? value : -1
}

function fields(value: unknown, names: readonly string[]): value is Record<string, unknown> {
  return !!value && typeof value === 'object' && !Array.isArray(value) &&
    Object.keys(value).every(key => names.includes(key))
}

// The accepted JSON has no string values. Counting field labels detects duplicate keys lost by JSON.parse.
export function parseReward(json: string, allowEmpty = false): Reward | undefined {
  if (!json || json.length > 16384) return
  try {
    const raw: unknown = JSON.parse(json)
    if (!fields(raw, [...currencies, 'items'])) return
    const entries = raw.items === undefined ? [] : raw.items
    if (!Array.isArray(entries) || entries.length > 20) return
    const result = emptyReward()
    let labels = Object.keys(raw).length
    for (const key of currencies) {
      const value = unsigned(raw[key])
      if (value < 0) return
      result[key] = value
    }
    for (const entry of entries) {
      if (!fields(entry, itemFields)) return
      labels += Object.keys(entry).length
      const id = unsigned(entry.id)
      const qty = unsigned(entry.qty, 1)
      const period = unsigned(entry.period)
      if (id < 1000000 || id >= 5000000 || qty < 1 || qty > (id < 2000000 ? 1 : 32767) || period < 0) return
      result.items.push({ id, qty, period })
    }
    const numbers = json.replace(/"(?:\\.|[^"\\])*"\s*:/g, () => { labels--; return '' })
    if (labels || /[^\s0-9,\[\]{}]/.test(numbers)) return
    if (allowEmpty || result.items.length || currencies.some(key => result[key] > 0)) return result
  } catch { return }
}
