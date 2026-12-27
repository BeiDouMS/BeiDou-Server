-- 普通宠物沿用原有装备。白名单和总开关必须同时命中才授予 P 宠能力。
INSERT INTO game_config (config_type, config_sub_type, config_clazz, config_code, config_value, config_desc, update_time)
SELECT 'server', 'Game Mechanics', d.clazz, d.code, d.initial_value, d.code, NOW()
FROM (
    SELECT 'enable_p_pet_pickup' AS code, 'java.lang.Boolean' AS clazz, 'false' AS initial_value
    UNION ALL SELECT 'pet_pickup_rules', 'java.lang.String', '5002360:0:3:0:50;5002197:1:3:300:50'
) d
WHERE NOT EXISTS (
    SELECT 1 FROM game_config c WHERE c.config_type = 'server' AND c.config_code = d.code
);

INSERT INTO lang_resources (lang_type, lang_base, lang_code, lang_value, lang_extend)
SELECT d.locale, 'game_config', d.code, d.label_text, NULL
FROM (
    SELECT 'zh-CN' AS locale, 'enable_p_pet_pickup' AS code, '开启白名单 P 宠拾取，关闭后沿用普通宠物装备' AS label_text
    UNION ALL SELECT 'en-US', 'enable_p_pet_pickup', 'Enable listed P pets. When disabled, normal equipment rules apply.'
    UNION ALL SELECT 'zh-CN', 'pet_pickup_rules', '物品ID:类型:开关:半径:纵向上限，多行用分号隔开。类型 0 普通、1 P 宠。开关 0 禁用、1 道具、2 金币、3 全部。'
    UNION ALL SELECT 'en-US', 'pet_pickup_rules', 'Item ID:kind:flags:radius:max Y, separated by semicolons. Kind 0 normal, 1 P pet. Flags 0 off, 1 items, 2 mesos, 3 both.'
) d
WHERE NOT EXISTS (
    SELECT 1 FROM lang_resources l WHERE l.lang_type = d.locale AND l.lang_code = d.code
);
