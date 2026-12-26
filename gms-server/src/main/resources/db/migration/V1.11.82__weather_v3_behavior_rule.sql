-- 天气系统 3.0 行为与全职业战斗规则表（2026-12-23）
-- 用途：为 9 种天空(0..8)及夜晚叠加层(9)提供物理近战/远程增减伤、顺逆风修正、
--       怪物移速/激化、玩家受击、夜间经验/掉率、环境微状态及打滑/风力缩放配置。
CREATE TABLE IF NOT EXISTS `weather_behavior_rule` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键自增ID',
    `sky_id` TINYINT NOT NULL COMMENT '天空编号：0晴 1雨 2雪 3阴 4雷暴 5暴雪 6落叶 7花瓣 8沙尘暴 9夜晚叠加层，来源 WeatherProfile',
    `phys_melee_mul` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '近战物理伤害倍率，范围 0.75~1.35，1.00表示无加成，由 AbstractDealDamageHandler 读取',
    `phys_ranged_mul` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '远程物理伤害倍率，范围 0.75~1.35，1.00表示无加成，由 AbstractDealDamageHandler 读取',
    `wind_ranged_delta` DECIMAL(4,2) NOT NULL DEFAULT 0.00 COMMENT '顺逆风对远程攻击的额外修正幅度，范围 0.00~0.20，0.00表示无风力修正',
    `mob_speed_mul` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '室外怪物移动与动作节拍倍率，范围 0.80~1.25，通过 0x374A 下发客户端 Mob',
    `mob_aggro_mul` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '室外怪物激化与索敌活跃度系数，范围 0.80~1.30，1.00为常态',
    `player_dmg_taken_mul` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '室外玩家承受怪物伤害倍率，范围 0.75~1.35，由 TakeDamageHandler 读取',
    `exp_mul` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '室外击杀怪物经验倍率，范围 0.80~1.50，由 Monster.distributeExperience 读取',
    `drop_mul` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '室外怪物掉率倍率，范围 0.80~1.50，由 MapleMap.dropFromMonster 读取',
    `status_code` TINYINT NOT NULL DEFAULT 0 COMMENT '主导环境微状态码：0无 1潮湿 2霜寒 3风沙 4夜视警觉 5暖阳活力，下发客户端 HUD 与动作系统',
    `slip_scale` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '雪地/结冰打滑物理缩放，范围 0.00~1.50，0.00表示关闭打滑',
    `wind_scale` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '风力推力与空中风偏缩放，范围 0.00~1.50，0.00表示关闭风偏',
    `enabled` TINYINT NOT NULL DEFAULT 1 COMMENT '是否启用：1启用 0禁用，禁用时视为 1.00 默认无效果',
    `remark` VARCHAR(255) DEFAULT NULL COMMENT '规则中文说明与运营备注',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_weather_behavior_sky` (`sky_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='天气系统3.0行为、物理互动与全职业战斗倍率规则表';

-- 幂等种子（轻度沉浸 + 策略可控：±10%~20%）
INSERT IGNORE INTO `weather_behavior_rule`
(`sky_id`, `phys_melee_mul`, `phys_ranged_mul`, `wind_ranged_delta`, `mob_speed_mul`, `mob_aggro_mul`, `player_dmg_taken_mul`, `exp_mul`, `drop_mul`, `status_code`, `slip_scale`, `wind_scale`, `enabled`, `remark`)
VALUES
(0, 1.05, 1.05, 0.00, 1.00, 1.00, 0.95, 1.00, 1.00, 5, 0.00, 0.40, 1, '晴朗：暖阳活力，物理微增、受击微降'),
(1, 1.00, 0.95, 0.03, 0.96, 0.95, 1.00, 1.05, 1.05, 1, 0.25, 0.70, 1, '小雨/中雨：潮湿，远程微降、经验掉率微增'),
(2, 1.00, 0.95, 0.04, 0.92, 0.95, 1.00, 1.05, 1.05, 2, 0.85, 0.80, 1, '降雪：霜寒打滑，怪物移速略降'),
(3, 1.00, 1.00, 0.02, 1.00, 1.00, 1.00, 1.00, 1.00, 0, 0.00, 0.60, 1, '阴天：平稳过渡'),
(4, 1.10, 0.90, 0.08, 1.08, 1.12, 1.08, 1.12, 1.10, 1, 0.35, 1.25, 1, '雷暴：狂风电闪，近战破势增伤、远程受风影响、高风险高回报'),
(5, 1.08, 0.90, 0.08, 0.88, 1.05, 1.05, 1.12, 1.10, 2, 1.15, 1.25, 1, '暴雪：强霜寒与打滑，非冰怪变慢、近战重击增伤'),
(6, 1.05, 1.05, 0.03, 1.00, 1.00, 1.00, 1.05, 1.05, 5, 0.00, 0.75, 1, '秋风落叶：舒爽微风，轻度全增益'),
(7, 1.05, 1.05, 0.02, 0.98, 0.95, 0.95, 1.08, 1.08, 5, 0.00, 0.55, 1, '樱花飘落：柔和氛围，经验与掉率轻度提升'),
(8, 1.12, 0.88, 0.10, 1.05, 0.90, 1.05, 1.10, 1.10, 3, 0.10, 1.30, 1, '沙尘暴：风沙迷眼，近战穿透增伤、远程受风沙削弱、怪视野略缩'),
(9, 1.05, 1.00, 0.00, 1.12, 1.18, 1.10, 1.15, 1.10, 4, 1.00, 1.00, 1, '夜晚叠加层：怪物夜行激化，攻击与移速提升，经验+15%掉率+10%');
