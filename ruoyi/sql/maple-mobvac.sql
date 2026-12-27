-- 仅用于独立若依库增量注册「吸怪管理」一体化页面与按钮权限（需先执行 maple083.sql 与 maple-operations.sql）。
-- 幂等执行：基于 menu_id=8429 及子按钮 84291/84292/84293，重复执行安全，不覆盖已有权限。
START TRANSACTION;

INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT 8429, '吸怪管理', 8334, 31, 'mobVac', 'maple/index', 'MapleOpsMobvac', 1, 1, 'C', '0', '0', 'maple:mobvac:open', 'international', 'admin', NOW(), '聚灵磁珠（地图吸怪）一体化配置/监控/反外挂/审计'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id = 8429);

INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT 84291, '吸怪配置与名单编辑', 8429, 1, '', NULL, '', 1, 1, 'F', '0', '0', 'maple:mobvac:edit', '#', 'admin', NOW(), '修改全局配置、反外挂参数及个人白名单/黑名单'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id = 84291);

INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT 84292, '吸怪个人规则删除', 8429, 2, '', NULL, '', 1, 1, 'F', '0', '0', 'maple:mobvac:remove', '#', 'admin', NOW(), '删除个人名单规则'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id = 84292);

INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT 84293, '吸怪强关与全服熔断', 8429, 3, '', NULL, '', 1, 1, 'F', '0', '0', 'maple:mobvac:publish', '#', 'admin', NOW(), '单图强关或全服一键熔断关闭吸怪'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id = 84293);

COMMIT;
