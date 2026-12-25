import source from '../../../../../gms-ui/src/views/game/file/types/beidoums-scripts.d.ts.txt?raw'

export type Hint = { name: string; signature: string }
const variables = new Map<string, string>()
const parent = new Map<string, string>()
const methods = new Map<string, Hint[]>()
let current = ''
for (const line of source.split(/\r?\n/)) {
  const variable = /^    const (_?\w+): (\w+);/.exec(line)
  if (variable) variables.set(variable[1].replace(/^_/, ''), variable[2])
  const alias = /^    type (\w+) = (\w+)\s*;?$/.exec(line)
  if (alias) parent.set(alias[1], alias[2])
  const group = /^    interface (\w+)(?: extends (\w+))? \{\s*$/.exec(line)
  if (group) {
    current = group[1]
    if (group[2]) parent.set(current, group[2])
  } else if (/^    }/.test(line)) current = ''
  const member = /^        (\w+)\(.*\):/.exec(line)
  if (!current || !member) continue
  const entries = methods.get(current) || []
  entries.push({ name: member[1], signature: line.trim() })
  methods.set(current, entries)
}

// The declaration file ships with the project. Editing never sends source to an external service.
export function complete(value: string, cursor: number) {
  if (/\w/.test(value[cursor] || '')) return
  const token = /\b(\w+)\.(\w*)$/.exec(value.slice(Math.max(0, cursor - 96), cursor))
  if (!token) return
  let type = variables.get(token[1])
  const stem = token[2].toLowerCase()
  const seen = new Set<string>()
  const signatures = new Set<string>()
  const hints: Hint[] = []
  while (type && !seen.has(type)) {
    seen.add(type)
    for (const hint of methods.get(type) || []) {
      if (!hint.name.toLowerCase().startsWith(stem) || signatures.has(hint.signature)) continue
      signatures.add(hint.signature)
      hints.push(hint)
    }
    type = parent.get(type)
  }
  hints.sort((a, b) => a.name.length - b.name.length || a.name.localeCompare(b.name))
  if (hints.length) return { hints: hints.slice(0, 8), start: cursor - stem.length, cursor }
}
