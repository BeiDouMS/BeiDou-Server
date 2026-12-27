-- 拍卖与交易市场持有装备期间原背包物理行已被释放。领取时随实例重新写入背包并清空本列。
SET @bd_listing_appearance_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'bd_equipment_instance'
      AND column_name = 'android_listing_appearance'
), 'SELECT 1', 'ALTER TABLE bd_equipment_instance ADD COLUMN android_listing_appearance INT NOT NULL DEFAULT 0');
PREPARE bd_listing_appearance_stmt FROM @bd_listing_appearance_ddl;
EXECUTE bd_listing_appearance_stmt;
DEALLOCATE PREPARE bd_listing_appearance_stmt;
