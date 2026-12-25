-- 物理行可随容器更换。已移除的实例保留空指针，旧物品快照不能再次认领。
CREATE TABLE IF NOT EXISTS bd_equipment_instance (
    instance_id BIGINT NOT NULL COMMENT '永久逻辑实例号，历史映射与运行中新建使用不相交的号段',
    inventory_item_id INT UNSIGNED NULL COMMENT '当前物理物品行，移除或跨容器移交时可为空',
    template_id INT NOT NULL COMMENT '原始装备模板，禁止跨模板复用',
    store_type TINYINT UNSIGNED NOT NULL COMMENT '存储容器类型，与物品工厂枚举一致',
    store_owner INT NOT NULL COMMENT '角色、仓库、账号或包裹编号，由容器类型决定',
    listing_id BIGINT NULL COMMENT '拍卖或市场中的在售记录号，领取入包后清空',
    claim_key CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '服务端本次持有凭据，移交时更换',
    PRIMARY KEY (instance_id),
    UNIQUE KEY uk_equipment_physical (inventory_item_id),
    UNIQUE KEY uk_equipment_listing (store_type, listing_id),
    CONSTRAINT fk_equipment_physical FOREIGN KEY (inventory_item_id)
        REFERENCES inventoryitems (inventoryitemid) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='装备逻辑实例与当前物理行唯一映射';

-- 历史重复装备明细无法判断真伪，保留原状供核查。仅收录类型、数量与归属均有效的唯一行。
INSERT INTO bd_equipment_instance (instance_id, inventory_item_id, template_id, store_type, store_owner, claim_key)
SELECT 4294967296 + i.inventoryitemid, i.inventoryitemid, i.itemid, i.type,
       CASE WHEN i.type IN (2,3,4,5,7) THEN i.accountid ELSE i.characterid END, UUID()
FROM inventoryitems i
JOIN (SELECT inventoryitemid FROM inventoryequipment GROUP BY inventoryitemid HAVING COUNT(*) = 1) e
    ON e.inventoryitemid = i.inventoryitemid
LEFT JOIN bd_equipment_instance s ON s.inventory_item_id = i.inventoryitemid
WHERE i.inventorytype IN (-1, 1) AND i.quantity = 1 AND i.itemid > 0 AND i.type BETWEEN 1 AND 14
  AND CASE WHEN i.type IN (2,3,4,5,7) THEN i.accountid ELSE i.characterid END > 0
  AND s.instance_id IS NULL;

-- 旧附魔扩展可选。只关联原角色背包中仍能唯一定位的装备，悬空、异主、已回填行均保持原样。
SET @bd_link_enchant = IF(
    EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'equip_element_enchant'),
    'UPDATE equip_element_enchant a
       JOIN bd_equipment_instance s ON s.inventory_item_id = a.inventory_item_id
       LEFT JOIN equip_element_enchant conflict ON conflict.inventory_item_id = s.instance_id
        SET a.inventory_item_id = s.instance_id
      WHERE s.store_type = 1 AND a.character_id = s.store_owner
        AND s.instance_id = 4294967296 + s.inventory_item_id AND conflict.inventory_item_id IS NULL',
    'SELECT 1'
);
PREPARE bd_link_enchant_stmt FROM @bd_link_enchant;
EXECUTE bd_link_enchant_stmt;
DEALLOCATE PREPARE bd_link_enchant_stmt;
