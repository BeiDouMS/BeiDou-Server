-- 1.12.109 的早期库仅有背包物理行关联。独立升级拍卖和交易所的持有关系。
-- 每步独立检查，允许已经具备列、或已经具备列和索引的安装继续升级。
SET @bd_listing_column = IF(
    EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
           AND table_name = 'bd_equipment_instance' AND column_name = 'listing_id'),
    'SELECT 1',
    'ALTER TABLE bd_equipment_instance ADD COLUMN listing_id BIGINT NULL COMMENT ''拍卖或市场的在售记录号，领取入包后清空'' AFTER store_owner'
);
PREPARE bd_listing_column_stmt FROM @bd_listing_column;
EXECUTE bd_listing_column_stmt;
DEALLOCATE PREPARE bd_listing_column_stmt;

SET @bd_listing_index = IF(
    EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema = DATABASE()
           AND table_name = 'bd_equipment_instance' AND index_name = 'uk_equipment_listing'
           AND non_unique = 0 GROUP BY index_name
           HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index) = 'store_type,listing_id'),
    'SELECT 1',
    'ALTER TABLE bd_equipment_instance ADD UNIQUE KEY uk_equipment_listing (store_type, listing_id)'
);
PREPARE bd_listing_index_stmt FROM @bd_listing_index;
EXECUTE bd_listing_index_stmt;
DEALLOCATE PREPARE bd_listing_index_stmt;
