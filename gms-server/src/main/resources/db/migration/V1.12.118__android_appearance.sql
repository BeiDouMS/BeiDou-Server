-- 绑定在装备明细上，容器转移、回滚与实例原有字段共用一次事务。旧行保持默认外观。
SET @bd_android_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'inventoryequipment'
      AND column_name = 'android_appearance'
), 'DO 0', 'ALTER TABLE inventoryequipment ADD COLUMN android_appearance INT NOT NULL DEFAULT 0');
PREPARE bd_android_stmt FROM @bd_android_ddl;
EXECUTE bd_android_stmt;
DEALLOCATE PREPARE bd_android_stmt;
