import { useI18n } from 'vue-i18n'
import { messages as portal } from './portal'

const zh = {
  playerLogin: '玩家登录', account: '游戏账号', password: '密码', submit: '登录玩家中心', enterLive: '进入我的角色',
  signOut: '退出登录', signedIn: '已登录玩家账号', required: '请输入游戏账号和密码', loginFailed: '登录失败，请核对账号和密码。',
  expired: '玩家登录已过期，请重新登录。', denied: '当前账号无权执行此操作。', unavailable: '服务暂不可用，请稍后重试。',
  originRejected: '服务端拒绝了当前站点的请求，请检查访问地址或代理配置。',
  networkError: '连接失败或超时，请稍后重试。', retry: '重试', loading: '加载中…', refresh: '刷新',
  noArticles: '此栏目暂无内容。', official: '游戏账号', noHeroes: '这个账号还没有角色。',
  createHero: '请在游戏内创建角色，保存后返回此处刷新。', saved: '展示最近一次保存的角色数据', fame: '人气度',
  all: '全部', type1: '装备', type2: '消耗', type3: '设置', type4: '其他', type5: '现金', slot: '位置',
  search: '搜索物品名或编号', noItems: '没有符合条件的物品。', upgradeSlots: '升级次数',
  str: '力量', dex: '敏捷', intelligence: '智力', luk: '运气', watk: '攻击力', matk: '魔法力',
  questsCompleted: '已完成任务', questsActive: '进行中任务', partyVisits: '副本进入次数', partyCompletions: '副本完成次数',
  charge: '充值申请', history: '订单记录', balance: '可用赞助', total: '累计赞助', membership: '角色会员到期',
  inactive: '未开通', ended: '已到期', sponsor: '赞助', days: '天', free: '免费', yuan: '元',
  noProducts: '暂无可用项目。', noHistory: '当前角色暂无订单。', low: '余额不足', redeem: '兑换', claim: '领取',
  join: '开通会员', apply: '提交申请', offline: '请先让该账号的所有角色退出游戏。物品将通过游戏快递发放，需进游戏领取。',
  wire: '仅提交线下充值申请。请保留订单号，联系运营方按指定方式线下付款。两名管理员复核后，退出游戏并在订单记录中申请发放。',
  codeHint: '输入 20 位兑换码', codeInvalid: '兑换码应为 20 位数字或字母 A–F。',
  confirmTitle: '核对角色和操作', yes: '确认提交', no: '返回', cost: '所需金额', receive: '预计到账',
  number: '订单号', status: '订单状态', created: '申请时间', updated: '更新时间', reason: '说明', parcels: '游戏快递编号',
  cancelOrder: '取消申请', deliver: '申请发放', delivery: '请先让所有角色退出游戏。发放成功后，道具请在游戏快递中领取。',
  cancelHint: '请确认尚未线下付款。取消后将无法继续使用该订单号。', delivered: '已发放。实物道具请在游戏快递中领取。',
  unknown: '暂时无法确认结果。请先查订单记录，或保持相同内容重试，系统将复用提交编号。',
  checkHistory: '查看订单记录', close: '关闭', character: '角色', noCode: '兑换码只用于本次提交，不会保存。',
  retryHint: '上次提交结果待确认。请先核对订单，或用原内容重试。',
  states: { AWAITING_PAYMENT: '待线下付款', REVIEW: '复核中', PENDING_DELIVERY: '待发放', DELIVERED: '已发放', REJECTED: '已拒绝', CANCELLED: '已取消' }
}
const en: typeof zh = {
  playerLogin: 'Player sign-in', account: 'Game account', password: 'Password', submit: 'Sign in to Player Center',
  enterLive: 'My characters', signOut: 'Sign out', signedIn: 'Player signed in', required: 'Enter your game account and password.',
  loginFailed: 'Sign-in failed. Check your credentials.', expired: 'Your player session expired. Please sign in again.',
  denied: 'Your account cannot perform this action.', unavailable: 'Service unavailable. Try again later.',
  originRejected: 'The server rejected this site’s origin. Check the site address or proxy settings.',
  networkError: 'Connection failed or timed out. Try again.', retry: 'Retry', loading: 'Loading…', refresh: 'Refresh',
  noArticles: 'No posts in this section.', official: 'Game account', noHeroes: 'No characters on this account yet.',
  createHero: 'Create a character in the game, save it and refresh this page.', saved: 'Last saved character data', fame: 'Fame',
  all: 'All', type1: 'Gear', type2: 'Use', type3: 'Setup', type4: 'Etc.', type5: 'Cash', slot: 'Slot',
  search: 'Search item name or ID', noItems: 'No matching items.', upgradeSlots: 'Upgrade slots',
  str: 'STR', dex: 'DEX', intelligence: 'INT', luk: 'LUK', watk: 'Attack', matk: 'Magic attack',
  questsCompleted: 'Quests completed', questsActive: 'Active quests', partyVisits: 'Party quest entries', partyCompletions: 'Party quest clears',
  charge: 'Top-up request', history: 'Order history', balance: 'Available credits', total: 'Lifetime credits', membership: 'Membership until',
  inactive: 'Inactive', ended: 'Expired', sponsor: 'credits', days: 'days', free: 'Free', yuan: 'CNY',
  noProducts: 'No offers available.', noHistory: 'No orders for this character.', low: 'Insufficient balance',
  redeem: 'Redeem', claim: 'Claim', join: 'Get plan', apply: 'Request top-up',
  offline: 'Log all characters on this account out of the game first. Collect items via in-game delivery.',
  wire: 'This is an offline top-up request. Keep the order number and contact the operator to pay offline. After two administrators verify it, log out of the game and request delivery in Order history.',
  codeHint: 'Enter the 20-character code', codeInvalid: 'Enter 20 characters using digits and letters A–F.',
  confirmTitle: 'Check character and action', yes: 'Confirm', no: 'Back', cost: 'Cost', receive: 'Expected credits',
  number: 'Order number', status: 'Order status', created: 'Requested', updated: 'Updated', reason: 'Details', parcels: 'In-game parcel IDs',
  cancelOrder: 'Cancel request', deliver: 'Request delivery', delivery: 'Log all characters out of the game. Collect delivered items in the game.',
  cancelHint: 'Only cancel if you have not paid offline. The order number will no longer be valid.',
  delivered: 'Delivered. Collect any items through in-game delivery.',
  unknown: 'The result is uncertain. Check order history first or retry with identical details to reuse the request key.',
  checkHistory: 'View order history', close: 'Close', character: 'Character', noCode: 'The code is only used for this request. It is never saved.',
  retryHint: 'An earlier request is unresolved. Check your orders or retry with the same details.',
  states: { AWAITING_PAYMENT: 'Awaiting offline payment', REVIEW: 'Under review', PENDING_DELIVERY: 'Pending delivery', DELIVERED: 'Delivered', REJECTED: 'Rejected', CANCELLED: 'Cancelled' }
}

export function usePlayerText() {
  return useI18n({ useScope: 'local', messages: {
    'zh-CN': { ...portal['zh-CN'], ...zh },
    'en-US': { ...portal['en-US'], ...en }
  } })
}
