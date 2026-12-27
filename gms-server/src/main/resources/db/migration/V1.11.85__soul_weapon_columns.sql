-- V1.11.84 — 高版本装备强化全链路重构（第三批）：灵魂武器持久化列
-- 背景：SoulWeaponService 此前仅有 Equip.soul 单个 short 字段（魂词条 id），
--       缺少灵魂卷轴解锁标记、灵魂宝珠词条与灵魂技能列；本脚本为 inventoryequipment
--       补齐 3 列（均为 INT NOT NULL DEFAULT 0，旧装备读出 0 语义不变、零回归）。
-- 对应：Equip.java 字段 soulEnchanter/soulOption/soulSkill + copy()/inherit() 读写，
--       ItemFactory.loadEquipFromResultSet / setEquipInsertParams / INSERT_INVENTORY_EQUIPMENT。
-- 幂等：information_schema.COLUMNS + PREPARE 守卫，列已存在则跳过（沿用 V1.11.83 风格）。

SET @db := DATABASE();

-- 灵魂卷轴解锁标记（0=未解锁灵魂槽，>0=已解锁所用灵魂卷 ID，2590000..2590018；SoulWeaponService.applyScroll 写入）
SET @exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'inventoryequipment' AND COLUMN_NAME = 'soulEnchanter'
);
SET @sql := IF(@exists = 0,
  'ALTER TABLE `inventoryequipment` ADD COLUMN `soulEnchanter` INT NOT NULL DEFAULT 0 COMMENT ''灵魂卷轴解锁标记：0=未解锁灵魂槽，>0=已解锁所用灵魂卷ID(2590000..2590018)，由SoulWeaponService.applyScroll写入、仅武器可用、ItemFactory持久化'' AFTER `soul`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 灵魂宝珠属性词条 ID（1..N 对应 SoulWeaponService 词条池，0=未装灵魂宝珠；applyOrb 随机抽取写入）
SET @exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'inventoryequipment' AND COLUMN_NAME = 'soulOption'
);
SET @sql := IF(@exists = 0,
  'ALTER TABLE `inventoryequipment` ADD COLUMN `soulOption` INT NOT NULL DEFAULT 0 COMMENT ''灵魂宝珠属性词条ID：0=未装灵魂宝珠，1..N对应SoulWeaponService高版本词条池(攻%/魔攻%/Boss伤/无视/暴击率/全属性%/物攻/魔攻)，由SoulWeaponService.applyOrb写入、ItemFactory持久化'' AFTER `soulEnchanter`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 灵魂技能 ID（由已装备灵魂宝珠决定，0=无灵魂技能；SoulWeaponService.applyOrb 按词条映射写入）
SET @exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'inventoryequipment' AND COLUMN_NAME = 'soulSkill'
);
SET @sql := IF(@exists = 0,
  'ALTER TABLE `inventoryequipment` ADD COLUMN `soulSkill` INT NOT NULL DEFAULT 0 COMMENT ''灵魂技能ID：0=无灵魂技能，由已装备灵魂宝珠按SoulWeaponService.SOUL_OPTIONS映射决定，与soulOption同步写入、ItemFactory持久化'' AFTER `soulOption`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
