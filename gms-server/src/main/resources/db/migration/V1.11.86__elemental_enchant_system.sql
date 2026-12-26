-- =====================================================================
-- V1.11.86 元素属性伤害系统：装备元素附魔、角色左轮弹位状态与热配置
--
-- 背景：元素伤害系统采用「装备附魔（3/6/9 共鸣）+ 左轮主动切弹」双层融合，
--       主伤害保留技能原生元素（如牧师治愈术 HOLY），独立追伤段按左轮元素结算。
--       本脚本落盘两张业务表与 game_config 热配置项，全部幂等、全列中文 COMMENT。
-- 对应：EquipElementEnchantDO / CharacterElementStateDO 与 ElementalEnchantService，
--       ElementalConfig 读取 type='elemental'、sub_type='system' 下的热配置。
-- 幂等：CREATE TABLE IF NOT EXISTS + INSERT ... WHERE NOT EXISTS，重复执行安全。
-- =====================================================================

CREATE TABLE IF NOT EXISTS `equip_element_enchant` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键自增ID，由 EquipElementEnchantDO.id 映射，无业务语义',
  `inventory_item_id` BIGINT NOT NULL COMMENT '背包物品唯一ID，关联 inventoryitems.inventoryitemid，UNIQUE 保证一件装备仅一条附魔记录',
  `character_id` INT NOT NULL COMMENT '所属角色ID，关联 characters.id，供 ElementalEnchantService 登录按角色批量加载与按角色清理',
  `element_code` TINYINT NOT NULL DEFAULT 0 COMMENT '附魔元素编码：0=无属性/物理，1=火，2=冰，3=雷，4=毒，5=圣，6=暗（ElementCode）',
  `elem_power` INT NOT NULL DEFAULT 0 COMMENT '属强值：0=无加成，>0 参与 M_power=1+power/(powerDivisor+powerDiminish*power) 递减公式',
  `elem_penetration` INT NOT NULL DEFAULT 0 COMMENT '属性穿透基点：10000=100%，1500=15%，单件上限5000(50%)；≥3000 或 6件共鸣可破免',
  `bonus_dmg_ratio` INT NOT NULL DEFAULT 0 COMMENT '元素追伤转化率加成基点：10000=100%，基础1500(15%)+装备词条，上限12000(120%)',
  `weak_mult_bonus` INT NOT NULL DEFAULT 0 COMMENT '克制倍率加成基点：10000=100%，500=+5%，叠加后克制倍率上限185%',
  `enchant_tier` TINYINT NOT NULL DEFAULT 1 COMMENT '附魔品阶：1~5，1=初始，数值越高代表附魔品质越好',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后附魔/洗炼更新时间，由数据库自动维护',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_equip_elem_inv_item` (`inventory_item_id`),
  KEY `idx_equip_elem_char` (`character_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '装备元素附魔表：逐件装备持久化元素属强/穿透/追伤转化/克制加成与品阶，供 ElementalEnchantService 汇总角色属性池';

CREATE TABLE IF NOT EXISTS `character_element_state` (
  `character_id` INT NOT NULL COMMENT '角色ID主键，关联 characters.id，每个角色一条左轮弹位与激活元素状态',
  `active_element` TINYINT NOT NULL DEFAULT 0 COMMENT '左轮当前激活元素编码：0=物理归零，1=火，2=冰，3=雷，4=毒，5=圣，6=暗',
  `unlocked_mask` TINYINT NOT NULL DEFAULT 0 COMMENT '永久解锁弹位位掩码：bit0=火..bit5=暗，0x3F=全6元素解锁；有效解锁掩码还需与穿戴附魔掩码取并集',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后切弹/解锁更新时间，由数据库自动维护',
  PRIMARY KEY (`character_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '角色元素状态表：持久化左轮激活元素与永久解锁弹位，由 ElementalEnchantService 切弹与解锁时写入';

-- 元素系统热配置：type='elemental'、sub_type='system'，由 ElementalConfig 读取并支持后台热更新
INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'elemental', 'system', 'java.lang.Boolean', 'enabled', 'true', '元素属性伤害系统总开关（true=开启，false=关闭主伤害与追伤结算）', NOW()
WHERE NOT EXISTS (SELECT 1 FROM `game_config` WHERE `config_type` = 'elemental' AND `config_sub_type` = 'system' AND `config_code` = 'enabled');

INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'elemental', 'system', 'java.lang.Integer', 'switch_cooldown_ms', '1000', '左轮切弹服务端冷却时间，毫秒（默认1000ms，0=无冷却）', NOW()
WHERE NOT EXISTS (SELECT 1 FROM `game_config` WHERE `config_type` = 'elemental' AND `config_sub_type` = 'system' AND `config_code` = 'switch_cooldown_ms');

INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'elemental', 'system', 'java.lang.Double', 'power_divisor', '220', '属强收益递减公式分母常数（M_power=1+power/(powerDivisor+powerDiminish*power)）', NOW()
WHERE NOT EXISTS (SELECT 1 FROM `game_config` WHERE `config_type` = 'elemental' AND `config_sub_type` = 'system' AND `config_code` = 'power_divisor');

INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'elemental', 'system', 'java.lang.Double', 'power_diminish', '0.3', '属强收益递减系数（M_power=1+power/(powerDivisor+powerDiminish*power)）', NOW()
WHERE NOT EXISTS (SELECT 1 FROM `game_config` WHERE `config_type` = 'elemental' AND `config_sub_type` = 'system' AND `config_code` = 'power_diminish');

INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'elemental', 'system', 'java.lang.Double', 'off_element_ratio', '0.25', '非激活元素属强折算比例（0.25=其他元素属强总和按25%计入有效属强）', NOW()
WHERE NOT EXISTS (SELECT 1 FROM `game_config` WHERE `config_type` = 'elemental' AND `config_sub_type` = 'system' AND `config_code` = 'off_element_ratio');

INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'elemental', 'system', 'java.lang.Double', 'base_bonus_ratio', '0.15', '元素追伤基础转化率（0.15=主伤害的15%，再乘装备词条与3件共鸣加成）', NOW()
WHERE NOT EXISTS (SELECT 1 FROM `game_config` WHERE `config_type` = 'elemental' AND `config_sub_type` = 'system' AND `config_code` = 'base_bonus_ratio');

INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'elemental', 'system', 'java.lang.Double', 'same_origin_bonus', '0.15', '同源共鸣追伤加成（0.15=技能原生元素与左轮激活元素相同时追伤+15%）', NOW()
WHERE NOT EXISTS (SELECT 1 FROM `game_config` WHERE `config_type` = 'elemental' AND `config_sub_type` = 'system' AND `config_code` = 'same_origin_bonus');

INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'elemental', 'system', 'java.lang.Double', 'weak_base_mult', '1.5', '克制基础倍率（1.5=150%，加上装备/9件共鸣克制加成后上限1.85）', NOW()
WHERE NOT EXISTS (SELECT 1 FROM `game_config` WHERE `config_type` = 'elemental' AND `config_sub_type` = 'system' AND `config_code` = 'weak_base_mult');

INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'elemental', 'system', 'java.lang.Double', 'resist_base_mult', '0.5', '抗性基础倍率（0.5=50%，属性穿透按万分比逐点提升，最高不超过1.0）', NOW()
WHERE NOT EXISTS (SELECT 1 FROM `game_config` WHERE `config_type` = 'elemental' AND `config_sub_type` = 'system' AND `config_code` = 'resist_base_mult');

INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'elemental', 'system', 'java.lang.Double', 'break_immune_pen', '0.30', '破免所需属性穿透阈值（0.30=穿透≥30%可将怪物免疫降级为破免伤害）', NOW()
WHERE NOT EXISTS (SELECT 1 FROM `game_config` WHERE `config_type` = 'elemental' AND `config_sub_type` = 'system' AND `config_code` = 'break_immune_pen');

INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'elemental', 'system', 'java.lang.Double', 'break_immune_mult', '0.25', '破免后对免疫怪造成的伤害倍率（0.25=25%，未破免时免疫钳制为1点）', NOW()
WHERE NOT EXISTS (SELECT 1 FROM `game_config` WHERE `config_type` = 'elemental' AND `config_sub_type` = 'system' AND `config_code` = 'break_immune_mult');

INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'elemental', 'system', 'java.lang.Boolean', 'secondary_line_enabled', 'true', '是否启用独立元素追伤段（true=主伤害之外再结算一段左轮元素追伤并下发0x374F）', NOW()
WHERE NOT EXISTS (SELECT 1 FROM `game_config` WHERE `config_type` = 'elemental' AND `config_sub_type` = 'system' AND `config_code` = 'secondary_line_enabled');
