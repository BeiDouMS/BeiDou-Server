-- 仅用于独立若依库，先初始化 maple083.sql。由 tools/ruoyi083/operations.py 生成。
-- 保留已有页面 ID 和角色关联，更新前验证目录、路由和权限标识，冲突中止。
START TRANSACTION;
CREATE TEMPORARY TABLE maple_menu_plan LIKE sys_menu;
INSERT INTO maple_menu_plan (menu_id,menu_name,parent_id,order_num,path,component,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark) VALUES
(8331,'工作与查询',8300,1,'dashboard',NULL,'MapleGroupDesk',1,1,'M',0,0,'','dashboard','admin',NOW(),'083 游戏管理'),
(8332,'玩家与风控',8300,2,'account',NULL,'MapleGroupPlayers',1,1,'M',0,0,'','user','admin',NOW(),'083 游戏管理'),
(8333,'运营与脚本',8300,3,'operations',NULL,'MapleGroupOperations',1,1,'M',0,0,'','edit','admin',NOW(),'083 游戏管理'),
(8334,'世界与副本',8300,4,'world',NULL,'MapleGroupWorld',1,1,'M',0,0,'','international','admin',NOW(),'083 游戏管理'),
(8335,'商店与掉落',8300,5,'shops',NULL,'MapleGroupShops',1,1,'M',0,0,'','shopping','admin',NOW(),'083 游戏管理'),
(8336,'活动与福利',8300,6,'events',NULL,'MapleGroupEvents',1,1,'M',0,0,'','date','admin',NOW(),'083 游戏管理'),
(8337,'赞助与流水',8300,7,'management',NULL,'MapleGroupSponsor',1,1,'M',0,0,'','money','admin',NOW(),'083 游戏管理'),
(8338,'客户端与资源',8300,8,'client',NULL,'MapleGroupResources',1,1,'M',0,0,'','tree','admin',NOW(),'083 游戏管理'),
(8339,'游戏授权与审计',8300,9,'system',NULL,'MapleGroupSystem',1,1,'M',0,0,'','lock','admin',NOW(),'083 游戏管理'),
(8401,'资料查询',8331,21,'informationSearch','maple/index','MapleOpsInformationsearch',1,1,'C',0,0,'maple:informationsearch:open','dashboard','admin',NOW(),'083 游戏管理'),
(8402,'自动封禁',8332,22,'autoban','maple/index','MapleOpsAutoban',1,1,'C',0,0,'maple:autoban:open','user','admin',NOW(),'083 游戏管理'),
(84021,'自动封禁新增与修改',8402,1,'',NULL,'',1,1,'F',0,0,'maple:autoban:edit','#','admin',NOW(),'083 游戏管理'),
(8403,'游戏参数',8333,23,'config','maple/index','MapleOpsConfig',1,1,'C',0,0,'maple:config:open','edit','admin',NOW(),'083 游戏管理'),
(84031,'游戏参数新增与修改',8403,1,'',NULL,'',1,1,'F',0,0,'maple:config:edit','#','admin',NOW(),'083 游戏管理'),
(84032,'游戏参数删除与重置',8403,2,'',NULL,'',1,1,'F',0,0,'maple:config:remove','#','admin',NOW(),'083 游戏管理'),
(84033,'游戏参数发布与执行',8403,3,'',NULL,'',1,1,'F',0,0,'maple:config:publish','#','admin',NOW(),'083 游戏管理'),
(84034,'游戏参数导出',8403,4,'',NULL,'',1,1,'F',0,0,'maple:config:export','#','admin',NOW(),'083 游戏管理'),
(8404,'文件管理',8333,24,'file','maple/index','MapleOpsFile',1,1,'C',0,0,'maple:file:open','edit','admin',NOW(),'083 游戏管理'),
(84043,'文件管理发布与执行',8404,3,'',NULL,'',1,1,'F',0,0,'maple:file:publish','#','admin',NOW(),'083 游戏管理'),
(8405,'低代码脚本',8333,25,'lowCodeScript','maple/index','MapleOpsLowcodescript',1,1,'C',0,0,'maple:lowcodescript:open','edit','admin',NOW(),'083 游戏管理'),
(84052,'低代码脚本删除与重置',8405,2,'',NULL,'',1,1,'F',0,0,'maple:lowcodescript:remove','#','admin',NOW(),'083 游戏管理'),
(84053,'低代码脚本发布与执行',8405,3,'',NULL,'',1,1,'F',0,0,'maple:lowcodescript:publish','#','admin',NOW(),'083 游戏管理'),
(8406,'野外BOSS',8334,26,'wildBoss','maple/index','MapleOpsWildboss',1,1,'C',0,0,'maple:wildboss:open','international','admin',NOW(),'083 游戏管理'),
(84061,'野外BOSS新增与修改',8406,1,'',NULL,'',1,1,'F',0,0,'maple:wildboss:edit','#','admin',NOW(),'083 游戏管理'),
(84063,'野外BOSS发布与执行',8406,3,'',NULL,'',1,1,'F',0,0,'maple:wildboss:publish','#','admin',NOW(),'083 游戏管理'),
(8407,'远征BOSS',8334,27,'expeditionBoss','maple/index','MapleOpsExpeditionboss',1,1,'C',0,0,'maple:expeditionboss:open','international','admin',NOW(),'083 游戏管理'),
(84071,'远征BOSS新增与修改',8407,1,'',NULL,'',1,1,'F',0,0,'maple:expeditionboss:edit','#','admin',NOW(),'083 游戏管理'),
(84072,'远征BOSS删除与重置',8407,2,'',NULL,'',1,1,'F',0,0,'maple:expeditionboss:remove','#','admin',NOW(),'083 游戏管理'),
(8408,'天气管理',8334,28,'weather','maple/index','MapleOpsWeather',1,1,'C',0,0,'maple:weather:open','international','admin',NOW(),'083 游戏管理'),
(84081,'天气管理新增与修改',8408,1,'',NULL,'',1,1,'F',0,0,'maple:weather:edit','#','admin',NOW(),'083 游戏管理'),
(84082,'天气管理删除与重置',8408,2,'',NULL,'',1,1,'F',0,0,'maple:weather:remove','#','admin',NOW(),'083 游戏管理'),
(84083,'天气管理发布与执行',8408,3,'',NULL,'',1,1,'F',0,0,'maple:weather:publish','#','admin',NOW(),'083 游戏管理'),
(8409,'天气元素规则',8334,29,'weatherElement','maple/index','MapleOpsWeatherelement',1,1,'C',0,0,'maple:weatherelement:open','international','admin',NOW(),'083 游戏管理'),
(84091,'天气元素规则新增与修改',8409,1,'',NULL,'',1,1,'F',0,0,'maple:weatherelement:edit','#','admin',NOW(),'083 游戏管理'),
(84092,'天气元素规则删除与重置',8409,2,'',NULL,'',1,1,'F',0,0,'maple:weatherelement:remove','#','admin',NOW(),'083 游戏管理'),
(84093,'天气元素规则发布与执行',8409,3,'',NULL,'',1,1,'F',0,0,'maple:weatherelement:publish','#','admin',NOW(),'083 游戏管理'),
(8410,'元素系统热配置',8334,30,'elemental','maple/index','MapleOpsElemental',1,1,'C',0,0,'maple:elemental:open','international','admin',NOW(),'083 游戏管理'),
(84101,'元素系统热配置新增与修改',8410,1,'',NULL,'',1,1,'F',0,0,'maple:elemental:edit','#','admin',NOW(),'083 游戏管理'),
(8411,'商城',8335,31,'cashShop','maple/index','MapleOpsCashshop',1,1,'C',0,0,'maple:cashshop:open','shopping','admin',NOW(),'083 游戏管理'),
(84113,'商城发布与执行',8411,3,'',NULL,'',1,1,'F',0,0,'maple:cashshop:publish','#','admin',NOW(),'083 游戏管理'),
(8412,'NPC商店',8335,32,'npcShop','maple/index','MapleOpsNpcshop',1,1,'C',0,0,'maple:npcshop:open','shopping','admin',NOW(),'083 游戏管理'),
(84121,'NPC商店新增与修改',8412,1,'',NULL,'',1,1,'F',0,0,'maple:npcshop:edit','#','admin',NOW(),'083 游戏管理'),
(84122,'NPC商店删除与重置',8412,2,'',NULL,'',1,1,'F',0,0,'maple:npcshop:remove','#','admin',NOW(),'083 游戏管理'),
(8413,'新商城数据',8335,33,'windowCashShop','maple/index','MapleOpsWindowcashshop',1,1,'C',0,0,'maple:windowcashshop:open','shopping','admin',NOW(),'083 游戏管理'),
(84131,'新商城数据新增与修改',8413,1,'',NULL,'',1,1,'F',0,0,'maple:windowcashshop:edit','#','admin',NOW(),'083 游戏管理'),
(84132,'新商城数据删除与重置',8413,2,'',NULL,'',1,1,'F',0,0,'maple:windowcashshop:remove','#','admin',NOW(),'083 游戏管理'),
(84133,'新商城数据发布与执行',8413,3,'',NULL,'',1,1,'F',0,0,'maple:windowcashshop:publish','#','admin',NOW(),'083 游戏管理'),
(8414,'怪物爆率',8335,34,'drop','maple/index','MapleOpsDrop',1,1,'C',0,0,'maple:drop:open','shopping','admin',NOW(),'083 游戏管理'),
(84141,'怪物爆率新增与修改',8414,1,'',NULL,'',1,1,'F',0,0,'maple:drop:edit','#','admin',NOW(),'083 游戏管理'),
(84142,'怪物爆率删除与重置',8414,2,'',NULL,'',1,1,'F',0,0,'maple:drop:remove','#','admin',NOW(),'083 游戏管理'),
(8415,'全局爆率',8335,35,'globalDrop','maple/index','MapleOpsGlobaldrop',1,1,'C',0,0,'maple:globaldrop:open','shopping','admin',NOW(),'083 游戏管理'),
(84151,'全局爆率新增与修改',8415,1,'',NULL,'',1,1,'F',0,0,'maple:globaldrop:edit','#','admin',NOW(),'083 游戏管理'),
(84152,'全局爆率删除与重置',8415,2,'',NULL,'',1,1,'F',0,0,'maple:globaldrop:remove','#','admin',NOW(),'083 游戏管理'),
(8416,'百宝箱',8335,36,'gachapon','maple/index','MapleOpsGachapon',1,1,'C',0,0,'maple:gachapon:open','shopping','admin',NOW(),'083 游戏管理'),
(84161,'百宝箱新增与修改',8416,1,'',NULL,'',1,1,'F',0,0,'maple:gachapon:edit','#','admin',NOW(),'083 游戏管理'),
(84162,'百宝箱删除与重置',8416,2,'',NULL,'',1,1,'F',0,0,'maple:gachapon:remove','#','admin',NOW(),'083 游戏管理'),
(8417,'每日签到',8336,37,'dailyCheckinConfig','maple/index','MapleOpsDailycheckinconfig',1,1,'C',0,0,'maple:dailycheckinconfig:open','date','admin',NOW(),'083 游戏管理'),
(84171,'每日签到新增与修改',8417,1,'',NULL,'',1,1,'F',0,0,'maple:dailycheckinconfig:edit','#','admin',NOW(),'083 游戏管理'),
(84173,'每日签到发布与执行',8417,3,'',NULL,'',1,1,'F',0,0,'maple:dailycheckinconfig:publish','#','admin',NOW(),'083 游戏管理'),
(8418,'每日礼物',8336,38,'dailyGiftConfig','maple/index','MapleOpsDailygiftconfig',1,1,'C',0,0,'maple:dailygiftconfig:open','date','admin',NOW(),'083 游戏管理'),
(84181,'每日礼物新增与修改',8418,1,'',NULL,'',1,1,'F',0,0,'maple:dailygiftconfig:edit','#','admin',NOW(),'083 游戏管理'),
(84183,'每日礼物发布与执行',8418,3,'',NULL,'',1,1,'F',0,0,'maple:dailygiftconfig:publish','#','admin',NOW(),'083 游戏管理'),
(8419,'魔女森林',8336,39,'witchForest','maple/index','MapleOpsWitchforest',1,1,'C',0,0,'maple:witchforest:open','date','admin',NOW(),'083 游戏管理'),
(84191,'魔女森林新增与修改',8419,1,'',NULL,'',1,1,'F',0,0,'maple:witchforest:edit','#','admin',NOW(),'083 游戏管理'),
(84192,'魔女森林删除与重置',8419,2,'',NULL,'',1,1,'F',0,0,'maple:witchforest:remove','#','admin',NOW(),'083 游戏管理'),
(84193,'魔女森林发布与执行',8419,3,'',NULL,'',1,1,'F',0,0,'maple:witchforest:publish','#','admin',NOW(),'083 游戏管理'),
(8420,'突破石',8336,40,'breakthroughStone','maple/index','MapleOpsBreakthroughstone',1,1,'C',0,0,'maple:breakthroughstone:open','date','admin',NOW(),'083 游戏管理'),
(84201,'突破石新增与修改',8420,1,'',NULL,'',1,1,'F',0,0,'maple:breakthroughstone:edit','#','admin',NOW(),'083 游戏管理'),
(84202,'突破石删除与重置',8420,2,'',NULL,'',1,1,'F',0,0,'maple:breakthroughstone:remove','#','admin',NOW(),'083 游戏管理'),
(84203,'突破石发布与执行',8420,3,'',NULL,'',1,1,'F',0,0,'maple:breakthroughstone:publish','#','admin',NOW(),'083 游戏管理'),
(8421,'赞助档位',8337,41,'sponsorTiers','maple/index','MapleOpsSponsortiers',1,1,'C',0,0,'maple:sponsortiers:open','money','admin',NOW(),'083 游戏管理'),
(84211,'赞助档位新增与修改',8421,1,'',NULL,'',1,1,'F',0,0,'maple:sponsortiers:edit','#','admin',NOW(),'083 游戏管理'),
(84212,'赞助档位删除与重置',8421,2,'',NULL,'',1,1,'F',0,0,'maple:sponsortiers:remove','#','admin',NOW(),'083 游戏管理'),
(84213,'赞助档位发布与执行',8421,3,'',NULL,'',1,1,'F',0,0,'maple:sponsortiers:publish','#','admin',NOW(),'083 游戏管理'),
(8422,'赞助列表',8337,42,'sponsorList','maple/index','MapleOpsSponsorlist',1,1,'C',0,0,'maple:sponsorlist:open','money','admin',NOW(),'083 游戏管理'),
(8423,'游戏资源中心',8338,43,'assetHub','maple/index','MapleOpsAssethub',1,1,'C',0,0,'maple:assethub:open','tree','admin',NOW(),'083 游戏管理'),
(84233,'游戏资源中心发布与执行',8423,3,'',NULL,'',1,1,'F',0,0,'maple:assethub:publish','#','admin',NOW(),'083 游戏管理'),
(8424,'客户端路径',8338,44,'path','maple/index','MapleOpsPath',1,1,'C',0,0,'maple:path:open','tree','admin',NOW(),'083 游戏管理'),
(84241,'客户端路径新增与修改',8424,1,'',NULL,'',1,1,'F',0,0,'maple:path:edit','#','admin',NOW(),'083 游戏管理'),
(8425,'新商城客户端同步',8338,45,'windowCashShopSync','maple/index','MapleOpsWindowcashshopsync',1,1,'C',0,0,'maple:windowcashshopsync:open','tree','admin',NOW(),'083 游戏管理'),
(84251,'新商城客户端同步新增与修改',8425,1,'',NULL,'',1,1,'F',0,0,'maple:windowcashshopsync:edit','#','admin',NOW(),'083 游戏管理'),
(84253,'新商城客户端同步发布与执行',8425,3,'',NULL,'',1,1,'F',0,0,'maple:windowcashshopsync:publish','#','admin',NOW(),'083 游戏管理'),
(8426,'技改方案',8338,46,'skillScheme','maple/index','MapleOpsSkillscheme',1,1,'C',0,0,'maple:skillscheme:open','tree','admin',NOW(),'083 游戏管理'),
(84261,'技改方案新增与修改',8426,1,'',NULL,'',1,1,'F',0,0,'maple:skillscheme:edit','#','admin',NOW(),'083 游戏管理'),
(84263,'技改方案发布与执行',8426,3,'',NULL,'',1,1,'F',0,0,'maple:skillscheme:publish','#','admin',NOW(),'083 游戏管理'),
(8427,'侧栏菜单',8338,47,'sideMenu','maple/index','MapleOpsSidemenu',1,1,'C',0,0,'maple:sidemenu:open','tree','admin',NOW(),'083 游戏管理'),
(84273,'侧栏菜单发布与执行',8427,3,'',NULL,'',1,1,'F',0,0,'maple:sidemenu:publish','#','admin',NOW(),'083 游戏管理');
CREATE TEMPORARY TABLE maple_move (id BIGINT PRIMARY KEY, target BIGINT, leaf VARCHAR(128),
  old_path VARCHAR(128), route_name VARCHAR(128), perms VARCHAR(100));
INSERT INTO maple_move VALUES
(8301,8331,'workplace','dashboard/workplace','MapleWorkplace','maple:workplace:open'),
(8302,8332,'list','account/list','MapleAccounts','maple:accounts:open'),
(8303,8332,'player','account/player','MaplePlayers','maple:players:open'),
(8304,8332,'inventory','game/inventory','MapleInventory','maple:inventory:open'),
(8305,8333,'commandInfo','game/commandInfo','MapleCommands','maple:commands:open'),
(8306,8334,'partyQuest','game/partyQuest','MapleQuests','maple:quests:open'),
(8307,8336,'giftBag','game/giftBag','MapleGifts','maple:gifts:open'),
(8308,8336,'cdk','game/cdk','MapleCdk','maple:cdk:open'),
(8309,8333,'content','management/content','MapleContent','maple:content:open'),
(8310,8335,'products','management/products','MapleProducts','maple:products:open'),
(8311,8337,'orders','management/orders','MapleOrders','maple:orders:open'),
(8312,8339,'access','system/access','MapleAccess','maple:access:open'),
(8313,8339,'audit','system/audit','MapleAudit','maple:audit:open');
-- 校验不通过时触发主键冲突。客户端须在首个错误时停止并回滚，禁止 --force。
CREATE TEMPORARY TABLE maple_guard (id INT PRIMARY KEY);
INSERT INTO maple_guard VALUES (1);
INSERT INTO maple_guard SELECT 1 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id=8300 AND parent_id=0 AND path='maple' AND route_name='MapleHub');
INSERT INTO maple_guard SELECT 1 FROM maple_move m LEFT JOIN sys_menu s ON s.menu_id=m.id
WHERE s.menu_id IS NULL OR NOT (s.route_name <=> m.route_name) OR NOT (s.perms <=> m.perms)
  OR NOT (s.component <=> 'maple/index') OR NOT ((s.parent_id=8300 AND s.path=m.old_path) OR (s.parent_id=m.target AND s.path=m.leaf)) LIMIT 1;
INSERT INTO maple_guard SELECT 1 FROM maple_menu_plan p JOIN sys_menu s ON p.menu_id=s.menu_id
WHERE NOT (p.parent_id <=> s.parent_id AND p.path <=> s.path AND p.route_name <=> s.route_name
 AND p.perms <=> s.perms AND p.menu_type <=> s.menu_type AND p.component <=> s.component) LIMIT 1;
INSERT INTO maple_guard SELECT 1 FROM maple_menu_plan p JOIN sys_menu s ON p.menu_id<>s.menu_id
 AND ((p.perms<>'' AND p.perms=s.perms) OR (p.route_name<>'' AND p.route_name=s.route_name)
 OR (p.parent_id=s.parent_id AND p.path<>'' AND p.path=s.path)) LIMIT 1;
INSERT INTO sys_menu SELECT p.* FROM maple_menu_plan p LEFT JOIN sys_menu s ON s.menu_id=p.menu_id WHERE s.menu_id IS NULL;
UPDATE sys_menu s JOIN maple_move m ON m.id=s.menu_id SET s.parent_id=m.target,s.path=m.leaf WHERE s.parent_id=8300;
-- 只补齐旧页原持有者的父目录，不授予任何新页面或操作。
INSERT INTO sys_role_menu (role_id,menu_id)
SELECT DISTINCT old.role_id,m.target FROM sys_role_menu old JOIN maple_move m ON old.menu_id=m.id
 JOIN sys_role_menu hub ON hub.role_id=old.role_id AND hub.menu_id=8300
 LEFT JOIN sys_role_menu existing ON existing.role_id=old.role_id AND existing.menu_id=m.target
 WHERE existing.menu_id IS NULL;
DROP TEMPORARY TABLE maple_guard, maple_move, maple_menu_plan;
COMMIT;
