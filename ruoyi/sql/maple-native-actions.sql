-- 仅用于独立若依库，先执行 maple-operations.sql。保留既有授权，不向普通角色自动发放按钮。
START TRANSACTION;
CREATE TEMPORARY TABLE maple_native LIKE sys_menu;
INSERT INTO maple_native (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark) VALUES
(8801,'开启游戏连接',8301,1,'',NULL,'',1,1,'F','0','0','maple:workplace:start','#','admin',NOW(),'083 workplace / start'),
(8802,'停止游戏接入',8301,2,'',NULL,'',1,1,'F','0','0','maple:workplace:stop','#','admin',NOW(),'083 workplace / stop'),
(8811,'查询账号角色',8302,1,'',NULL,'',1,1,'F','0','0','maple:accounts:query','#','admin',NOW(),'083 accounts / query'),
(8812,'新增账号',8302,2,'',NULL,'',1,1,'F','0','0','maple:accounts:add','#','admin',NOW(),'083 accounts / add'),
(8813,'修改账号',8302,3,'',NULL,'',1,1,'F','0','0','maple:accounts:edit','#','admin',NOW(),'083 accounts / edit'),
(8814,'恢复登录状态',8302,4,'',NULL,'',1,1,'F','0','0','maple:accounts:reset','#','admin',NOW(),'083 accounts / reset'),
(8815,'封禁账号',8302,5,'',NULL,'',1,1,'F','0','0','maple:accounts:ban','#','admin',NOW(),'083 accounts / ban'),
(8816,'解除封禁',8302,6,'',NULL,'',1,1,'F','0','0','maple:accounts:unban','#','admin',NOW(),'083 accounts / unban'),
(8817,'删除空账号',8302,7,'',NULL,'',1,1,'F','0','0','maple:accounts:remove','#','admin',NOW(),'083 accounts / remove'),
(8821,'发放资源',8303,1,'',NULL,'',1,1,'F','0','0','maple:players:grant','#','admin',NOW(),'083 players / grant'),
(8831,'编辑普通物品',8304,1,'',NULL,'',1,1,'F','0','0','maple:inventory:edit','#','admin',NOW(),'083 inventory / edit'),
(8832,'维护装备属性',8304,2,'',NULL,'',1,1,'F','0','0','maple:inventory:equipment','#','admin',NOW(),'083 inventory / equipment'),
(8833,'删除物品装备',8304,3,'',NULL,'',1,1,'F','0','0','maple:inventory:remove','#','admin',NOW(),'083 inventory / remove'),
(8841,'编辑指令',8305,1,'',NULL,'',1,1,'F','0','0','maple:commands:edit','#','admin',NOW(),'083 commands / edit'),
(8851,'修改副本配置',8306,1,'',NULL,'',1,1,'F','0','0','maple:quests:edit','#','admin',NOW(),'083 quests / edit'),
(8852,'匠人街查询',8306,2,'',NULL,'',1,1,'F','0','0','maple:quests:artisan','#','admin',NOW(),'083 quests / artisan'),
(8853,'匠人街重试',8306,3,'',NULL,'',1,1,'F','0','0','maple:quests:retry','#','admin',NOW(),'083 quests / retry'),
(8861,'创建礼包',8307,1,'',NULL,'',1,1,'F','0','0','maple:gifts:add','#','admin',NOW(),'083 gifts / add'),
(8862,'修改礼包',8307,2,'',NULL,'',1,1,'F','0','0','maple:gifts:edit','#','admin',NOW(),'083 gifts / edit'),
(8863,'启停礼包',8307,3,'',NULL,'',1,1,'F','0','0','maple:gifts:toggle','#','admin',NOW(),'083 gifts / toggle'),
(8864,'删除礼包',8307,4,'',NULL,'',1,1,'F','0','0','maple:gifts:remove','#','admin',NOW(),'083 gifts / remove'),
(8871,'创建批次',8308,1,'',NULL,'',1,1,'F','0','0','maple:cdk:add','#','admin',NOW(),'083 cdk / add'),
(8872,'删除批次',8308,2,'',NULL,'',1,1,'F','0','0','maple:cdk:remove','#','admin',NOW(),'083 cdk / remove'),
(8873,'查看卡密',8308,3,'',NULL,'',1,1,'F','0','0','maple:cdk:codes','#','admin',NOW(),'083 cdk / codes'),
(8874,'导出卡密',8308,4,'',NULL,'',1,1,'F','0','0','maple:cdk:export','#','admin',NOW(),'083 cdk / export'),
(8881,'保存内容',8309,1,'',NULL,'',1,1,'F','0','0','maple:content:edit','#','admin',NOW(),'083 content / edit'),
(8882,'删除内容',8309,2,'',NULL,'',1,1,'F','0','0','maple:content:remove','#','admin',NOW(),'083 content / remove'),
(8883,'上下架内容',8309,3,'',NULL,'',1,1,'F','0','0','maple:content:publish','#','admin',NOW(),'083 content / publish'),
(8891,'保存商品草稿',8310,1,'',NULL,'',1,1,'F','0','0','maple:products:edit','#','admin',NOW(),'083 products / edit'),
(8892,'编辑在售商品及上下架',8310,2,'',NULL,'',1,1,'F','0','0','maple:products:publish','#','admin',NOW(),'083 products / publish'),
(8901,'登记收款',8311,1,'',NULL,'',1,1,'F','0','0','maple:orders:receive','#','admin',NOW(),'083 orders / receive'),
(8902,'复核收款',8311,2,'',NULL,'',1,1,'F','0','0','maple:orders:review','#','admin',NOW(),'083 orders / review'),
(8903,'执行发货',8311,3,'',NULL,'',1,1,'F','0','0','maple:orders:deliver','#','admin',NOW(),'083 orders / deliver'),
(8904,'查询对账',8311,4,'',NULL,'',1,1,'F','0','0','maple:orders:reconcile','#','admin',NOW(),'083 orders / reconcile'),
(8911,'维护岗位',8312,1,'',NULL,'',1,1,'F','0','0','maple:access:roles','#','admin',NOW(),'083 access / roles'),
(8912,'分配岗位',8312,2,'',NULL,'',1,1,'F','0','0','maple:access:assign','#','admin',NOW(),'083 access / assign'),
(8921,'查询操作审计',8313,1,'',NULL,'',1,1,'F','0','0','maple:audit:query','#','admin',NOW(),'083 audit / query');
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
