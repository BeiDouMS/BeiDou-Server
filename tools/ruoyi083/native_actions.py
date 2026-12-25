"""Compile a reviewed 13-page policy for both services and the incremental RuoYi button menu."""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
PAGES = "workplace accounts players inventory commands quests gifts cdk content products orders access audit".split()
# Fixed slots within each page. Do not reorder released actions or reuse retired IDs.
BUTTONS = {
    'workplace': 'start stop', 'accounts': 'query add edit reset ban unban remove',
    'players': 'grant', 'inventory': 'edit equipment remove', 'commands': 'edit',
    'quests': 'edit artisan retry', 'gifts': 'add edit toggle remove', 'cdk': 'add remove codes export',
    'content': 'edit remove publish', 'products': 'edit publish', 'orders': 'receive review deliver reconcile',
    'access': 'roles assign', 'audit': 'query'
}

def render():
    lines, endpoints, actions = [], set(), {}
    for row in (Path(__file__).with_name("native-actions.tsv")).read_text(encoding="utf8").splitlines():
        slug, action, method, path, game, *label = row.split("\t")
        if (slug not in PAGES or method not in ('GET', 'POST') or (method, path) in endpoints
                or not re.fullmatch(r"/[a-zA-Z]+/v1(?:/[a-zA-Z0-9_{}-]+)*", path)
                or not re.fullmatch(r"-|(?:system|game):[a-z]+:[a-z]+", game)):
            raise ValueError(row)
        endpoints.add((method, path))
        if action != 'list':
            if action not in BUTTONS[slug].split() or len(label) != 1 or "'" in label[0]:
                raise ValueError(row)
            if actions.setdefault((slug, action), label[0]) != label[0]:
                raise ValueError(row)
        lines.append("\t".join([slug, action, method, path, game]))
    rows = []
    for i, slug in enumerate(PAGES):
        for j, action in enumerate(BUTTONS[slug].split(), 1):
            identifier = 8800 + i * 10 + j
            label = actions[(slug, action)]
            rows.append(f"({identifier},'{label}',{8301+i},{j},'',NULL,'',1,1,'F','0','0','maple:{slug}:{action}',"
                        f"'#','admin',NOW(),'083 {slug} / {action}')")
    sql = """-- 仅用于独立若依库，先执行 maple-operations.sql。保留既有授权，不向普通角色自动发放按钮。
START TRANSACTION;
CREATE TEMPORARY TABLE maple_native LIKE sys_menu;
INSERT INTO maple_native (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark) VALUES
""" + ",\n".join(rows) + """;
-- 若父级缺失、主键或授权点冲突，触发重复键错误并中断，不覆盖其他菜单。
CREATE TEMPORARY TABLE maple_native_guard (id INT PRIMARY KEY);
INSERT INTO maple_native_guard VALUES (1);
INSERT INTO maple_native_guard
SELECT 1 FROM maple_native n LEFT JOIN sys_menu p ON p.menu_id=n.parent_id
WHERE p.menu_id IS NULL OR p.menu_type<>'C' OR NOT (p.perms <=> CONCAT(SUBSTRING_INDEX(n.perms,':',2),':open'))
   OR EXISTS (SELECT 1 FROM sys_menu s WHERE (s.menu_id=n.menu_id OR s.perms=n.perms)
       AND (s.menu_id<>n.menu_id OR s.menu_type<>'F' OR s.parent_id<>n.parent_id OR NOT (s.perms <=> n.perms)))
   OR (NOT EXISTS (SELECT 1 FROM sys_menu s WHERE s.menu_id=n.menu_id)
       AND EXISTS (SELECT 1 FROM sys_role_menu rm WHERE rm.menu_id=n.menu_id))
LIMIT 1;
INSERT INTO sys_menu SELECT n.* FROM maple_native n LEFT JOIN sys_menu s ON s.menu_id=n.menu_id WHERE s.menu_id IS NULL;
DROP TEMPORARY TABLE maple_native_guard, maple_native;
COMMIT;
"""
    spec = "\n".join(lines) + "\n"
    return {
        'ruoyi/ruoyi-admin/src/main/resources/maple/native-actions.tsv': spec,
        'gms-server/src/main/resources/management/native-actions.tsv': spec,
        'ruoyi/sql/maple-native-actions.sql': sql,
    }


if __name__ == "__main__":
    for name, data in render().items():
        dest = ROOT / name
        if "--check" in sys.argv:
            if dest.read_text(encoding="utf8") != data:
                raise SystemExit("Stale file: " + name)
        else:
            dest.write_text(data, encoding="utf8")
        print(dest.name, len(data.splitlines()))
