-- 角色存档会先按所属角色清理旧明细。已有可见索引的第一列能匹配时，复用该索引。

SET @bd_save_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'skillmacros' AND seq_in_index = 1
      AND column_name = 'characterid' AND is_visible = 'YES'
), 'DO 0', 'ALTER TABLE `skillmacros` ADD INDEX `idx_bd_skillmacros_owner` (`characterid`)');
PREPARE bd_save_index FROM @bd_save_ddl;
EXECUTE bd_save_index;
DEALLOCATE PREPARE bd_save_index;

SET @bd_save_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'savedlocations' AND seq_in_index = 1
      AND column_name = 'characterid' AND is_visible = 'YES'
), 'DO 0', 'ALTER TABLE `savedlocations` ADD INDEX `idx_bd_savedlocations_owner` (`characterid`)');
PREPARE bd_save_index FROM @bd_save_ddl;
EXECUTE bd_save_index;
DEALLOCATE PREPARE bd_save_index;

SET @bd_save_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'trocklocations' AND seq_in_index = 1
      AND column_name = 'characterid' AND is_visible = 'YES'
), 'DO 0', 'ALTER TABLE `trocklocations` ADD INDEX `idx_bd_trocklocations_owner` (`characterid`)');
PREPARE bd_save_index FROM @bd_save_ddl;
EXECUTE bd_save_index;
DEALLOCATE PREPARE bd_save_index;

SET @bd_save_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'area_info' AND seq_in_index = 1
      AND column_name = 'charid' AND is_visible = 'YES'
), 'DO 0', 'ALTER TABLE `area_info` ADD INDEX `idx_bd_area_info_owner` (`charid`)');
PREPARE bd_save_index FROM @bd_save_ddl;
EXECUTE bd_save_index;
DEALLOCATE PREPARE bd_save_index;

SET @bd_save_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'queststatus' AND seq_in_index = 1
      AND column_name = 'characterid' AND is_visible = 'YES'
), 'DO 0', 'ALTER TABLE `queststatus` ADD INDEX `idx_bd_queststatus_owner` (`characterid`)');
PREPARE bd_save_index FROM @bd_save_ddl;
EXECUTE bd_save_index;
DEALLOCATE PREPARE bd_save_index;

SET @bd_save_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'questprogress' AND seq_in_index = 1
      AND column_name = 'characterid' AND is_visible = 'YES'
), 'DO 0', 'ALTER TABLE `questprogress` ADD INDEX `idx_bd_questprogress_owner` (`characterid`)');
PREPARE bd_save_index FROM @bd_save_ddl;
EXECUTE bd_save_index;
DEALLOCATE PREPARE bd_save_index;

SET @bd_save_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'medalmaps' AND seq_in_index = 1
      AND column_name = 'characterid' AND is_visible = 'YES'
), 'DO 0', 'ALTER TABLE `medalmaps` ADD INDEX `idx_bd_medalmaps_owner` (`characterid`)');
PREPARE bd_save_index FROM @bd_save_ddl;
EXECUTE bd_save_index;
DEALLOCATE PREPARE bd_save_index;
