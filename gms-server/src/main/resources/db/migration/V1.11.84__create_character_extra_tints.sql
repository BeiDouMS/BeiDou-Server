-- =====================================================================
-- V1.11.84 七彩棱镜扩展染色持久化表（武器刀光 / 宠物 / 坐骑 / 伤害皮肤 / 椅子）
--
-- 背景：既有 V1.11.72 覆盖装备/角色外观/现金特效 18 列，V1.11.81 覆盖 skilltints；
--       本表统一持久化其余全部扩展染色目标，主键 (characterid, tint_key)：
--         4                   = 武器普攻刀光 (WeaponFX)
--         3010000..3019999    = 椅子 (Chair)
--         5000000..5009999    = 宠物 (Pet)
--         40000000..49999999  = 伤害皮肤 (40000000 + skinId，按皮肤 ID 独立)
--         及坐骑/装备表未命中行兜底
-- 幂等：CREATE TABLE IF NOT EXISTS；外键级联删除角色，防止角色 ID 复用继承旧染色。
-- =====================================================================
CREATE TABLE IF NOT EXISTS `character_extra_tints` (
  `characterid` INT NOT NULL COMMENT '角色ID，外键关联 characters.id',
  `tint_key`    INT NOT NULL COMMENT '染色目标键：4=武器刀光，301xxxx=椅子，500xxxx=宠物，40000000+skinId=伤害皮肤',
  `tinthue`     SMALLINT NOT NULL DEFAULT 0 COMMENT '有符号色相：0=不变，1..359=旋转度数，-1..-360=绝对单色 -(deg+1)',
  `tintchroma`  TINYINT NOT NULL DEFAULT 0 COMMENT '彩度/饱和度偏移，取值范围 -100..100，0=不变',
  `tintbright`  TINYINT NOT NULL DEFAULT 0 COMMENT '明度/亮度偏移，取值范围 -100..100，0=不变',
  `updated_at`  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后染色更新时间',
  PRIMARY KEY (`characterid`, `tint_key`),
  CONSTRAINT `fk_char_extra_tints_character` FOREIGN KEY (`characterid`)
    REFERENCES `characters` (`id`) ON UPDATE CASCADE ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '七彩棱镜扩展染色表（刀光/宠物/坐骑/伤害皮肤/椅子）';
