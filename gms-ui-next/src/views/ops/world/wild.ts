export const path = '/wildBoss/v1/'
export type Status = 'ALIVE' | 'DEAD' | 'DISABLED'
export type Cell = {
  status: Status; hp: number; maxHp: number; nextSpawnAt: number; lastKillAt: number
  lastKillerName: string; mobObjectId: number
}
export type Target = { defKey: string; channelId: number }
export type Definition = {
  defKey: string; name: string; category: string; mobId: number; mapId: number
  baseIntervalSec: number; spawnStrategy: string; announce: boolean
}
export type Boss = Omit<Definition, 'spawnStrategy' | 'announce'> & {
  level: number; maxHp: number; effectiveIntervalSec: number; cells: Record<number, Cell>
}
export type Matrix = {
  worlds: number[]; worldNames: Record<number, string>; worldId: number
  channels: number[]; timeRate: number; rows: Boss[]
}
export type State = Cell & Target & { worldId: number; lastKillerCid: number }
export function duration(seconds: number) {
  const n = Math.max(0, Math.floor(seconds))
  return [Math.floor(n/3600), Math.floor(n/60)%60, n%60].map(v => String(v).padStart(2, '0')).join(':')
}
export function stamp(ms: number) {
  return ms > 0 ? new Date(ms).toLocaleString() : '—'
}
export function latest(row: Boss) {
  return Object.values(row.cells).filter(cell => cell.lastKillAt > 0).sort((a,b) => b.lastKillAt - a.lastKillAt)[0]
}
