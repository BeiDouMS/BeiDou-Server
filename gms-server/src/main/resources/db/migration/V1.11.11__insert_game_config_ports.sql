-- 登录端口与频道起始端口改为后台参数，修改后均需重启服务端生效。
-- login_port：客户端/启动器必须同步改用同一端口，否则无法连接登录服。
-- channel_base_port：频道端口由登录服下发给客户端，客户端无需修改。
INSERT INTO `game_config`(`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'server', 'Net', 'java.lang.Integer', 'login_port', '8484', 'login_port', CURRENT_TIMESTAMP
WHERE NOT EXISTS (
    SELECT 1 FROM `game_config`
    WHERE `config_type` = 'server' AND `config_code` = 'login_port'
);

INSERT INTO `game_config`(`config_type`, `config_sub_type`, `config_clazz`, `config_code`, `config_value`, `config_desc`, `update_time`)
SELECT 'server', 'Net', 'java.lang.Integer', 'channel_base_port', '7575', 'channel_base_port', CURRENT_TIMESTAMP
WHERE NOT EXISTS (
    SELECT 1 FROM `game_config`
    WHERE `config_type` = 'server' AND `config_code` = 'channel_base_port'
);

INSERT INTO `lang_resources`(`lang_type`, `lang_base`, `lang_code`, `lang_value`, `lang_extend`)
SELECT 'zh-CN', 'game_config', 'login_port', '登录端口（默认 8484）。修改后需客户端/启动器同步使用相同端口，并重启服务端。', NULL
WHERE NOT EXISTS (
    SELECT 1 FROM `lang_resources`
    WHERE `lang_type` = 'zh-CN' AND `lang_base` = 'game_config' AND `lang_code` = 'login_port'
);

INSERT INTO `lang_resources`(`lang_type`, `lang_base`, `lang_code`, `lang_value`, `lang_extend`)
SELECT 'en-US', 'game_config', 'login_port', 'Login port (default 8484). The client/launcher must use the same port and the server must be restarted after changing it.', NULL
WHERE NOT EXISTS (
    SELECT 1 FROM `lang_resources`
    WHERE `lang_type` = 'en-US' AND `lang_base` = 'game_config' AND `lang_code` = 'login_port'
);

INSERT INTO `lang_resources`(`lang_type`, `lang_base`, `lang_code`, `lang_value`, `lang_extend`)
SELECT 'zh-CN', 'game_config', 'channel_base_port', '频道起始端口（默认 7575，频道端口 = 起始端口 + 频道号 - 1 + 大区号 × 100）。修改后需重启服务端；频道端口由服务端下发给客户端，客户端无需修改。', NULL
WHERE NOT EXISTS (
    SELECT 1 FROM `lang_resources`
    WHERE `lang_type` = 'zh-CN' AND `lang_base` = 'game_config' AND `lang_code` = 'channel_base_port'
);

INSERT INTO `lang_resources`(`lang_type`, `lang_base`, `lang_code`, `lang_value`, `lang_extend`)
SELECT 'en-US', 'game_config', 'channel_base_port', 'Channel base port (default 7575; channel port = base + channel number - 1 + world number x 100). The server sends channel ports to the client, so the client needs no change; restart the server after changing it.', NULL
WHERE NOT EXISTS (
    SELECT 1 FROM `lang_resources`
    WHERE `lang_type` = 'en-US' AND `lang_base` = 'game_config' AND `lang_code` = 'channel_base_port'
);
