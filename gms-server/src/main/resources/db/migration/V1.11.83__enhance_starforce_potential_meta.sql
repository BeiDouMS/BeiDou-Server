-- V1.11.83 — 高版本装备强化全链路重构（第一批）：星之力/潜能元数据持久化
-- 背景：StarForceHandler 的连续降星计数、破坏痕迹以及潜能/附加潜能词条等级档位此前仅存内存
--       或按装备 itemLevel 近似，重登即丢；本脚本为 inventoryequipment 增加 4 个元数据列。
-- 目标：与 Equip.java 的 sfBonusStreak / sfTrace / potOptionLevel / addOptionLevel 及
--       ItemFactory.loadEquipFromResultSet / setEquipInsertParams 一一对应。
-- 幂等：沿用 V1.11.28 / V1.11.35 的 information_schema + PREPARE 守卫，列已存在则跳过。
-- 兼容：全部 TINYINT NOT NULL DEFAULT 0，旧装备读出 0 语义不变（0=无计数/正常/按 reqLevel 推导）。

SET @db := DATABASE();

-- 星之力连续降星计数（0~2，达 2 触发必成功 Chance Time 并清零；StarForceHandler.toStarForce 读写）
SET @exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'inventoryequipment' AND COLUMN_NAME = 'sfBonusStreak'
);
SET @sql := IF(@exists = 0,
  'ALTER TABLE `inventoryequipment` ADD COLUMN `sfBonusStreak` TINYINT NOT NULL DEFAULT 0 COMMENT ''星之力连续降星计数：0~2，达到2时下一次强化必成功(Chance Time)并清零，由StarForceHandler读写、ItemFactory.loadEquipFromResultSet/setEquipInsertParams持久化'' AFTER `starForce`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 星之力破坏痕迹标记（0=正常，1=已破坏待继承；破坏时保留潜能/火花/砸卷并重置为12星）
SET @exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'inventoryequipment' AND COLUMN_NAME = 'sfTrace'
);
SET @sql := IF(@exists = 0,
  'ALTER TABLE `inventoryequipment` ADD COLUMN `sfTrace` TINYINT NOT NULL DEFAULT 0 COMMENT ''星之力破坏痕迹标记：0=正常，1=已破坏待继承(破坏后重置为12星且保留潜能/火花/砸卷)，由StarForceHandler写入、ItemFactory持久化'' AFTER `sfBonusStreak`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 主潜能词条等级档位（0=按装备 reqLevel 自动推导，1~20=显式档位；PotentialStatProvider.resolveLevel 使用）
SET @exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'inventoryequipment' AND COLUMN_NAME = 'potOptionLevel'
);
SET @sql := IF(@exists = 0,
  'ALTER TABLE `inventoryequipment` ADD COLUMN `potOptionLevel` TINYINT NOT NULL DEFAULT 0 COMMENT ''主潜能词条等级档位：0=按装备reqLevel自动推导(公式(reqLevel-1)/10+1钳制)，1~20=显式档位，由EnhanceHandler写入、PotentialStatProvider.resolveLevel读取'' AFTER `potState`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 附加潜能词条等级档位（0=按装备 reqLevel 自动推导，1~20=显式档位；PotentialStatProvider.resolveLevel 使用）
SET @exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'inventoryequipment' AND COLUMN_NAME = 'addOptionLevel'
);
SET @sql := IF(@exists = 0,
  'ALTER TABLE `inventoryequipment` ADD COLUMN `addOptionLevel` TINYINT NOT NULL DEFAULT 0 COMMENT ''附加潜能词条等级档位：0=按装备reqLevel自动推导(公式(reqLevel-1)/10+1钳制)，1~20=显式档位，由EnhanceHandler写入、PotentialStatProvider.resolveLevel读取'' AFTER `addState`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
