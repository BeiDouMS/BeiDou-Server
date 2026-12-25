import type { RewardSection } from './rewards'

type Screen = 'profile' | 'inventory' | 'equipment' | 'progress' | Exclude<RewardSection, ''>
export const personal = [
  ['profile', 'scroll'], ['inventory','bag'], ['equipment','sword'], ['progress','map']
] as const
export const services = [
  ['cdk','scroll'], ['gift','gift'], ['exchange','chest'], ['member','star'], ['charge','coin'], ['history','book']
] as const
export const screens = [...personal, ...services] satisfies ReadonlyArray<readonly [Screen, string]>
export type { Screen }
export const characters = [
  { id: 'birch', name: '白桦小满', level: 84, job: 'knight', world: 'maple', map: 'hill', exp: 72, hp: 3620, mp: 760, funds: 128620,
    inventory: [['potion', 24], ['scroll', 4], ['star', 6], ['chest', 1]], equipment: ['helm','sword','bag'], progress: [5, 2, 7] },
  { id: 'sprout', name: '青芽小雨', level: 42, job: 'wizard', world: 'moon', map: 'valley', exp: 28, hp: 790, mp: 2150, funds: 42630,
    inventory: [['potion', 12], ['star', 5], ['book', 1]], equipment: ['helm', 'book'], progress: [2, 0, 3] }
] as const

const cn = {
  sample: '互动预览', news: '公告', play: '玩法', guide: '攻略',
  title: '玩家中心', admin: '管理后台', journal: '冒险手册', enter: '使用示例角色进入', back: '返回玩家中心', leave: '退出体验',
  hint: '示例角色与道具仅供体验，无需填写账号或密码。', resetHint: '仅演示，刷新或离开后记录重置。', choose: '选择角色',
  personal: '我的冒险', services: '福利与服务', profile: '角色信息', inventory: '我的背包', equipment: '穿戴装备', progress: '玩法进度',
  cdk: 'CDK 兑换', gift: '领取礼包', exchange: '资源兑换', member: '会员权益', charge: '充值预览', history: '操作记录',
  knight: '骑士', wizard: '魔法师', maple: '枫叶岛', moon: '月光岛', hill: '风车小丘', valley: '晨雾山谷',
  location: '所在地图', server: '所在区服', job: '职业', hp: '生命值', mp: '魔法值', funds: '金币', exp: '经验值', slots: '已占格数',
  tips: '点击物品查看详情', qty: '持有数量', equipped: '已装备', daily: '本周签到', party: '组队挑战', explore: '探索地图',
  items: { helm:'银翼头盔', sword:'晨光短剑', bag:'旅行背包', potion:'草莓药水', scroll:'回城卷轴', star:'星星碎片', chest:'冒险宝箱', book:'魔法手册' },
  sections: {
    news: ['枫叶邮局开放体验', '两位冒险家已抵达小镇。进入玩家中心，选择角色后即可查阅随身物品和本周进度。'],
    play: ['组队探索与收集', '在玩法进度里查看本周签到、组队挑战和地图探索。切换角色后，进度与物品会一同切换。'],
    guide: ['怎样试用兑换功能？', '进入玩家中心，打开 CDK 兑换，使用示例码并核对角色。确认后前往操作记录查看星砂变化。']
  }
}
const en: typeof cn = {
  sample: 'Preview', news: 'News', play: 'Activities', guide: 'Guides',
  title: 'Player Center', admin: 'Admin console', journal: 'Field guide', enter: 'Try a sample character', back: 'Resume preview', leave: 'Exit preview',
  hint: 'Explore sample characters and items without entering any credentials.', resetHint: 'Demo only. Records reset on refresh or exit.', choose: 'Select character',
  personal: 'My adventure', services: 'Rewards & services', profile: 'Character', inventory: 'Inventory', equipment: 'Equipment', progress: 'Activities',
  cdk: 'Redeem CDK', gift: 'Gift packs', exchange: 'Exchange', member: 'Membership', charge: 'Top-up preview', history: 'History',
  knight: 'Knight', wizard: 'Mage', maple: 'Maple Isle', moon: 'Moon Isle', hill: 'Windmill Hill', valley: 'Misty Vale',
  location: 'Map', server: 'World', job: 'Job', hp: 'Health', mp: 'Mana', funds: 'Coins', exp: 'Experience', slots: 'Slots used',
  tips: 'Select an item for details', qty: 'Quantity', equipped: 'Equipped', daily: 'Weekly check-ins', party: 'Party quests', explore: 'Maps explored',
  items: { helm:'Winged helm', sword:'Dawn blade', bag:'Travel pack', potion:'Berry potion', scroll:'Return scroll', star:'Star shard', chest:'Adventure chest', book:'Spell book' },
  sections: {
    news: ['Welcome to Maple Post', 'Two adventurers have arrived. Choose a sample character to explore their belongings and weekly progress.'],
    play: ['Explore together', 'Check weekly attendance, party quests and map exploration. Switch characters to see their own items and progress.'],
    guide: ['How do I try a redemption?', 'Open Redeem CDK, use the sample code and check your character. Confirm, then visit History to see the change to your Stardust.']
  }
}
export const messages = { 'zh-CN': cn, 'en-US': en }
