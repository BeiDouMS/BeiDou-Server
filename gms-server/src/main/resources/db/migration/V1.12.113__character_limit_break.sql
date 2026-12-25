-- 角色的基础上限独立于装备突破值。已有库保留原列和玩家的突破进度。
SET @character_limit_break_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'characters' AND COLUMN_NAME = 'limitBreak'),
    'SELECT 1',
    'ALTER TABLE `characters` ADD COLUMN `limitBreak` BIGINT NOT NULL DEFAULT 199999 COMMENT ''角色单段伤害基础上限，未计入武器突破加成，初始值 199999'''
);
PREPARE character_limit_break_stmt FROM @character_limit_break_ddl;
EXECUTE character_limit_break_stmt;
DEALLOCATE PREPARE character_limit_break_stmt;
