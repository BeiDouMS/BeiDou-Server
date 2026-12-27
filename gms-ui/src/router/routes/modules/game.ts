import { DEFAULT_LAYOUT } from '../base';
import { AppRouteRecordRaw } from '../types';

const GAME: AppRouteRecordRaw = {
  path: '/game',
  name: 'game',
  component: DEFAULT_LAYOUT,
  meta: {
    locale: 'menu.game',
    requiresAuth: true,
    icon: 'icon-dice',
    order: 0,
  },
  children: [
    {
      path: 'sideMenu',
      name: 'SideMenu',
      component: () => import('@/views/game/sideMenu/index.vue'),
      meta: {
        locale: 'menu.game.sideMenu',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'config',
      name: 'Config',
      component: () => import('@/views/game/config/index.vue'),
      meta: {
        locale: 'menu.game.config',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'cashShop',
      name: 'CashShop',
      component: () => import('@/views/game/cashShop/index.vue'),
      meta: {
        locale: 'menu.game.cashShop',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'npcShop',
      name: 'NpcShop',
      component: () => import('@/views/game/npcShop/index.vue'),
      meta: {
        locale: 'menu.game.npcShop',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'windowCashShop',
      name: 'windowCashShop',
      component: () => import('@/views/game/windowCashShop/index.vue'),
      meta: {
        locale: 'menu.game.windowCashShop',
        requiresAuth: true,
        roles: ['admin', 'operator'],
      },
    },
    {
      path: 'drop',
      name: 'drop',
      component: () => import('@/views/game/drop/index.vue'),
      meta: {
        locale: 'menu.game.drop',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'drop/global',
      name: 'globalDrop',
      component: () => import('@/views/game/drop/global.vue'),
      meta: {
        locale: 'menu.game.drop.global',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'inventory',
      name: 'inventory',
      component: () => import('@/views/game/inventory/index.vue'),
      meta: {
        locale: 'menu.game.inventory',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'gachapon',
      name: 'gachapon',
      component: () => import('@/views/game/gachapon/index.vue'),
      meta: {
        locale: 'menu.game.gachapon',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'commandInfo',
      name: 'commandInfo',
      component: () => import('@/views/game/commandInfo/index.vue'),
      meta: {
        locale: 'menu.game.command',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'file',
      name: 'file',
      component: () => import('@/views/game/file/index.vue'),
      meta: {
        locale: 'menu.game.file',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'lowCodeScript',
      name: 'lowCodeScript',
      component: () => import('@/views/game/lowCodeScript/index.vue'),
      meta: {
        locale: 'menu.game.lowCodeScript',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'autoban',
      name: 'autoban',
      component: () => import('@/views/game/autoban/index.vue'),
      meta: {
        locale: 'menu.game.autoban',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'weather',
      name: 'weather',
      component: () => import('@/views/game/weather/index.vue'),
      meta: {
        locale: 'menu.game.weather',
        requiresAuth: true,
        roles: ['admin'],
        icon: 'icon-cloud',
      },
    },
    {
      path: 'weatherElement',
      name: 'weatherElement',
      component: () => import('@/views/game/weatherElement/index.vue'),
      meta: {
        locale: 'menu.game.weatherElement',
        requiresAuth: true,
        roles: ['admin'],
        icon: 'icon-thunderbolt',
      },
    },
    {
      path: 'elemental',
      name: 'ElementalConfig',
      component: () => import('@/views/game/elemental/index.vue'),
      meta: {
        locale: 'menu.game.elemental',
        requiresAuth: true,
        roles: ['*'],
      },
    },
    {
      path: 'witchForest',
      name: 'witchForest',
      component: () => import('@/views/game/witchForest/index.vue'),
      meta: {
        locale: 'menu.game.witchForest',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'breakthroughStone',
      name: 'breakthroughStone',
      component: () => import('@/views/game/breakthroughStone/index.vue'),
      meta: {
        locale: 'menu.game.breakthroughStone',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'dailyCheckinConfig',
      name: 'dailyCheckinConfig',
      component: () => import('@/views/game/dailyCheckinConfig/index.vue'),
      meta: {
        locale: 'menu.game.dailyCheckinConfig',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'dailyGiftConfig',
      name: 'dailyGiftConfig',
      component: () => import('@/views/game/dailyGiftConfig/index.vue'),
      meta: {
        locale: 'menu.game.dailyGiftConfig',
        requiresAuth: true,
        roles: ['admin'],
      },
    },
    {
      path: 'wildBoss',
      name: 'wildBoss',
      component: () => import('@/views/game/wildBoss/index.vue'),
      meta: {
        locale: 'menu.game.wildBoss',
        requiresAuth: true,
        roles: ['admin'],
        icon: 'icon-thunderbolt',
      },
    },
    {
      path: 'expeditionBoss',
      name: 'expeditionBoss',
      component: () => import('@/views/game/expeditionBoss/index.vue'),
      meta: {
        locale: 'menu.game.expeditionBoss',
        requiresAuth: true,
        roles: ['admin'],
        icon: 'icon-dice',
      },
    },
    {
      path: 'partyQuest',
      name: 'partyQuest',
      component: () => import('@/views/game/partyQuest/index.vue'),
      meta: {
        locale: 'menu.game.partyQuest',
        requiresAuth: true,
        roles: ['admin'],
        icon: 'icon-apps',
      },
    },
    {
      path: 'sponsorTiers',
      name: 'SponsorTiers',
      component: () => import('@/views/game/sponsor/index.vue'),
      meta: { locale: 'menu.game.sponsor', requiresAuth: true, roles: ['admin'] },
    },
    {
      path: 'giftBag',
      name: 'GiftBagAdmin',
      component: () => import('@/views/game/giftBag/index.vue'),
      meta: { locale: 'menu.game.giftBag', requiresAuth: true, roles: ['admin'] },
    },
    {
      path: 'cdk',
      name: 'CdkAdmin',
      component: () => import('@/views/game/cdk/index.vue'),
      meta: { locale: 'menu.game.cdk', requiresAuth: true, roles: ['admin'] },
    },
    {
      path: 'sponsorList',
      name: 'SponsorList',
      component: () => import('@/views/game/sponsorList/index.vue'),
      meta: { locale: 'menu.game.sponsorList', requiresAuth: true, roles: ['admin'] },
    },
  ],
};

export default GAME;
