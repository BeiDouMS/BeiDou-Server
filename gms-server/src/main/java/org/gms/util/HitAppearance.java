package org.gms.util;

import org.gms.client.Character;
import org.gms.client.SkillFactory;
import org.gms.combat.element.ElementCode;
import org.gms.combat.element.ElementalConfig;
import org.gms.combat.element.ElementalDamageResolver;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.element.ElementalSnapshot;
import org.gms.constants.skills.Cleric;
import org.gms.net.packet.OutPacket;

import java.util.List;
import java.util.Map;

/** 同图广播附加的显示快照。保留 083 原包前缀，不反向参与扣血或客户端判定。 */
final class HitAppearance {
    static final int VERSION = 0x32315958; // XY12, little endian

    private HitAppearance() {}

    static void write(OutPacket out, Character owner, int skill, Map<Integer, List<Long>> lines) {
        out.writeInt(VERSION);
        out.writeInt(owner.getDamageSkin());
        var map = owner.getMap();
        // 金币炸弹把掉落物也记入 allDamage，但空列表引用没有对应的攻击目标段。
        int count = 0;
        for (var hits : lines.values()) if (hits != null) count++;
        if (map == null || count == 0 || count > 15) {
            out.writeByte(0);
            return;
        }
        var service = ElementalEnchantService.getInstance();
        var config = service == null ? ElementalConfig.defaults() : ElementalConfig.load();
        var snapshot = service == null ? ElementalSnapshot.EMPTY : service.getSnapshot(owner);
        var charge = ElementalEnchantService.wkChargeElement(owner);
        var move = skill > 0 ? SkillFactory.getSkill(skill) : null;
        var element = skill == Cleric.HEAL ? ElementCode.HOLY
                : move == null ? ElementCode.NEUTRAL : ElementCode.fromElement(move.getElement());
        out.writeByte(count);
        for (var entry : lines.entrySet()) {
            if (entry.getValue() == null) continue;
            int oid = entry.getKey();
            var mob = map.getMonsterByOid(oid);
            var result = ElementalDamageResolver.resolve(snapshot, element, charge, 0,
                    code -> mob == null ? null : mob.getElementalEffectiveness(code.toElement()), config);
            out.writeInt(oid);
            out.writeByte(result.getMainElemCode());
            out.writeByte(result.getMainTag());
        }
    }
}
