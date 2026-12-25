-- 礼包关联和批次删除保护均在写事务内查询。按关联键定位，避免扫描整个兑换记录表。
SET @asset_index_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'xy_cdk_exchange_log' AND index_name = 'idx_bd_exchange_code_result'
), 'DO 0', 'ALTER TABLE xy_cdk_exchange_log ADD INDEX idx_bd_exchange_code_result (code_id, result)');
PREPARE asset_index FROM @asset_index_ddl;
EXECUTE asset_index;
DEALLOCATE PREPARE asset_index;

SET @asset_index_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'xy_cdk_batch' AND index_name = 'idx_bd_batch_bag'
), 'DO 0', 'ALTER TABLE xy_cdk_batch ADD INDEX idx_bd_batch_bag (gift_bag_id)');
PREPARE asset_index FROM @asset_index_ddl;
EXECUTE asset_index;
DEALLOCATE PREPARE asset_index;

SET @asset_index_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'portal_product' AND index_name = 'idx_bd_product_bag_status'
), 'DO 0', 'ALTER TABLE portal_product ADD INDEX idx_bd_product_bag_status (gift_bag_id, enabled)');
PREPARE asset_index FROM @asset_index_ddl;
EXECUTE asset_index;
DEALLOCATE PREPARE asset_index;
