package org.gms.combat.element;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 0x374E ELEMENT_EQUIP_SYNC 单条装备附魔同步条目。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EquipEnchantPacketEntry {
    private byte invType;
    private short slot;
    private byte elemCode;
    private int power;
    private int penBp;
    private int bonusRatioBp;
    private int weakBonusBp;
    private byte tier;
}
