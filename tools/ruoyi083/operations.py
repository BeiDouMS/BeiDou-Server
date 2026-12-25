'''Compile the reviewed route contracts into the two independent services and console.'''
import argparse
from pathlib import Path
import re
import json
from collections import defaultdict

ROOT = Path(__file__).resolve().parents[2]
UI = ROOT / 'gms-ui-next/src'
GROUPS = {
    'desk':       (8331, 'dashboard', '工作与查询', 'dashboard'),
    'players':    (8332, 'account', '玩家与风控', 'user'),
    'operations': (8333, 'operations', '运营与脚本', 'edit'),
    'world':      (8334, 'world', '世界与副本', 'international'),
    'shops':      (8335, 'shops', '商店与掉落', 'shopping'),
    'events':     (8336, 'events', '活动与福利', 'date'),
    'sponsor':    (8337, 'management', '赞助与流水', 'money'),
    'resources':  (8338, 'client', '客户端与资源', 'tree'),
    'system':     (8339, 'system', '游戏授权与审计', 'lock'),
}
# Stable IDs protect existing sys_role_menu rows. Append only.
ORIGINAL = ('desk', 'players', 'players', 'players', 'operations', 'world', 'events',
            'events', 'operations', 'shops', 'sponsor', 'system', 'system')
ACTIONS = {'list': '查看', 'edit': '新增与修改', 'remove': '删除与重置', 'publish': '发布与执行', 'export': '导出'}
PAGES = '''8401 tools desk informationsearch /dashboard/informationSearch 资料查询 Data lookup
8402 world players autoban /game/autoban 自动封禁 Auto-ban
8403 tools operations config /game/config 游戏参数 Game settings
8404 tools operations file /game/file 文件管理 File manager
8405 tools operations lowcodescript /game/lowCodeScript 低代码脚本 Script designer
8406 world world wildboss /game/wildBoss 野外BOSS Field bosses
8407 world world expeditionboss /game/expeditionBoss 远征BOSS Expedition bosses
8408 world world weather /game/weather 天气管理 Weather
8409 world world weatherelement /game/weatherElement 天气元素规则 Weather elements
8410 world world elemental /game/elemental 元素系统热配置 Element settings
8411 trade shops cashshop /game/cashShop 商城 Cash shop
8412 trade shops npcshop /game/npcShop NPC商店 NPC shops
8413 trade shops windowcashshop /game/windowCashShop 新商城数据 Window shop
8414 trade shops drop /game/drop 怪物爆率 Monster drops
8415 trade shops globaldrop /game/drop/global 全局爆率 Global drops
8416 trade shops gachapon /game/gachapon 百宝箱 Gachapon
8417 world events dailycheckinconfig /game/dailyCheckinConfig 每日签到 Daily check-in
8418 world events dailygiftconfig /game/dailyGiftConfig 每日礼物 Daily gifts
8419 world events witchforest /game/witchForest 魔女森林 Witch forest
8420 world events breakthroughstone /game/breakthroughStone 突破石 Breakthrough stones
8421 trade sponsor sponsortiers /game/sponsorTiers 赞助档位 Sponsor tiers
8422 trade sponsor sponsorlist /game/sponsorList 赞助列表 Sponsor records
8423 tools resources assethub /client/assetHub 游戏资源中心 Asset center
8424 tools resources path /client/path 客户端路径 Client paths
8425 tools resources windowcashshopsync /client/windowCashShopSync 新商城客户端同步 Shop synchronization
8426 tools resources skillscheme /client/skillScheme 技改方案 Skill schemes
8427 tools resources sidemenu /game/sideMenu 侧栏菜单 Sidebar menu'''


def parse():
    pages = {}
    contracts = []
    actions = defaultdict(set)
    for spec in PAGES.splitlines():
        uid, folder, group, slug, path, title, en = spec.split(' ', 6)
        if slug in pages or group not in GROUPS:
            raise ValueError(spec)
        pages[slug] = (int(uid), folder, group, path, title, en)
    for folder in ('trade', 'world', 'tools'):
        for raw in (UI / 'views/ops' / folder / 'endpoints.tsv').read_text(encoding='utf-8-sig').splitlines():
            if not raw.strip() or raw.startswith('#'):
                continue
            slug, action, method, path = raw.split('\t')
            if pages[slug][1] != folder or action not in ACTIONS or method not in ('GET','POST','PUT','DELETE'):
                raise ValueError(raw)
            if not re.fullmatch(r'/[a-zA-Z0-9_-]+/v1(?:/(?:[a-zA-Z0-9_-]+|\{[a-zA-Z]+\}))*', path):
                raise ValueError(raw)
            actions[slug].add(action)
            contracts.append('\t'.join([slug, action, method, path, pages[slug][3]]))
    if (len({p[0] for p in pages.values()}) != 27 or len(set(contracts)) != len(contracts)
            or any('list' not in actions[s] for s in pages)):
        raise ValueError('Missing list permission, menu ID conflict or duplicate endpoint')
    return pages, actions, '\n'.join(sorted(contracts)) + '\n'


def render():
    pages, actions, contracts = parse()
    original = (ROOT / 'ruoyi/sql/maple083.sql').read_text(encoding='utf-8')
    base = re.findall(r"SELECT (83\d\d),'[^']+',8300,\d+,'([^']+)','maple/index','([^']+)',1,1,'C','0','0','([^']+)'", original)
    if len(base) != len(ORIGINAL):
        raise ValueError('Check base menu IDs')
    rows, moves, paths, imports = [], [], {}, []
    for key, (gid, path, name, icon) in GROUPS.items():
        rows.append((gid, name, 8300, gid-8330, path, None, 'MapleGroup'+key.title(), 'M', '', icon))
    for (sid, path, name, perm), group in zip(base, ORIGINAL):
        gid, prefix, _, _ = GROUPS[group]
        leaf = path.split('/')[-1]
        paths['/'+path] = '/'+prefix+'/'+leaf
        moves.append((int(sid), gid, leaf, path, name, perm))
    for slug, (uid, folder, group, path, title, en) in pages.items():
        gid, prefix, _, icon = GROUPS[group]
        leaf = 'globalDrop' if slug == 'globaldrop' else path.split('/')[-1]
        paths[path] = '/'+prefix+'/'+leaf
        route_name = 'MapleOps' + slug.capitalize()
        rows.append((uid, title, gid, uid-8380, leaf, 'maple/index', route_name, 'C', 'maple:'+slug+':open', icon))
        for offset, (action, label) in enumerate(ACTIONS.items()):
            if action in actions[slug] and offset:
                rows.append((uid*10+offset, title+label, uid, offset, '', None, '', 'F', 'maple:'+slug+':'+action, '#'))
        captions = ', '.join(repr(s) for s in ACTIONS if s in actions[slug])
        imports.append(f"  {{ slug: '{slug}', path: '{path}', group: '{group}' as const, zh: '{title}', en: '{en}',\n"
                       f"    actions: [{captions}], name: '{route_name}', component: () => import('@maple/views/ops/{folder}/{slug}.vue') }},")
    if len(paths) != 40 or len(set(paths.values())) != len(paths):
        raise ValueError('Ambiguous route')
    ts = ("// Generated by tools/ruoyi083/operations.py. Review the endpoint tables before regeneration.\n"
          "export const groupedPaths: Record<string, string> = " + json.dumps(paths, indent=2, ensure_ascii=False).replace('"', "'")
          + "\nexport const operationPages = [\n" + '\n'.join(imports) + '\n]\n')
    yield ROOT / 'gms-server/src/main/resources/management/operations.tsv', contracts
    yield ROOT / 'ruoyi/ruoyi-admin/src/main/resources/maple/operations.tsv', contracts
    yield UI / 'router/operations.ts', ts
    yield ROOT / 'ruoyi/sql/maple-operations.sql', menu_sql(rows, moves)


def menu_sql(rows, moves):
    def value(v):
        if v is None:
            return 'NULL'
        if isinstance(v, int):
            return str(v)
        return "'" + v.replace("'", "''") + "'"

    sql = [
        '-- 仅用于独立若依库，先初始化 maple083.sql。由 tools/ruoyi083/operations.py 生成。',
        '-- 保留已有页面 ID 和角色关联，更新前验证目录、路由和权限标识，冲突中止。',
        'START TRANSACTION;',
        'CREATE TEMPORARY TABLE maple_menu_plan LIKE sys_menu;',
        'INSERT INTO maple_menu_plan (menu_id,menu_name,parent_id,order_num,path,component,route_name,'
        'is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark) VALUES',
    ]
    vals = []
    for uid, name, parent, order, path, component, rt, kind, perm, icon in rows:
        fields = [uid,name,parent,order,path,component,rt,1,1,kind,0,0,perm,icon,'admin']
        vals.append('(' + ','.join(map(value, fields)) + ",NOW(),'083 游戏管理')")
    sql.extend([',\n'.join(vals)+';',
        'CREATE TEMPORARY TABLE maple_move (id BIGINT PRIMARY KEY, target BIGINT, leaf VARCHAR(128),',
        '  old_path VARCHAR(128), route_name VARCHAR(128), perms VARCHAR(100));',
        'INSERT INTO maple_move VALUES',
        ',\n'.join('(' + ','.join(map(value, row)) + ')' for row in moves)+';',
        '-- 校验不通过时触发主键冲突。客户端须在首个错误时停止并回滚，禁止 --force。',
        'CREATE TEMPORARY TABLE maple_guard (id INT PRIMARY KEY);',
        'INSERT INTO maple_guard VALUES (1);',
        "INSERT INTO maple_guard SELECT 1 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8300 AND parent_id=0 AND path='maple' AND route_name='MapleHub');",
        'INSERT INTO maple_guard SELECT 1 FROM maple_move m LEFT JOIN sys_menu s ON s.menu_id=m.id',
        'WHERE s.menu_id IS NULL OR NOT (s.route_name <=> m.route_name) OR NOT (s.perms <=> m.perms)',
        "  OR NOT (s.component <=> 'maple/index') OR NOT ((s.parent_id=8300 AND s.path=m.old_path) OR (s.parent_id=m.target AND s.path=m.leaf)) LIMIT 1;",
        'INSERT INTO maple_guard SELECT 1 FROM maple_menu_plan p JOIN sys_menu s ON p.menu_id=s.menu_id',
        'WHERE NOT (p.parent_id <=> s.parent_id AND p.path <=> s.path AND p.route_name <=> s.route_name',
        ' AND p.perms <=> s.perms AND p.menu_type <=> s.menu_type AND p.component <=> s.component) LIMIT 1;',
        'INSERT INTO maple_guard SELECT 1 FROM maple_menu_plan p JOIN sys_menu s ON p.menu_id<>s.menu_id',
        " AND ((p.perms<>'' AND p.perms=s.perms) OR (p.route_name<>'' AND p.route_name=s.route_name)",
        " OR (p.parent_id=s.parent_id AND p.path<>'' AND p.path=s.path)) LIMIT 1;",
        'INSERT INTO sys_menu SELECT p.* FROM maple_menu_plan p LEFT JOIN sys_menu s ON s.menu_id=p.menu_id WHERE s.menu_id IS NULL;',
        'UPDATE sys_menu s JOIN maple_move m ON m.id=s.menu_id SET s.parent_id=m.target,s.path=m.leaf WHERE s.parent_id=8300;',
        '-- 只补齐旧页原持有者的父目录，不授予任何新页面或操作。',
        'INSERT INTO sys_role_menu (role_id,menu_id)',
        'SELECT DISTINCT old.role_id,m.target FROM sys_role_menu old JOIN maple_move m ON old.menu_id=m.id',
        ' JOIN sys_role_menu hub ON hub.role_id=old.role_id AND hub.menu_id=8300',
        ' LEFT JOIN sys_role_menu existing ON existing.role_id=old.role_id AND existing.menu_id=m.target',
        ' WHERE existing.menu_id IS NULL;',
        'DROP TEMPORARY TABLE maple_guard, maple_move, maple_menu_plan;',
        'COMMIT;', ''])
    return '\n'.join(sql)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    for filename, content in render():
        if args.check:
            if filename.read_text(encoding='utf-8') != content:
                raise SystemExit('Out of date: ' + filename.name)
        else:
            filename.parent.mkdir(exist_ok=True, parents=True)
            filename.write_text(content, encoding='utf-8', newline='\n')
        print(filename.name, len(content.splitlines()))
