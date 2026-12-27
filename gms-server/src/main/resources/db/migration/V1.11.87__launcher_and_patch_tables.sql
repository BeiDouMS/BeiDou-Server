-- 启动器与热更新补丁托管系统建表迁移（2026-12-26）
-- 覆盖：启动器频道配置、海报轮播位、多区服线路节点、补丁发布版本记录

CREATE TABLE IF NOT EXISTS `launcher_config` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `channel` VARCHAR(32) NOT NULL COMMENT '发布频道标识（如 stable / beta / dev），唯一键',
    `version_title` VARCHAR(128) NOT NULL DEFAULT '金银岛怀旧篇' COMMENT '启动器顶部版本横幅标题（展示用）',
    `version_name` VARCHAR(64) NOT NULL DEFAULT 'V083.1' COMMENT '对外展示版本号（如 V083.12）',
    `package_size_text` VARCHAR(64) NOT NULL DEFAULT '待发布' COMMENT '顶部横幅展示的包体/补丁大小文案',
    `release_date_text` VARCHAR(32) NOT NULL DEFAULT '' COMMENT '顶部横幅展示的更新时间文案（如 2026年12月26日）',
    `server_status` VARCHAR(24) NOT NULL DEFAULT 'ONLINE' COMMENT '开服状态：ONLINE=正常开放，MAINTENANCE=维护中（允许预下载补丁但禁用开始游戏）',
    `maintenance_notice` VARCHAR(512) NOT NULL DEFAULT '' COMMENT '维护状态文案或预计开服时间提示',
    `patch_tips` VARCHAR(512) NOT NULL DEFAULT '选择与版本匹配的客户端可正常更新；若更新异常请点击排障诊断执行完整性修复。' COMMENT '公告区底部黄色更新提示文案',
    `quick_links_json` TEXT NULL COMMENT '底部快捷链接 JSON 数组（[{label,url,action}]）',
    `base_package_json` TEXT NULL COMMENT '首次安装分卷底包配置 JSON（{version,extractSizeBytes,parts:[{name,url,size,sha256}],mirrors:[]}）',
    `launcher_self_json` TEXT NULL COMMENT '启动器自更新信息 JSON（{version,url,size,sha256,sig}）',
    `cdn_base_url` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '可选外部 CDN/OSS 根地址覆盖，空串表示使用当前服务端 /public/patch',
    `min_client_version` VARCHAR(32) NOT NULL DEFAULT '0.83.0' COMMENT '允许进服的最低客户端版本号（用于强制更新与联机门禁）',
    `allow_multi_client` TINYINT NOT NULL DEFAULT 1 COMMENT '是否允许客户端多开：1=允许，0=限制单开',
    `active_release_id` BIGINT NULL COMMENT '当前激活生效的 client_patch_release.id，空表示尚无补丁发布',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后修改时间',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_launcher_config_channel` (`channel`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='启动器按频道维度配置表（版本横幅、维护状态、底包、激活补丁版本）';

CREATE TABLE IF NOT EXISTS `launcher_banner` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `channel` VARCHAR(32) NOT NULL DEFAULT 'stable' COMMENT '所属发布频道（stable / beta / all）',
    `slot_type` VARCHAR(24) NOT NULL DEFAULT 'CAROUSEL' COMMENT '展示位类型：HERO=中部主视觉横幅，CAROUSEL=右侧轮播海报',
    `title` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '海报标题（悬停或后台识别用）',
    `image_url` VARCHAR(512) NOT NULL COMMENT '图片完整 URL 或相对 /public/patch 路径',
    `link_url` VARCHAR(512) NOT NULL DEFAULT '' COMMENT '点击跳转外链，空串表示不可点击',
    `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序权重（越大越靠前，0表示默认顺序）',
    `enabled` TINYINT NOT NULL DEFAULT 1 COMMENT '启用状态：1=启用，0=停用',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后修改时间',
    PRIMARY KEY (`id`),
    KEY `idx_launcher_banner_channel_slot` (`channel`, `slot_type`, `enabled`, `sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='启动器主视觉横幅与右侧海报轮播配置表';

CREATE TABLE IF NOT EXISTS `launcher_server_node` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `name` VARCHAR(64) NOT NULL COMMENT '线路展示名称（如 金银岛 1 线 / 本地测试服）',
    `host` VARCHAR(128) NOT NULL COMMENT '游戏登录服主机IP或域名',
    `port` INT NOT NULL DEFAULT 8484 COMMENT '游戏登录服端口（默认8484）',
    `channel` VARCHAR(32) NOT NULL DEFAULT 'stable' COMMENT '该线路绑定的补丁发布频道',
    `status_override` VARCHAR(24) NOT NULL DEFAULT 'AUTO' COMMENT '线路状态覆写：AUTO=按TCP探活，ONLINE=强制在线，MAINTENANCE=维护中，OFFLINE=隐藏/离线',
    `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序权重（越大越靠前，0表示默认顺序）',
    `enabled` TINYINT NOT NULL DEFAULT 1 COMMENT '启用状态：1=启用，0=停用',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后修改时间',
    PRIMARY KEY (`id`),
    KEY `idx_launcher_node_enabled_sort` (`enabled`, `sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='启动器可选多区服/多线路列表（支持延迟测速与频道切换）';

CREATE TABLE IF NOT EXISTS `client_patch_release` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `channel` VARCHAR(32) NOT NULL COMMENT '发布频道（stable / beta / dev）',
    `version` VARCHAR(64) NOT NULL COMMENT '补丁版本号（如 V083.12）',
    `manifest_rel_path` VARCHAR(255) NOT NULL COMMENT '清单相对 /public/patch 路径（如 manifests/stable-V083.12.json）',
    `manifest_sha256` VARCHAR(64) NOT NULL COMMENT '清单 JSON 文件的 SHA-256 小写十六进制摘要',
    `manifest_sig` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '清单 Ed25519 数字签名（Base64），未配置私钥时为空串',
    `min_client_version` VARCHAR(32) NOT NULL DEFAULT '0.83.0' COMMENT '该版本要求的最低客户端版本号',
    `file_count` INT NOT NULL DEFAULT 0 COMMENT '清单包含的受管文件总数（0表示空清单）',
    `total_bytes` BIGINT NOT NULL DEFAULT 0 COMMENT '清单内所有受管文件原始总字节数（0表示空清单）',
    `delete_files_json` TEXT NULL COMMENT '本次需在客户端清理的废弃文件相对路径 JSON 数组',
    `release_notes` TEXT NULL COMMENT '本次补丁发布说明（供后台历史追溯与回滚参考）',
    `status` VARCHAR(24) NOT NULL DEFAULT 'PUBLISHED' COMMENT '版本状态：PUBLISHED=已发布，ROLLED_BACK=已回滚存档',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发布时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_patch_release_channel_ver` (`channel`, `version`),
    KEY `idx_patch_release_channel_id` (`channel`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='客户端增量补丁发布历史与清单索引表（支持不可变对象池一键回滚）';

INSERT INTO `launcher_config` (
    `channel`, `version_title`, `version_name`, `package_size_text`, `release_date_text`,
    `server_status`, `maintenance_notice`, `quick_links_json`, `min_client_version`, `allow_multi_client`
)
SELECT
    'stable', '金银岛怀旧篇', 'V083.1', '增量同步', '2026年12月26日',
    'ONLINE', '',
    '[{"label":"账号注册","url":"http://127.0.0.1:8686/","action":"url"},{"label":"官方网站","url":"http://127.0.0.1:8686/","action":"url"},{"label":"定位客户端","url":"","action":"locate"},{"label":"排障诊断","url":"","action":"diag"}]',
    '0.83.0', 1
WHERE NOT EXISTS (SELECT 1 FROM `launcher_config` WHERE `channel` = 'stable');

INSERT INTO `launcher_server_node` (`name`, `host`, `port`, `channel`, `status_override`, `sort_order`, `enabled`)
SELECT '金银岛怀旧 1 线（本机）', '127.0.0.1', 8484, 'stable', 'AUTO', 100, 1
WHERE NOT EXISTS (SELECT 1 FROM `launcher_server_node` WHERE `host` = '127.0.0.1' AND `port` = 8484);
