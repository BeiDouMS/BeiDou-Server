export type RewardAction = 'cdk' | 'gift' | 'exchange' | 'member' | 'charge'
export type RewardSection = RewardAction | 'history' | ''

// The ledger is owned by Rewards.vue. No profile data or balances survive a remount.
export const startingDust = 80
export const demoCode = 'BD-083-DEMO'
export const offers = [
  { group: 'cdk', id: 'ticket', icon: 'scroll', dust: 30 },
  { group: 'gift', id: 'welcome', icon: 'gift', dust: 20 },
  { group: 'gift', id: 'weekend', icon: 'chest', dust: 40 },
  { group: 'exchange', id: 'potions', icon: 'potion', dust: -20 },
  { group: 'exchange', id: 'satchel', icon: 'bag', dust: -40 },
  { group: 'exchange', id: 'blade', icon: 'sword', dust: -80 },
  { group: 'member', id: 'week', icon: 'star', dust: 10 },
  { group: 'member', id: 'month', icon: 'helm', dust: 50 },
  { group: 'charge', id: 'small', icon: 'coin', dust: 10 },
  { group: 'charge', id: 'medium', icon: 'coin', dust: 30 },
  { group: 'charge', id: 'large', icon: 'coin', dust: 50 }
] as const
export type Offer = typeof offers[number]

const zh = {
  dust: '演示星砂', count: '{n} 条记录', currency: '星砂',
  tips: {
    cdk: '仅可使用下方示例码，每个角色限一次。',
    gift: '每份示例礼包，每个角色可领取一次。',
    exchange: '使用演示星砂试换道具。每种道具限一次。',
    member: '选择一个会员方案体验。仅预览权益，不会开通会员。',
    charge: '选择点券档位预览赠送星砂。不会生成订单或扣款。',
    history: '仅显示当前角色的演示记录。刷新页面后清空。'
  },
  actions: { cdk: '试兑示例码', gift: '领取礼包', exchange: '试换道具', member: '预览会员', charge: '预览充值' },
  categories: { cdk: '兑换码', gift: '礼包', exchange: '资源兑换', member: '会员', charge: '充值' },
  titles: {
    ticket: '启程兑换券', welcome: '新手补给包', weekend: '周末探险箱',
    potions: '红色药水 × 10', satchel: '旅行背包 × 1', blade: '星光短剑 × 1',
    week: '银星会员 · 7 天', month: '金星会员 · 30 天',
    small: '100 点券档', medium: '300 点券档', large: '500 点券档'
  },
  descriptions: {
    ticket: '固定演示码', welcome: '蓝色药水 × 10、回城卷轴 × 2', weekend: '经验增益券 × 2、传送石 × 1',
    potions: '消耗品 · 补充生命值', satchel: '装饰品 · 背部', blade: '武器 · 单手剑',
    week: '银星徽章、每周补给', month: '金星徽章、每周补给、每月礼盒',
    small: '赠送 10 星砂', medium: '赠送 30 星砂', large: '赠送 50 星砂'
  },
  recorded: '已记录', insufficient: '星砂不足', chosen: '已选其他方案',
  note: '仅作演示，不发放真实道具或点券。刷新后重置。',
  confirmation: '确认演示操作', actor: '当前角色', after: '演示星砂变化', cancel: '取消', confirm: '确认演示',
  notice: '本次只新增一条演示记录，不会下单、扣款或变更游戏数据。',
  saved: '已为 {name} 记录「{item}」演示。', empty: '当前角色暂无演示记录',
  emptyTip: '可以先使用示例兑换码，或领取一份示例礼包。'
}

const en: typeof zh = {
  dust: 'Demo Stardust', count: '1 entry | {n} entries', currency: 'Stardust',
  tips: {
    cdk: 'Use the sample code below once per character.',
    gift: 'Each character can preview each gift once.',
    exchange: 'Trade demo Stardust for sample items. One of each per character.',
    member: 'Choose one plan to preview benefits. No membership will be activated.',
    charge: 'Preview the bonus for each points tier. No orders or payments will be made.',
    history: 'Only this character’s demo entries are shown. Refreshing clears them.'
  },
  actions: { cdk: 'Try code', gift: 'Claim gift', exchange: 'Try trade', member: 'Preview plan', charge: 'Preview top-up' },
  categories: { cdk: 'Code', gift: 'Gift', exchange: 'Trade', member: 'Membership', charge: 'Top-up' },
  titles: {
    ticket: 'Departure voucher', welcome: 'Starter supplies', weekend: 'Weekend chest',
    potions: 'Red potion × 10', satchel: 'Travel bag × 1', blade: 'Starlight blade × 1',
    week: 'Silver star · 7 days', month: 'Gold star · 30 days',
    small: '100 points', medium: '300 points', large: '500 points'
  },
  descriptions: {
    ticket: 'Sample code', welcome: 'Blue potion × 10, return scroll × 2', weekend: 'EXP bonus coupon × 2, teleport stone × 1',
    potions: 'Consumable · Restores HP', satchel: 'Cosmetic · Back', blade: 'Weapon · One-handed sword',
    week: 'Silver badge and weekly supplies', month: 'Gold badge, weekly supplies and monthly chest',
    small: 'Bonus 10 Stardust', medium: 'Bonus 30 Stardust', large: 'Bonus 50 Stardust'
  },
  recorded: 'Recorded', insufficient: 'Low balance', chosen: 'Plan already chosen',
  note: 'Demo only. No items or points are issued. Refresh to reset.',
  confirmation: 'Confirm demo action', actor: 'Character', after: 'Demo Stardust', cancel: 'Cancel', confirm: 'Confirm demo',
  notice: 'This only adds a demo entry. No order, charge or game data changes.',
  saved: 'Recorded {item} for {name} in the demo.', empty: 'No demo entries for this character',
  emptyTip: 'Try the sample code or claim a demo gift to get started.'
}

export const messages = { 'zh-CN': zh, 'en-US': en }
