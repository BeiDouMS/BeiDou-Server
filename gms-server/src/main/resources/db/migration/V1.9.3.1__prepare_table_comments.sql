-- V1.9.4 为两张表补注释，早于 V1.10.1 的建表且晚于 V1.0.51 的临时表清理。
-- 保持旧迁移的校验值不变。已跑过注释迁移的库乱序执行本脚本时不重建临时表。
CREATE TABLE IF NOT EXISTS `autoban_config`
(
    `id`          INT(11)      NOT NULL AUTO_INCREMENT COMMENT '自增id',
    `type`        VARCHAR(32)  NOT NULL COMMENT '封禁类型，对应AutobanFactory枚举名',
    `disabled`    TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否禁用，1=禁用该类型封禁检测',
    `points`      INT(11)      NULL     COMMENT '触发封禁所需积分，NULL使用枚举默认值',
    `expire_time` BIGINT       NULL     COMMENT '积分过期时间(毫秒)，NULL使用枚举默认值',
    `description` VARCHAR(128) NULL     COMMENT '描述说明',
    `create_time` TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` TIMESTAMP    NULL     ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_type` (`type`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  AUTO_INCREMENT = 1
  COMMENT '自动封禁配置表';

SET @xy_prepare_drop_notes = IF(
    EXISTS (SELECT 1 FROM `flyway_schema_history` WHERE `version` = '1.9.4' AND `success` = 1),
    'SELECT 1',
    'CREATE TABLE IF NOT EXISTS `temp_data`
(
    `dropperid`        INT(11) NOT NULL COMMENT ''怪物编号'',
    `itemid`           INT(11) NOT NULL DEFAULT ''0'' COMMENT ''掉落道具编号'',
    `minimum_quantity` INT(11) NOT NULL DEFAULT ''1'' COMMENT ''最少数量'',
    `maximum_quantity` INT(11) NOT NULL DEFAULT ''1'' COMMENT ''最多数量'',
    `questid`          INT(11) NOT NULL DEFAULT ''0'' COMMENT ''任务编号，0 表示无任务限制'',
    `chance`           INT(11) NOT NULL DEFAULT ''0'' COMMENT ''掉落概率权重'',
    PRIMARY KEY (`dropperid`, `itemid`),
    KEY `mobid` (`dropperid`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COMMENT = ''掉落数据迁移临时表，供 V1.9.4 设置注释'''
);
PREPARE xy_prepare_drop_notes FROM @xy_prepare_drop_notes;
EXECUTE xy_prepare_drop_notes;
DEALLOCATE PREPARE xy_prepare_drop_notes;
