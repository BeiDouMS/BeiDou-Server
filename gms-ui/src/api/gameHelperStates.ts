/** Shared by both admin clients. These are presentation settings, never execution bindings. */
export type HelperState = 'open' | 'disabled' | 'hidden';
export interface HelperSetting {
  id: string;
  state: HelperState;
  reason?: string;
}

type Menu = {
  items: Array<{ id: string; kind: string; title: string; action: string; arg: string; parentId: string | null; enabled: boolean }>;
  features?: Array<{ id: string; enabled: boolean }>;
  helperStates?: HelperSetting[];
};

export type HelperGroup = 'legacy' | 'pinned' | 'extra';
export type HelperRow = HelperSetting & {
  group: HelperGroup;
  title: string;
  blocked: boolean;
  restricted: boolean;
};

type Translate = (zh: string, en: string) => string;

// IDs mirror GameHelperCatalog::shortcuts and the original panels. Arguments keep their internal spaces.
const legacy = [
  ['legacy.bestiary', '怪物图鉴', 'Bestiary'],
  ['legacy.quests', '任务图鉴', 'Quest guide'],
  ['legacy.skills', '职业技能', 'Job skills'],
  ['legacy.ranking', '游戏排行', 'Rankings'],
  ['legacy.market', '自由市场', 'Free market'],
  ['legacy.fashion', '时装预览', 'Outfit preview'],
  ['legacy.notices', '公告列表', 'Notices'],
];
const pinned = [
  ['@artisan', '匠人街', 'Artisan street'],
  ['boss', '首领大厅', 'Boss hall'],
  ['event', '活动中心', 'Event center'],
  ['auction', '拍卖行', 'Auction'],
  ['vmatrix', 'V 矩阵', 'V Matrix'],
  ['dailycheckin', '每日签到', 'Daily check-in'],
  ['dailygift', '每日礼物', 'Daily gift'],
  ['monsterbook', '怪物卡片', 'Monster cards'],
  ['@artisan rune', '野外符文', 'Field runes'],
  ['@artisan soul status', '灵魂武器', 'Soul weapon'],
  ['battlestats', '战斗统计', 'Battle statistics'],
  ['@artisan element', '属性增幅', 'Element workshop'],
  ['enchunified', '装备强化', 'Enhancement'],
  ['maker', '专业技术', 'Crafting'],
  ['potionjar', '药剂罐', 'Potion jar'],
  ['damagerank', '伤害统计', 'Damage statistics'],
  ['guildskill', '公会技能', 'Guild skills'],
  ['questlog', '任务日志', 'Quest log'],
  ['worldmap', '世界地图', 'World map'],
  ['beautysalon', '美容院', 'Beauty salon'],
  ['damageskin', '伤害皮肤', 'Damage skin'],
  ['chatemoticon', '聊天表情', 'Emoticons'],
  ['medal', '勋章', 'Medals'],
  ['family', '家族', 'Family'],
];

export function helperRows(menu: Menu, translate: Translate): HelperRow[] {
  const rows = new Map<string, HelperRow>();
  const configured = new Map((menu.helperStates || []).map((x) => [x.id, x]));
  const folders = new Set(menu.items.filter((x) => x.kind === 'folder' && x.enabled !== false).map((x) => x.id));
  const blocked = new Set<string>();
  for (const f of menu.features || []) {
    if (f?.enabled === false && typeof f.id === 'string') blocked.add(f.id.toLowerCase());
  }
  const leaves = menu.items.filter((x) => x.kind === 'leaf' && x.arg);
  for (const x of leaves) {
    if (x.enabled === false || (x.parentId && !folders.has(x.parentId))) blocked.add(x.arg.toLowerCase());
  }
  function add(id: string, title: string, group: HelperGroup, restricted = false) {
    if (rows.has(id) || id === 'gamehelper') return;
    const setting = configured.get(id);
    rows.set(id, {
      id, title, group, restricted, blocked: blocked.has(id),
      state: setting?.state || 'open', reason: setting?.reason || '',
    });
  }
  for (const [id, zh, en] of legacy) add(id, translate(zh, en), 'legacy');
  for (const [id, zh, en] of pinned) add(id, translate(zh, en), 'pinned');
  for (const x of leaves) {
    // The game assistant accepts exact whitelisted commands and numeric local NPCs only.
    const restricted = (x.action === 'ChatCmd' && !pinned.some(([id]) => id.startsWith('@') && id === x.arg))
      || (x.action === 'NpcScript' && !/^[1-9][0-9]{0,8}(?::shop)?$/.test(x.arg));
    add(x.arg.toLowerCase(), x.title, 'extra', restricted);
  }
  return Array.from(rows.values());
}

export function updateHelper(menu: Menu, row: HelperRow, state: HelperState, reason = '') {
  const next = (menu.helperStates || []).filter((x) => x.id !== row.id);
  if (state !== 'open') {
    const note = Array.from(reason).slice(0, 40).join('');
    next.push({ id: row.id, state, ...(note ? { reason: note } : {}) });
  }
  menu.helperStates = next;
}

/** If a leaf was removed or rebound, its old route must not survive publication. */
export function publishedHelperStates(menu: Menu): HelperSetting[] | undefined {
  if (!menu.helperStates?.length) return undefined;
  const validIds = new Set(helperRows(menu, (name) => name).map((x) => x.id));
  const settings = menu.helperStates.filter((x) => validIds.has(x.id) && x.state !== 'open');
  return settings.length ? settings.map((x) => ({ ...x })) : undefined;
}
