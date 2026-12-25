// Server grants select routes from this fixed module registry.
const native = new Map([
  ['/game/cdk', { name: 'CdkManagement', component: () => import('@/views/game/cdk/index.vue') }],
  ['/game/giftBag', { name: 'GiftBagManagement', component: () => import('@/views/game/giftBag/index.vue') }],
  ['/game/inventory', { name: 'InventoryManagement', component: () => import('@/views/game/inventory/index.vue') }],
  ['/account/player', { name: 'PlayerManagement', component: () => import('@/views/account/player/index.vue') }],
  ['/management/content', { name: 'Content', component: () => import('@/views/management/Content.vue') }],
  ['/management/products', { name: 'Products', component: () => import('@/views/management/Products.vue') }],
  ['/management/orders', { name: 'Orders', component: () => import('@/views/management/Orders.vue') }],
  ['/system/access', { name: 'Access', component: () => import('@/views/management/Access.vue') }],
  ['/system/audit', { name: 'Audit', component: () => import('@/views/management/Audit.vue') }],
  ['/dashboard/workplace', { name: 'Workplace', component: () => import('@/views/dashboard/workplace/index.vue') }],
  ['/account/list', { name: 'AccountList', component: () => import('@/views/account/list/index.vue') }],
  ['/game/partyQuest', { name: 'PartyQuest', component: () => import('@/views/game/partyQuest/index.vue') }],
  ['/game/commandInfo', { name: 'CommandInfo', component: () => import('@/views/game/commandInfo/index.vue') }]
])
// Categories describe business ownership. They never grant access or change v1 paths.
export const groups = {
  desk: { zh: '工作与查询', en: 'Workspace', icon: 'book' },
  players: { zh: '玩家与风控', en: 'Players & safety', icon: 'bag' },
  operations: { zh: '运营与脚本', en: 'Operations', icon: 'scroll' },
  world: { zh: '世界与副本', en: 'World & quests', icon: 'map' },
  shops: { zh: '商店与掉落', en: 'Shops & drops', icon: 'chest' },
  events: { zh: '活动与福利', en: 'Events & gifts', icon: 'gift' },
  sponsor: { zh: '赞助与流水', en: 'Sponsorship', icon: 'coin' },
  system: { zh: '系统管理', en: 'System', icon: 'book' },
  resources: { zh: '客户端与资源', en: 'Client & assets', icon: 'sword' },
}
export type Group = keyof typeof groups

const entries: [Group, string, string, string][] = [
  ['desk', '/dashboard/workplace', '工作台', 'Workplace'],
  ['desk', '/dashboard/informationSearch', '资料查询', 'Information Search'],
  ['players', '/account/list', '账户列表', 'Account List'],
  ['players', '/account/player', '玩家管理', 'Player'],
  ['players', '/game/inventory', '背包管理', 'Inventory'],
  ['players', '/game/autoban', '自动封禁', 'Autoban'],
  ['operations', '/game/commandInfo', 'GM指令', 'GM Commands'],
  ['operations', '/game/config', '参数管理', 'Config'],
  ['operations', '/game/file', '文件管理', 'File'],
  ['operations', '/game/lowCodeScript', '低代码脚本', 'Low-Code Scripts'],
  ['world', '/game/partyQuest', '组队副本管理', 'Party Quest'],
  ['world', '/game/wildBoss', '野外Boss管理', 'Wild Boss'],
  ['world', '/game/expeditionBoss', '远征Boss管理', 'Expedition Boss'],
  ['world', '/game/weather', '天气管理', 'Weather'],
  ['world', '/game/weatherElement', '天气元素规则', 'Weather Element Rules'],
  ['world', '/game/elemental', '元素系统热配置', 'Elemental System Config'],
  ['shops', '/game/cashShop', '商城管理', 'Cash Shop'],
  ['shops', '/game/npcShop', 'NPC商店', 'NPC Shop'],
  ['shops', '/game/windowCashShop', '新商城数据', 'New Cash Shop'],
  ['shops', '/game/drop', '怪物爆率', 'Mob Drop'],
  ['shops', '/game/drop/global', '全局爆率', 'Global Drop'],
  ['shops', '/game/gachapon', '百宝箱', 'Gachapon'],
  ['events', '/game/dailyCheckinConfig', '每日签到配置', 'Daily Check-In Config'],
  ['events', '/game/dailyGiftConfig', '每日礼物配置', 'Daily Gift Config'],
  ['events', '/game/giftBag', '礼包管理', 'Gift Bags'],
  ['events', '/game/cdk', 'CDK管理', 'CDK Codes'],
  ['events', '/game/witchForest', '魔女森林', 'Witch Forest'],
  ['events', '/game/breakthroughStone', '突破石', 'Breakthrough Stone'],
  ['sponsor', '/game/sponsorTiers', '赞助档位', 'Sponsor Tiers'],
  ['sponsor', '/game/sponsorList', '赞助列表', 'Sponsor List'],
  ['resources', '/client/assetHub', '游戏资源中心', 'Game Asset Hub'],
  ['resources', '/client/path', '客户端路径', 'Client Path'],
  ['resources', '/client/windowCashShopSync', '新商城客户端同步', 'Cash Shop Client Sync'],
  ['resources', '/client/skillScheme', '技改方案', 'Skill Balance Schemes'],
  ['resources', '/game/sideMenu', '侧栏菜单', 'Side Menu'],
  ['operations','/management/content','内容发布','Content'],
  ['shops','/management/products','兑换与充值商品','Products'],
  ['sponsor','/management/orders','订单与对账','Orders & reconciliation'],
  ['system','/system/access','角色与授权','Roles & access'],
  ['system','/system/audit','操作审计','Audit log'],
]
export const catalog = entries.map(([group, path, zh, en]) => ({
  path, zh, en, group, icon: groups[group].icon, key: path.slice(1).replaceAll('/', '_'), view: native.get(path)
}))
export type MenuItem = typeof catalog[number]
export const home = catalog.find(item => item.path === '/dashboard/workplace')!
export const localRoutes = catalog.flatMap(({ path, view }) => view ? [{ path, ...view }] : [])
export function safeDestination(path: unknown) {
  return localRoutes.find(route => route.path === path)?.path || home.path
}
