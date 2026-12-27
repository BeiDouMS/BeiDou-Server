// Numeric fields shared with S9 SkillFieldMeta and batchUpdate. Keep unknown
// legacy fields intact. A missing field cannot be created by a balance change.
export type Scheme = { id: number; name: string; active: number; locked?: number; kind: 'CLIENT_BASELINE' | 'EDITABLE'; baselineId?: number }
export type Entries = Record<number, Record<number, Record<string, number>>>
export type Diff = Record<number, Record<number, Record<string, [number | null, number | null]>>>
export type Change = { skillId: number; level: number; field: string; before: number; after: number }
export type Mode = 'percent' | 'add' | 'set'
export type Adjustment = { field: string; first: string; last: string; mode: Mode; value: string }
export const limit = 2000
export const maxLevel = 255
const max = 2147483647
const min = -2147483648
const bounds: Record<string, [number, number]> = {
  damage: [0, max], fixdamage: [0, max], attackCount: [1, 15], mobCount: [1, 15],
  bulletCount: [0, 15], bulletConsume: [0, 32767], hpCon: [0, 32767], mpCon: [0, 32767],
  time: [-1, max], cooltime: [0, 32767], matk: [-32768, 32767], watk: [-32768, 32767],
  x: [min, max], y: [min, max]
}
export const fieldRange = (key: string) => Object.hasOwn(bounds, key) ? bounds[key] : undefined
// For these two templates the projectile count supplies the hit count
// when attackCount isn't present in that level's actual fields.
export function hitCountFromBullets(skillId: number, fields?: Record<string, number>) {
  return (skillId === 23001000 || skillId === 23101000 || skillId === 5321012) && !integer(fields?.attackCount)
}
function allowedValue(skillId: number, fields: Record<string, number> | undefined, field: string, value: number) {
  const range = fieldRange(field)
  return !!range && integer(value) && value >= range[0] && value <= range[1] &&
    !(field === 'bulletCount' && value === 0 && hitCountFromBullets(skillId,fields))
}

export const writable = (row?: Scheme) => row?.kind === 'EDITABLE' && row.active === 0 && (row.locked ?? 0) === 0
const integer = (n: unknown): n is number => typeof n === 'number' && Number.isInteger(n) && n >= min && n <= max
function parse(text: string) {
  return /^[+-]?\d+$/.test(text.trim()) ? Number(text.trim()) : NaN
}
function change(before: number, mode: Mode, amount: number) {
  if (mode === 'set') return amount
  if (mode === 'add') return before + amount
  // Round the resulting value to the nearest integer, including negative halves.
  const product = BigInt(before) * BigInt(100 + amount)
  return Number((product + (product < 0n ? -50n : 50n)) / 100n)
}

export function risks(row: Change) {
  const { before, after, field } = row
  return {
    special: field === 'x' || field === 'y' || (field === 'time' && (before === -1 || after === -1)),
    zero: after === 0,
    reversal: before * after < 0,
    large: Math.abs(after - before) * 2 >= Math.abs(before)
  }
}
export function risky(row: Change) { return Object.values(risks(row)).some(Boolean) }

export function buildPlan(entries: Entries, ids: number[], spec: Adjustment) {
  const rows: Change[] = []
  const missing: number[] = []
  let skipped = 0, unchanged = 0
  const first = parse(spec.first), last = parse(spec.last), amount = parse(spec.value)
  if (!fieldRange(spec.field) || !ids.length || !integer(first) || !integer(last) || first < 1 || first > last || last > maxLevel ||
      !integer(amount) || !['set', 'add', 'percent'].includes(spec.mode)) return { error: 'invalid' } as const
  for (const skillId of new Set(ids)) {
    const levels = entries[skillId]
    if (!integer(skillId) || skillId < 1 || !levels) return { error: 'invalid' } as const
    let present = 0
    // Iterate stored levels only. Do not fill gaps or extrapolate shorter books.
    for (const [key, fields] of Object.entries(levels)) {
      const level = Number(key)
      if (!integer(level) || level < first || level > last || !Object.hasOwn(fields, spec.field)) continue
      const before = fields[spec.field]
      if (!integer(before)) return { error: 'invalid' } as const
      present++
      const after = change(before, spec.mode, amount)
      if (!allowedValue(skillId,fields,spec.field,after))
        return { error: 'range', skillId, level, after } as const
      if (before === after) unchanged++
      else rows.push({ skillId, level, field: spec.field, before, after })
      if (rows.length > limit) return { error: 'limit' } as const
    }
    skipped += last - first + 1 - present
    if (!present) missing.push(skillId)
  }
  return { error: undefined, rows, skipped, unchanged, missing }
}

// Both server diffs are relative to the same client baseline. Include fields
// that disappear from the target, especially when restoring the baseline.
export function releaseChanges(live: Diff, target: Diff, entries: Entries = {}): Change[] | null {
  const rows: Change[] = []
  for (const id of Object.keys({ ...live, ...target })) {
    const skillId = Number(id)
    if (!integer(skillId) || skillId < 1) return null
    for (const key of Object.keys({ ...live[skillId], ...target[skillId] })) {
      const level = Number(key)
      if (!integer(level) || level < 1 || level > maxLevel) return null
      const oldFields = live[skillId]?.[level], newFields = target[skillId]?.[level]
      for (const field of Object.keys({ ...oldFields, ...newFields }).sort()) {
        const oldPair = oldFields?.[field], newPair = newFields?.[field]
        if (oldPair && newPair && oldPair[0] !== newPair[0]) return null
        const before = oldPair ? oldPair[1] : newPair?.[0]
        const after = newPair ? newPair[1] : oldPair?.[0]
        if (!integer(before) || !integer(after)) return null
        // A removed override restores the source value, which can be outside
        // the bounds enforced for custom numbers (for example a WZ sentinel).
        if (newPair && !allowedValue(skillId,entries[skillId]?.[level],field,after)) return null
        if (before === after) continue
        rows.push({ skillId, level, field, before, after })
      }
    }
  }
  return rows
}
