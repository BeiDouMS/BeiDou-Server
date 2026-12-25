-- 在完成若依官方初始化的专用库中执行。固定菜单编号，冲突时不覆盖其他菜单或权限。
-- 不向普通角色自动授权，游戏管理操作还需通过游戏管理服务的账号、岗位与审计检查。
START TRANSACTION;

-- 仅隐藏原始宣传链接，管理员可在菜单管理中重新显示。保留所有内置管理功能。
UPDATE sys_menu SET visible='1' WHERE menu_id=4 AND path='http://ruoyi.vip' AND menu_name='若依官网' AND visible='0';

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8300,'游戏管理',0,4,'maple',NULL,'MapleHub',1,1,'M','0','0','','example','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8300 AND path='maple' AND parent_id=0 AND route_name='MapleHub');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8301,'游戏工作台',8300,1,'dashboard/workplace','maple/index','MapleWorkplace',1,1,'C','0','0','maple:workplace:open','dashboard','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8301 AND path='dashboard/workplace' AND parent_id=8300 AND route_name='MapleWorkplace');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8302,'游戏账号',8300,2,'account/list','maple/index','MapleAccounts',1,1,'C','0','0','maple:accounts:open','user','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8302 AND path='account/list' AND parent_id=8300 AND route_name='MapleAccounts');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8303,'玩家管理',8300,3,'account/player','maple/index','MaplePlayers',1,1,'C','0','0','maple:players:open','peoples','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8303 AND path='account/player' AND parent_id=8300 AND route_name='MaplePlayers');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8304,'背包与装备',8300,4,'game/inventory','maple/index','MapleInventory',1,1,'C','0','0','maple:inventory:open','shopping','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8304 AND path='game/inventory' AND parent_id=8300 AND route_name='MapleInventory');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8305,'GM 指令',8300,5,'game/commandInfo','maple/index','MapleCommands',1,1,'C','0','0','maple:commands:open','code','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8305 AND path='game/commandInfo' AND parent_id=8300 AND route_name='MapleCommands');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8306,'组队副本',8300,6,'game/partyQuest','maple/index','MapleQuests',1,1,'C','0','0','maple:quests:open','list','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8306 AND path='game/partyQuest' AND parent_id=8300 AND route_name='MapleQuests');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8307,'礼包管理',8300,7,'game/giftBag','maple/index','MapleGifts',1,1,'C','0','0','maple:gifts:open','example','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8307 AND path='game/giftBag' AND parent_id=8300 AND route_name='MapleGifts');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8308,'CDK 批次',8300,8,'game/cdk','maple/index','MapleCdk',1,1,'C','0','0','maple:cdk:open','validCode','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8308 AND path='game/cdk' AND parent_id=8300 AND route_name='MapleCdk');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8309,'公告与攻略',8300,9,'management/content','maple/index','MapleContent',1,1,'C','0','0','maple:content:open','message','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8309 AND path='management/content' AND parent_id=8300 AND route_name='MapleContent');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8310,'兑换与充值商品',8300,10,'management/products','maple/index','MapleProducts',1,1,'C','0','0','maple:products:open','money','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8310 AND path='management/products' AND parent_id=8300 AND route_name='MapleProducts');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8311,'订单与对账',8300,11,'management/orders','maple/index','MapleOrders',1,1,'C','0','0','maple:orders:open','number','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8311 AND path='management/orders' AND parent_id=8300 AND route_name='MapleOrders');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8312,'游戏岗位与授权',8300,12,'system/access','maple/index','MapleAccess',1,1,'C','0','0','maple:access:open','peoples','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8312 AND path='system/access' AND parent_id=8300 AND route_name='MapleAccess');

INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT 8313,'游戏操作审计',8300,13,'system/audit','maple/index','MapleAudit',1,1,'C','0','0','maple:audit:open','log','admin',NOW(),'083 游戏管理'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8313 AND path='system/audit' AND parent_id=8300 AND route_name='MapleAudit');

COMMIT;
