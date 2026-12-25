-- V1.11.45 补种装备栏时需要此表。沿用 V1.11.71 的表结构，保留既有槽位。
CREATE TABLE IF NOT EXISTS `storage_bag_slot` (
  `characterid` INT  NOT NULL COMMENT '角色ID；与 characters.characterid 对应，但不修改 characters 表',
  `kind`        TINYINT NOT NULL COMMENT '标签：0装备 1消耗 2设置 3其他 4特殊(cash)',
  `slotLimit`   INT  NOT NULL DEFAULT 5 COMMENT '独立槽位上限，默认5(一排5格)；每次EXPAND +5；硬顶 GameConfig inventory_slot_limit(缺省96)',
  PRIMARY KEY (`characterid`, `kind`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '收纳背包每角色每标签独立槽位上限';
