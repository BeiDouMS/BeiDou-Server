package org.gms.dao.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/** 装备元素附魔表 实体类（元素属性伤害系统 V1.11.86）。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("equip_element_enchant")
public class EquipElementEnchantDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 主键自增ID */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 背包物品唯一ID，关联 inventoryitems.inventoryitemid */
    private Long inventoryItemId;

    /** 所属角色ID，关联 characters.id */
    private Integer characterId;

    /** 附魔元素编码：0=无，1=火，2=冰，3=雷，4=毒，5=圣，6=暗 */
    private Byte elementCode;

    /** 属强值 */
    private Integer elemPower;

    /** 属性穿透，基点 10000=100% */
    private Integer elemPenetration;

    /** 追伤转化率加成，基点 10000=100% */
    private Integer bonusDmgRatio;

    /** 克制倍率加成，基点 10000=100% */
    private Integer weakMultBonus;

    /** 附魔品阶 1~5 */
    private Byte enchantTier;

    /** 最后更新时间 */
    private Date updatedAt;
}
