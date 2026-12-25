import { operationPages } from './operations'

// Server grants select routes from this fixed module registry.
const native = new Map<string, { name: string, component: () => Promise<{ default: import('vue').Component }> }>([
  ['/game/cdk', { name: 'CdkManagement', component: () => import('@maple/views/game/cdk/index.vue') }],
  ['/game/giftBag', { name: 'GiftBagManagement', component: () => import('@maple/views/game/giftBag/index.vue') }],
  ['/game/inventory', { name: 'InventoryManagement', component: () => import('@maple/views/game/inventory/index.vue') }],
  ['/account/player', { name: 'PlayerManagement', component: () => import('@maple/views/account/player/index.vue') }],
  ['/management/content', { name: 'Content', component: () => import('@maple/views/management/Content.vue') }],
  ['/management/products', { name: 'Products', component: () => import('@maple/views/management/Products.vue') }],
  ['/management/orders', { name: 'Orders', component: () => import('@maple/views/management/Orders.vue') }],
  ['/system/access', { name: 'Access', component: () => import('@maple/views/management/Access.vue') }],
  ['/system/audit', { name: 'Audit', component: () => import('@maple/views/management/Audit.vue') }],
  ['/dashboard/workplace', { name: 'Workplace', component: () => import('@maple/views/dashboard/workplace/index.vue') }],
  ['/account/list', { name: 'AccountList', component: () => import('@maple/views/account/list/index.vue') }],
  ['/game/partyQuest', { name: 'PartyQuest', component: () => import('@maple/views/game/partyQuest/index.vue') }],
  ['/game/commandInfo', { name: 'CommandInfo', component: () => import('@maple/views/game/commandInfo/index.vue') }]
])
for (const { path, name, component } of operationPages) native.set(path, { name, component })
// Categories describe business ownership. They never grant access or change v1 paths.
export const groups = {
  desk: { zh: '工作与查询', en: 'Workspace', icon: 'book' },
  players: { zh: '玩家与风控', en: 'Players & safety', icon: 'bag' },
  operations: { zh: '运营与脚本', en: 'Operations', icon: 'scroll' },
  world: { zh: '世界与副本', en: 'World & quests', icon: 'map' },
  shops: { zh: '商店与掉落', en: 'Shops & drops', icon: 'chest' },
  events: { zh: '活动与福利', en: 'Events & gifts', icon: 'gift' },
  sponsor: { zh: '赞助与流水', en: 'Sponsorship', icon: 'coin' },
  system: { zh: '游戏授权与审计', en: 'Access and audit', icon: 'book' },
  resources: { zh: '客户端与资源', en: 'Client & assets', icon: 'sword' },
}
export type Group = keyof typeof groups

const entries: [Group, string, string, string][] = [
  ['desk', '/dashboard/workplace', '工作台', 'Workplace'],
  ['players', '/account/list', '账户列表', 'Account List'],
  ['players', '/account/player', '玩家管理', 'Player'],
  ['players', '/game/inventory', '背包管理', 'Inventory'],
  ['operations', '/game/commandInfo', 'GM指令', 'GM Commands'],
  ['world', '/game/partyQuest', '组队副本管理', 'Party Quest'],
  ['events', '/game/giftBag', '礼包管理', 'Gift Bags'],
  ['events', '/game/cdk', 'CDK管理', 'CDK Codes'],
  ['operations','/management/content','内容发布','Content'],
  ['shops','/management/products','兑换与充值商品','Products'],
  ['sponsor','/management/orders','订单与对账','Orders & reconciliation'],
  ['system','/system/access','角色与授权','Roles & access'],
  ['system','/system/audit','操作审计','Audit log'],
]
for (const item of operationPages) entries.push([item.group, item.path, item.zh, item.en])
export const catalog = entries.map(([group, path, zh, en]) => ({
  path, zh, en, group, icon: groups[group].icon, key: path.slice(1).replaceAll('/', '_'), view: native.get(path)!
}))
let resolveMenuPath = (path: string) => path
export function setMenuResolver(resolve: (path: string) => string) { resolveMenuPath = resolve }
export function menuPath(path: string) { return resolveMenuPath(path) }
export type MenuItem = typeof catalog[number]
export const home = catalog.find(item => item.path === '/dashboard/workplace')!
export const localRoutes = catalog.map(({ path, view }) => ({ path, ...view }))
export function safeDestination(path: unknown) {
  return localRoutes.find(route => route.path === path)?.path || home.path
}
