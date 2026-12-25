export const nodeKinds = ['showText','showMenu','showYesNo','input','action','condition','end'] as const
export const kinds = ['npc','quest','reactor','event'] as const
export type Step = {
  id: string; type: typeof nodeKinds[number]; label?: string; next?: string; text?: string; prompt?: string
  var?: string; numeric?: boolean; speaker?: number; method?: string; nextLevel?: boolean; levelRouting?: boolean
  yesNext?: string; noNext?: string; options?: Array<{ label: string; selection: number; next: string }>
  statements?: string[]; expression?: string; trueNext?: string; falseNext?: string; endMethod?: string
}
export type Flow = {
  schemaVersion: number; kind: typeof kinds[number]; targetKey: string; entry: string
  endEntry?: string; lifecycleEntries?: Record<string,string>; vars?: Record<string,string>; nodes: Step[]
}
export type Preview = { flow: Flow; source: string; warnings: string[] }
export type Deployment = { deployed: boolean; previousHash: string; newHash: string; targetPath: string; backupPath: string
  generatedJs: string; gitCommit: string; strategy: string; warnings: string[] }
export function initial(): Flow {
  return { schemaVersion: 1, kind: 'npc', targetKey: '', entry: 'start', vars: {},
    nodes: [{ id: 'start', type: 'showText', method: 'sendNext', next: 'finish', text: '' }, { id: 'finish', type: 'end', endMethod: 'dispose' }] }
}
export function validFlow(flow: Flow) {
  if (!flow || flow.schemaVersion !== 1 || !kinds.includes(flow.kind) || typeof flow.targetKey !== 'string' || !Array.isArray(flow.nodes) ||
    !flow.nodes.length || !flow.nodes.every(n => n && typeof n.id === 'string' && n.id.trim() && nodeKinds.includes(n.type) &&
      (n.options == null || (Array.isArray(n.options) && n.options.every(o => o && typeof o.label === 'string' && Number.isInteger(o.selection)))) &&
      (n.statements == null || (Array.isArray(n.statements) && n.statements.every(s => typeof s === 'string'))))) return false
  const ids = new Set(flow.nodes.map(n => n.id))
  return ids.size === flow.nodes.length && ids.has(flow.entry)
}
export function validateLinks(flow: Flow) {
  const ids = new Set(flow.nodes.map(n => n.id))
  return [flow.endEntry, ...Object.values(flow.lifecycleEntries || {})].every(id => !id || ids.has(id)) &&
    flow.nodes.every(n => {
      const options = n.options || []
      return [n.next,n.yesNext,n.noNext,n.trueNext,n.falseNext].every(id => !id || ids.has(id)) &&
        options.every(o => ids.has(o.next)) && new Set(options.map(o => o.selection)).size === options.length
    })
}
