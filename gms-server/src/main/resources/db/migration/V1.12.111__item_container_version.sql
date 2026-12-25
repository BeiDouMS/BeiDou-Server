-- 空容器仍保留代数，防止旧列表在清空后又写回同一容器。
CREATE TABLE IF NOT EXISTS bd_item_container_version (
    store_type TINYINT UNSIGNED NOT NULL COMMENT '容器类别，对应物品工厂类型，不含独立拍卖和市场行',
    store_owner INT NOT NULL COMMENT '容器所属角色、账号、仓库或包裹编号',
    revision BIGINT NOT NULL COMMENT '最近成功提交的完整快照或目标增量写入版本',
    PRIMARY KEY (store_type, store_owner)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='背包和物品容器乐观版本，空容器保留代数';

-- 迁移前存在内容的容器从版本 1 开始。新建写入的默认版本 0 不能覆盖历史数据。
INSERT INTO bd_item_container_version (store_type, store_owner, revision)
SELECT DISTINCT i.type, CASE WHEN i.type IN (2,3,4,5,7) THEN i.accountid ELSE i.characterid END, 1
FROM inventoryitems i
WHERE i.type BETWEEN 1 AND 14
  AND CASE WHEN i.type IN (2,3,4,5,7) THEN i.accountid ELSE i.characterid END > 0
ON DUPLICATE KEY UPDATE revision = revision;
