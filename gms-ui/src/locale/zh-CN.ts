import config from '@/views/game/config/locale/zh-CN';
import drop from '@/views/game/drop/locale/zh-CN';
import cashShop from '@/views/game/cashShop/locale/zh-CN';
import windowCashShop from '@/views/game/windowCashShop/locale/zh-CN';
import npcShop from '@/views/game/npcShop/locale/zh-CN';
import gachapon from '@/views/game/gachapon/locale/zh-CN';
import commandInfo from '@/views/game/commandInfo/locale/zh-CN';
import workplace from '@/views/dashboard/workplace/locale/zh-CN';
import informationSearch from '@/views/dashboard/informationSearch/locale/zh-CN';
import account from '@/views/account/locale/zh-CN';
import login from '@/views/login/locale/zh-CN';
import inventory from '@/views/game/inventory/locale/zh-CN';
import autoban from '@/views/game/autoban/locale/zh-CN';
import weather from '@/views/game/weather/locale/zh-CN';
import weatherElement from '@/views/game/weatherElement/locale/zh-CN';
import elemental from '@/views/game/elemental/locale/zh-CN';
import witchForest from '@/views/game/witchForest/locale/zh-CN';
import breakthroughStone from '@/views/game/breakthroughStone/locale/zh-CN';
import dailyCheckinConfig from '@/views/game/dailyCheckinConfig/locale/zh-CN';
import dailyGiftConfig from '@/views/game/dailyGiftConfig/locale/zh-CN';
import wildBoss from '@/views/game/wildBoss/locale/zh-CN';
import expeditionBoss from '@/views/game/expeditionBoss/locale/zh-CN';
import partyQuest from '@/views/game/partyQuest/locale/zh-CN';
import lowCodeScript from '@/views/game/lowCodeScript/locale/zh-CN';
import sideMenu from '@/views/game/sideMenu/locale/zh-CN';
import clientPath from '@/views/client/path/locale/zh-CN';
import clientWindowCashShopSync from '@/views/client/windowCashShopSync/locale/zh-CN';
import clientAssetHub from '@/views/client/assetHub/locale/zh-CN';
import sponsor from '@/views/game/sponsor/locale/zh-CN';
import baseConfig from './zh-CN/base';

export default {
  ...sponsor,
  'menu.game.sponsor': '赞助档位',
  'menu.game.giftBag': '礼包管理',
  'menu.game.cdk': 'CDK管理',
  'menu.game.sponsorList': '赞助列表',
  'giftbag.title': '赞助礼包管理',
  'giftbag.tip': '礼包绑定物品，可设永久或限时兑换；CDK与赞助商店共用。',
  'giftbag.add': '新建礼包',
  'giftbag.edit': '编辑礼包',
  'giftbag.name': '礼包名称',
  'giftbag.remark': '备注',
  'giftbag.mode': '兑换时效',
  'giftbag.permanent': '永久',
  'giftbag.limited': '限时',
  'giftbag.start': '开始时间',
  'giftbag.end': '结束时间',
  'giftbag.price': '赞助售价',
  'giftbag.reward': '奖励JSON',
  'giftbag.enabled': '状态',
  'giftbag.on': '启用',
  'giftbag.off': '停用',
  'giftbag.operate': '操作',
  'giftbag.toggle': '启停',
  'giftbag.delete.confirm': '确认删除该礼包？',
  'cdk.title': 'CDK卡密管理',
  'cdk.tip': 'HMAC难破解码，可设时限/次数/绑定礼包/备注；超时或超次无效。',
  'cdk.create': '生成卡密',
  'cdk.name': '批次名称',
  'cdk.amount': '赞助金额',
  'cdk.bag': '绑定礼包ID',
  'cdk.count': '生成数量',
  'cdk.maxExchange': '兑换次数',
  'cdk.start': '兑换开始',
  'cdk.end': '兑换结束',
  'cdk.remark': '备注',
  'cdk.reward': '奖励JSON',
  'cdk.codes': '卡密明细',
  'cdk.viewCodes': '查看卡密',
  'cdk.code': '卡密',
  'cdk.exchanged': '已兑次数',
  'cdk.status': '状态',
  'sponsorList.title': '赞助列表',
  'sponsorList.account': '账号',
  'sponsorList.total': '赞助总额',
  'sponsorList.chars': '角色',
  'sponsorList.operate': '操作',
  'sponsorList.view': '查看',
  'sponsorList.detail': '赞助明细',
  'sponsorList.day': '日',
  'sponsorList.week': '周',
  'sponsorList.month': '月',
  'sponsorList.quarter': '季',
  'sponsorList.year': '年',
  'sponsorList.all': '全部',
  'sponsorList.periodTotal': '本时段合计',
  'sponsorList.cdkLog': 'CDK兑换记录',
  'sponsorList.ledger': '赞助流水',
  'sponsorList.audit': '审计日志',
  'sponsorList.char': '角色名',
  'sponsorList.amount': '金额',
  'sponsorList.source': '来源',
  'sponsorList.time': '时间',
  'sponsorList.action': '动作',
  // 左侧菜单
  'menu.dashboard': '仪表盘',
  'menu.dashboard.workplace': '工作台',
  'menu.dashboard.informationSearch': '资料查询',
  'menu.game': '游戏管理',
  'menu.game.config': '参数管理',
  'menu.game.sideMenu': '侧栏菜单',
  'menu.game.npcShop': 'NPC商店',
  'menu.game.cashShop': '商城管理',
  'menu.game.windowCashShop': '新商城数据',
  'menu.client': '客户端',
  'menu.client.path': '客户端路径',
  'menu.client.windowCashShopSync': '新商城客户端同步',
  'menu.client.assetHub': '游戏资源中心',
  'menu.client.skillScheme': '技改方案',
  'clientSkillScheme.desc': '第一版为客户端版本（只读），只能复制后修改；所有差异与覆盖均只对客户端版本。',
  'clientSkillScheme.hint': '技能图标来自资源中心（/static/game-assets/skill/{id}.png），缺失时显示灰占位。',
  'clientSkillScheme.schemes': '方案列表',
  'clientSkillScheme.skillTree': '技能树',
  'clientSkillScheme.empty': '请选择方案和技能',
  'menu.game.drop': '怪物爆率',
  'menu.game.drop.global': '全局爆率',
  'menu.game.inventory': '背包管理',
  'menu.game.gachapon': '百宝箱',
  'menu.game.command': 'GM指令',
  'menu.game.file': '文件管理',
  'menu.game.lowCodeScript': '低代码脚本',
  'menu.game.autoban': '自动封禁',
  'menu.account': '玩家管理',
  'menu.account.list': '账户列表',
  'menu.account.player': '玩家管理',
  'menu.arco': 'UI 开发文档',
  'menu.beiDou': '关于北斗',
  // 提示信息
  'message.success': '操作成功',
  'message.switch.success': '切换为中文',
  'message.login.success': '欢迎使用',
  'message.logout.success': '登出成功',
  // 设置
  'settings.language': '语言',
  'settings.switch.toDark': '点击切换为暗黑模式',
  'settings.switch.toLight': '点击切换为明亮模式',
  'settings.screen.toFull': '点击切换全屏模式',
  'settings.screen.toExit': '点击退出全屏模式',
  'settings.userCenter': '用户中心',
  'settings.userSettings': '用户设置',
  'settings.logout': '退出登录',
  'settings.version': '版本',
  ...baseConfig, // 基本配置（示范如何外部导入）
  ...clientPath,
  ...clientWindowCashShopSync,
  ...clientAssetHub,
  ...windowCashShop,
  ...workplace,
  ...login,
  ...account,
  ...npcShop,
  ...cashShop,
  ...drop,
  ...gachapon,
  ...commandInfo,
  ...informationSearch,
  ...inventory,
  ...config,
  ...autoban,
  ...weather,
  ...witchForest,
  ...breakthroughStone,
  ...dailyCheckinConfig,
  ...dailyGiftConfig,
  ...wildBoss,
  ...expeditionBoss,
  ...partyQuest,
  ...weatherElement,
  ...elemental,
  ...lowCodeScript,
  ...sideMenu,
};
