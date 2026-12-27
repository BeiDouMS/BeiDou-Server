-- =====================================================================
-- V1.11.88 聚灵磁珠（地图吸怪道具）全局配置、个人规则、审计日志与反外挂检测表
--
-- 背景：
--   1) 玩家使用不消耗道具「聚灵磁珠（2430099）」在野外无精英/Boss 地图聚怪并重定向刷新点；
--   2) 全局配置与个人名单四层短路裁决（总开关 > 个人黑名单 > 个人白名单覆盖 > 全员全局策略）；
--   3) 服务端权威反第三方吸怪外挂检测引擎（瞬移拉怪/多怪汇聚/隔空打怪/无权高频重放）与取证留痕。
-- 对应：org.gms.server.mobvac.* 与 MobVacController，全部幂等，全表全列中文 COMMENT。
-- =====================================================================

CREATE TABLE IF NOT EXISTS `mob_vac_global_config` (
  `id` TINYINT NOT NULL COMMENT '固定主键 1，全局单行配置，防止重复行冲突',
  `global_enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '系统总开关（最高熔断权）：1=允许按策略开启，0=全服一票否决并立即中止所有在线吸怪地图',
  `access_mode` VARCHAR(16) NOT NULL DEFAULT 'ALL' COMMENT '全局开放模式：ALL=全员开放（在全局时间窗内可用），WHITELIST=仅个人白名单人员可用',
  `global_start_time` DATETIME NULL DEFAULT NULL COMMENT '全员开放起始时间（Asia/Shanghai）；NULL 表示不限开始时间',
  `global_end_time` DATETIME NULL DEFAULT NULL COMMENT '全员开放截止时间（Asia/Shanghai）；NULL 表示永不过期',
  `global_duration_minutes` INT NOT NULL DEFAULT 0 COMMENT '全员单次开启持续时间（分钟）；0=不限时（直到离图/死亡/手动关/截止时间到），>0=单次N分钟到期自动解除',
  `anchor_offset_x` INT NOT NULL DEFAULT 60 COMMENT '安全锚点相对玩家面朝方向的前方水平偏移（px），防止全图怪与角色完全重合造成接触秒杀，范围 0~200',
  `gather_radius` INT NOT NULL DEFAULT 80 COMMENT '吸怪聚拢半径（px），控制器客户端将普通怪约束在此范围内踱步，范围 20~300',
  `portal_safe_radius` INT NOT NULL DEFAULT 180 COMMENT '传送门安全禁区半径（px），玩家距离任一传送门小于此值禁止开启，防进图堵门秒杀',
  `toggle_cooldown_sec` INT NOT NULL DEFAULT 3 COMMENT '同角色连续开关吸怪的防抖冷却时间（秒），0=无冷却',
  `afk_timeout_minutes` INT NOT NULL DEFAULT 15 COMMENT '开启者挂机自动解除时间（分钟）；0=关闭挂机检测，>0=连续N分钟无击杀/移动自动释放地图锁',
  `abort_on_elite_or_boss` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '吸怪运行中检测到精英怪或Boss入场时是否立即自动中止：1=立即中止，0=不中止',
  `forbidden_map_ids` TEXT NULL COMMENT '额外禁止开启吸怪的地图ID列表，英文逗号分隔（叠加在城镇/副本/野外Boss图等硬规则之上）',
  `anticheat_enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '反第三方吸怪外挂检测总开关：1=启用服务端权威检测，0=关闭检测',
  `anticheat_action` VARCHAR(16) NOT NULL DEFAULT 'BAN' COMMENT '达到违规积分阈值时的处置策略：LOG_ONLY=仅记录与GM告警，KICK=强制断线，BAN=调用AutobanFactory自动封禁',
  `rollback_illegal_move` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '检测到非法MoveLife大跨度拉怪时是否拒绝伪造坐标并拉回原位：1=拉回（外挂吸不动），0=仅记分',
  `max_step_distance_px` INT NOT NULL DEFAULT 450 COMMENT '未开合法吸怪时单个MoveLife包允许的最大水平/欧氏位移（px），超过即判瞬移拉怪异常',
  `max_upward_jump_px` INT NOT NULL DEFAULT 220 COMMENT '未开合法吸怪时非飞行怪单个MoveLife包允许的最大垂直向上跃迁（px），超过即判跨平台吸怪',
  `cluster_mob_threshold` INT NOT NULL DEFAULT 5 COMMENT '未开合法吸怪时5秒滑窗内远距普通怪异常高速汇聚到窄区的最少怪数阈值',
  `range_tolerance_px` INT NOT NULL DEFAULT 900 COMMENT '未开合法吸怪时非全屏技能隔空打怪的距离容差上限（px），超过即判本地假吸怪并拦截伤害',
  `score_window_sec` INT NOT NULL DEFAULT 120 COMMENT '反外挂违规积分滑动统计窗口（秒），超窗自动衰减清零',
  `score_threshold` INT NOT NULL DEFAULT 6 COMMENT '时间窗内累计违规积分达到该阈值时执行anticheat_action处置（默认6分防偶发网络抖动误封）',
  `gm_exempt` TINYINT(1) NOT NULL DEFAULT 1 COMMENT 'GM角色是否豁免反第三方吸怪自动检测与处置：1=豁免，0=同普通玩家',
  `updated_by` VARCHAR(64) NOT NULL DEFAULT 'system' COMMENT '最后修改管理员标识，供操作审计追溯',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  PRIMARY KEY (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '地图吸怪（聚灵磁珠）全局配置与反外挂参数表，由 MobVacStore 启动加载并支持后台热更新';

INSERT INTO `mob_vac_global_config` (`id`, `updated_by`)
SELECT 1, 'flyway_init'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `mob_vac_global_config` WHERE `id` = 1);

CREATE TABLE IF NOT EXISTS `mob_vac_user_rule` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键自增ID',
  `target_type` VARCHAR(16) NOT NULL COMMENT '规则绑定维度：CHARACTER=按角色ID生效（优先级高），ACCOUNT=按账号ID生效',
  `target_id` INT NOT NULL COMMENT '目标角色ID（characters.id）或账号ID（accounts.id）',
  `target_name` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '目标角色名或账号名快照，便于后台检索与审计展示',
  `rule_mode` VARCHAR(16) NOT NULL DEFAULT 'ALLOW' COMMENT '规则类型：ALLOW=个人白名单/特权覆盖，DENY=个人黑名单禁用（优先级仅次于总开关）',
  `enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '该条个人规则是否启用：1=生效，0=停用（停用后退回全局裁决）',
  `window_mode` VARCHAR(16) NOT NULL DEFAULT 'INHERIT' COMMENT '个人时间窗策略（ALLOW生效）：INHERIT=继承全局起止时间，CUSTOM=使用个人start_time~end_time（留空=永不过期）',
  `start_time` DATETIME NULL DEFAULT NULL COMMENT '个人规则生效开始时间（CUSTOM白名单或定时黑名单）；NULL=立即生效',
  `end_time` DATETIME NULL DEFAULT NULL COMMENT '个人规则生效截止时间（CUSTOM白名单或定时黑名单）；NULL=永不过期',
  `duration_mode` VARCHAR(16) NOT NULL DEFAULT 'INHERIT' COMMENT '个人单次持续时长策略（ALLOW生效）：INHERIT=继承全局，UNLIMITED=个人不限时(0)，CUSTOM=使用个人duration_minutes',
  `duration_minutes` INT NOT NULL DEFAULT 0 COMMENT '个人自定义单次持续分钟数（duration_mode=CUSTOM 时生效，0视为不限时）',
  `remark` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '管理员配置说明或封禁原因备注',
  `created_by` VARCHAR(64) NOT NULL DEFAULT 'system' COMMENT '创建管理员',
  `updated_by` VARCHAR(64) NOT NULL DEFAULT 'system' COMMENT '最后修改管理员',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mob_vac_target` (`target_type`, `target_id`),
  KEY `idx_mob_vac_rule_mode` (`rule_mode`, `enabled`),
  KEY `idx_mob_vac_target_name` (`target_name`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '地图吸怪个人名单与差异化配置表：支持按账号/角色配置白名单特权与黑名单禁令';

CREATE TABLE IF NOT EXISTS `mob_vac_audit_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键自增ID',
  `event_type` VARCHAR(40) NOT NULL COMMENT '审计事件类型：OPEN_OK/MANUAL_CLOSE/AUTO_CLOSE_*/DENY_*/ADMIN_*',
  `actor_type` VARCHAR(16) NOT NULL DEFAULT 'PLAYER' COMMENT '触发主体类型：PLAYER=游戏玩家，ADMIN=后台管理员，SYSTEM=定时/自动机制',
  `account_id` INT NOT NULL DEFAULT 0 COMMENT '关联账号ID，0=非玩家/全局操作',
  `character_id` INT NOT NULL DEFAULT 0 COMMENT '关联角色ID，0=非玩家/全局操作',
  `character_name` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '关联角色名或管理员操作名',
  `channel_id` INT NOT NULL DEFAULT 0 COMMENT '所在频道ID，0=非地图事件',
  `map_id` INT NOT NULL DEFAULT 0 COMMENT '所在地图ID，0=非地图事件',
  `anchor_x` INT NOT NULL DEFAULT 0 COMMENT '开启锚点X坐标，非开启事件为0',
  `anchor_y` INT NOT NULL DEFAULT 0 COMMENT '开启锚点Y坐标，非开启事件为0',
  `policy_source` VARCHAR(32) NOT NULL DEFAULT '' COMMENT '命中的策略来源：GLOBAL/CHAR_ALLOW/ACCT_ALLOW/CHAR_DENY/ACCT_DENY/ADMIN',
  `duration_minutes` INT NOT NULL DEFAULT 0 COMMENT '本次生效的单次时长（分钟），0=不限时或非开启事件',
  `result` VARCHAR(16) NOT NULL DEFAULT 'OK' COMMENT '执行结果：OK=成功，DENY=拒绝，WARN=告警',
  `reason` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '结果说明或拒绝/解除原因',
  `detail_json` TEXT NULL COMMENT '扩展结构化快照（配置变更前后值、强关目标列表等JSON）',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '事件发生时间',
  PRIMARY KEY (`id`),
  KEY `idx_mob_vac_audit_time` (`created_at`),
  KEY `idx_mob_vac_audit_event` (`event_type`, `created_at`),
  KEY `idx_mob_vac_audit_char` (`character_id`, `created_at`),
  KEY `idx_mob_vac_audit_map` (`map_id`, `created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '地图吸怪全链路操作审计日志表：留存玩家开关/拒绝/自动解除及管理员全部热配置与强关记录';

CREATE TABLE IF NOT EXISTS `mob_vac_detect_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键自增ID',
  `detect_type` VARCHAR(32) NOT NULL COMMENT '违规检测类型：MOB_TELEPORT_VAC/MOB_CLUSTER_VAC/MOB_RANGE_VAC/UNAUTHORIZED_VAC_SPAM',
  `account_id` INT NOT NULL DEFAULT 0 COMMENT '涉事账号ID',
  `character_id` INT NOT NULL DEFAULT 0 COMMENT '涉事角色ID',
  `character_name` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '涉事角色名称',
  `channel_id` INT NOT NULL DEFAULT 0 COMMENT '涉事频道ID',
  `map_id` INT NOT NULL DEFAULT 0 COMMENT '涉事地图ID',
  `mob_id` INT NOT NULL DEFAULT 0 COMMENT '涉事怪物模板ID，聚合/重放类为0',
  `mob_oid` INT NOT NULL DEFAULT 0 COMMENT '涉事怪物对象OID，聚合/重放类为0',
  `from_x` INT NOT NULL DEFAULT 0 COMMENT '服务端记录的异常前X坐标',
  `from_y` INT NOT NULL DEFAULT 0 COMMENT '服务端记录的异常前Y坐标',
  `to_x` INT NOT NULL DEFAULT 0 COMMENT '客户端上报的异常后X坐标',
  `to_y` INT NOT NULL DEFAULT 0 COMMENT '客户端上报的异常后Y坐标',
  `distance_px` INT NOT NULL DEFAULT 0 COMMENT '计算出的异常位移/攻击距离（px）',
  `score_delta` INT NOT NULL DEFAULT 1 COMMENT '本次命中的违规积分增量',
  `score_total` INT NOT NULL DEFAULT 1 COMMENT '当前滑动窗口内累计违规总积分',
  `action_taken` VARCHAR(16) NOT NULL DEFAULT 'LOG' COMMENT '本次实际执行的处置动作：LOG/ROLLBACK/KICK/BAN',
  `evidence_json` TEXT NULL COMMENT '完整取证快照JSON（玩家坐标、时间差、聚怪列表、吸怪状态等）',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '检测命中时间',
  PRIMARY KEY (`id`),
  KEY `idx_mob_vac_detect_time` (`created_at`),
  KEY `idx_mob_vac_detect_char` (`character_id`, `created_at`),
  KEY `idx_mob_vac_detect_type` (`detect_type`, `action_taken`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '第三方吸怪外挂服务端检测与封禁取证表，由 MobVacAntiCheatEngine 写入供后台复核';

INSERT INTO `autoban_config` (`type`, `disabled`, `points`, `expire_time`, `description`)
SELECT 'MOB_VAC_HACK', 0, 6, 120000, '非法第三方吸怪检测（伪造MoveLife瞬移拉怪/多怪汇聚/隔空打怪）'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `autoban_config` WHERE `type` = 'MOB_VAC_HACK');
