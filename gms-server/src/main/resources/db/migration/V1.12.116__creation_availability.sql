-- 083 与 192 共用创角开关。只补缺项，已有运营设置和老角色保持不变。
INSERT INTO `game_config` (`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'server', 'Game Mechanics', 'java.lang.Boolean', d.code, d.initial_value, d.code, NOW()
FROM (
    SELECT 'enable_cannoneer' AS code, 'true' AS initial_value
    UNION ALL SELECT 'enable_pathfinder', 'false'
    UNION ALL SELECT 'enable_mercedes', 'false'
) d
WHERE NOT EXISTS (
    SELECT 1 FROM `game_config` c WHERE c.config_type = 'server' AND c.config_code = d.code
);

INSERT INTO `lang_resources` (`lang_type`, `lang_base`, `lang_code`, `lang_value`, `lang_extend`)
SELECT d.locale, 'game_config', d.code, d.label_text, NULL
FROM (
    SELECT 'zh-CN' AS locale, 'enable_cannoneer' AS code, '允许创建火炮手（需同时开启冒险家）' AS label_text
    UNION ALL SELECT 'en-US', 'enable_cannoneer', 'Allow new Cannoneers when Adventurer creation is enabled'
    UNION ALL SELECT 'zh-CN', 'enable_pathfinder', '允许创建古迹猎人（需同时开启冒险家并具备技能与装备模板）'
    UNION ALL SELECT 'en-US', 'enable_pathfinder', 'Allow new Pathfinders when Adventurer creation is enabled and skill and equipment data are available'
    UNION ALL SELECT 'zh-CN', 'enable_mercedes', '允许创建双弩精灵（需具备技能与装备模板）'
    UNION ALL SELECT 'en-US', 'enable_mercedes', 'Allow new Mercedes characters when skill and equipment data are available'
) d
WHERE NOT EXISTS (
    SELECT 1 FROM `lang_resources` l WHERE l.lang_type = d.locale AND l.lang_code = d.code
);
