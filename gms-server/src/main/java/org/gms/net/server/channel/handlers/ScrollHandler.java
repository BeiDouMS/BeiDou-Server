/*
 This file is part of the OdinMS Maple Story Server
 Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
 Matthias Butz <matze@odinms.de>
 Jan Christian Meyer <vimes@odinms.de>

 This program is free software: you can redistribute it and/or modify
 it under the terms of the GNU Affero General Public License as
 published by the Free Software Foundation version 3 as published by
 the Free Software Foundation. You may not use, modify or distribute
 this program under any other version of the GNU Affero General Public
 License.

 This program is distributed in the hope that it will be useful,
 but WITHOUT ANY WARRANTY; without even the implied warranty of
 MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License
 along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Equip.ScrollResult;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.server.FusionChaosScroll;
import org.gms.server.ItemInformationProvider;
import org.gms.util.PacketCreator;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * @author Matze
 * @author Frz
 */
public final class ScrollHandler extends AbstractPacketHandler {

    record Request(short scrollSlot, short equipSlot, boolean white) {}
    record Protection(boolean active, Item payment) {}

    static Request read(InPacket packet) {
        // ScrollEquipPacket 的背包和身上装备均为时间戳 + 三个 short。
        if (packet.available() != Integer.BYTES + 3 * Short.BYTES) return null;
        packet.readInt();
        short src = packet.readShort();
        short dst = packet.readShort();
        short flags = packet.readShort();
        if (src <= 0 || dst == 0 || (flags & ~3) != 0) return null;
        return new Request(src, dst, (flags & 2) != 0);
    }

    static boolean original(Inventory inv, short slot, Item item, long now) {
        return item != null && slot != 0 && (slot < 0 ? inv.getType() == InventoryType.EQUIPPED
                : inv.getType() != InventoryType.EQUIPPED && slot <= inv.getSlotLimit())
                && inv.getItem(slot) == item && item.getPosition() == slot && item.getQuantity() > 0
                && (item.getExpiration() == -1 || item.getExpiration() > now);
    }

    // 请求只有白卷开关，没有白卷格号。锁内选择仍有效的一格，不能静默降级为无保护。
    static Protection protection(Inventory use, int scrollId, boolean requested, boolean shield, long now) {
        if (shield) return new Protection(true, null);
        if (!requested || ItemConstants.isCleanSlate(scrollId) || ItemConstants.isModifierScroll(scrollId)) {
            return new Protection(false, null);
        }
        for (Item candidate : use.listById(ItemId.WHITE_SCROLL)) {
            if (candidate.getItemType() == 2 && original(use, candidate.getPosition(), candidate, now)) {
                return new Protection(true, candidate);
            }
        }
        return null;
    }

    private static boolean ordinary(int id) {
        return id / 10_000 == 204 && !HighVersionEnhanceItems.specialScroll(id);
    }

    static boolean applicable(int id, int equipId, int slots, short flags, Map<String, Integer> stats) {
        // 只接收此处理器能真正应用的普通卷。白卷、火焰、合成机等不能按末两位冒充卷轴。
        if (!ordinary(id) || stats == null) return false;
        int rate = stats.getOrDefault("success", 0);
        if (rate < 1 || rate > 100 || slots < 0) return false;
        if (ItemConstants.isCleanSlate(id)) return true; // 由 canUseCleanSlate 再检查损失槽
        if (slots == 0 || ItemConstants.isFlagModifier(id, flags)) return false;
        if (FusionChaosScroll.is(id)) return FusionChaosScroll.applicable(id, equipId, flags, stats);
        if (id == ItemId.CHAOS_SCROll_60 || id == ItemId.LIAR_TREE_SAP || id == ItemId.MAPLE_SYRUP) return true;
        if (!ItemConstants.isChaosScroll(id) && !canScroll(id, equipId)) return false;
        if (ItemConstants.isModifierScroll(id)) return true;
        // 与 ItemInformationProvider.improveEquipStats 的实际可写属性一致。
        return stats.entrySet().stream().anyMatch(stat -> stat.getValue() != 0 && switch (stat.getKey()) {
            case "STR", "DEX", "INT", "LUK", "PAD", "PDD", "MAD", "MDD",
                    "ACC", "EVA", "Speed", "Jump", "MHP", "MMP" -> true;
            default -> false;
        });
    }

    static boolean meetsRequirements(ItemInformationProvider info, int id, Equip target) {
        List<Integer> req = info.getScrollReqs(id);
        return FusionChaosScroll.is(id)
                ? FusionChaosScroll.target(target, req, info.getEquipStats(target.getItemId()))
                : req.isEmpty() || req.contains(target.getItemId());
    }

    static void consume(Inventory use, Item item, List<ModifyInventory> changes) {
        use.removeItem(item.getPosition());
        changes.add(new ModifyInventory(item.getQuantity() == 0 ? 3 : 1, item));
    }

    @Override
    public final void handlePacket(InPacket p, Client c) {
        Request request = read(p);
        if (request == null || !c.tryacquireClient()) {
            c.enableActions();
            return;
        }
        try {
            Character chr = c.getPlayer();
            if (chr == null || !chr.isAlive()) {
                c.enableActions();
                return;
            }
            short scrollSlot = request.scrollSlot();
            short equipSlot = request.equipSlot();
            Inventory use = chr.getInventory(InventoryType.USE);
            Inventory equips = chr.getInventory(equipSlot > 0 ? InventoryType.EQUIP : InventoryType.EQUIPPED);
            Item scroll = use.getItem(scrollSlot);
            if (scroll == null || !(equips.getItem(equipSlot) instanceof Equip target)) {
                announceCannotScroll(c, false);
                return;
            }
            int id = scroll.getItemId();
            boolean breakthrough = BreakthroughScrollSupport.isBreakthroughScroll(id);
            boolean spirit = !breakthrough && equipSlot > 0 && chr.getSkillLevel(SkillFactory.getSkill(1003)) > 0;
            List<ModifyInventory> changes = new ArrayList<>();
            ScrollResult result;
            boolean protectedSlot;
            Inventory first = equipSlot > 0 ? equips : use;
            Inventory second = first == use ? equips : use;
            first.lockInventory();
            try {
                second.lockInventory();
                try {
                    long now = System.currentTimeMillis();
                    if (c.getPlayer() != chr || !original(use, scrollSlot, scroll, now) || scroll.getItemType() != 2
                            || !original(equips, equipSlot, target, now) || target.getQuantity() != 1) {
                        announceCannotScroll(c, spirit);
                        return;
                    }
                    // 突破石优先处理，不需要传奇精神，也不参与普通卷的白卷结算。
                    if (breakthrough) {
                        BreakthroughScrollSupport.handle(c, scrollSlot, target, scroll);
                        return;
                    }
                    // 2531000 防销毁、2532000 防扣槽。贴盾本身只扣原格的盾卷。
                    if (ItemConstants.isShieldScroll(id)) {
                        if (!ItemInformationProvider.applyShieldScroll(target, id)) {
                            announceCannotScroll(c, false);
                            return;
                        }
                        consume(use, scroll, changes);
                        changes.add(new ModifyInventory(3, target));
                        changes.add(new ModifyInventory(0, target));
                        c.sendPacket(PacketCreator.modifyInventory(true, changes));
                        chr.onEquipMutated(target);
                        c.sendPacket(PacketCreator.getScrollEffect(chr.getId(), ScrollResult.SUCCESS, false, false));
                        return;
                    }
                    ItemInformationProvider ii = ItemInformationProvider.getInstance();
                    if (!ordinary(id) || !applicable(id, target.getItemId(), target.getUpgradeSlots(), target.getFlag(), ii.getEquipStats(id))
                            || (ItemConstants.isCleanSlate(id) && !ii.canUseCleanSlate(target))) {
                        announceCannotScroll(c, spirit);
                        return;
                    }
                    if (!meetsRequirements(ii, id, target)) {
                        announceCannotScroll(c, spirit);
                        return;
                    }
                    Protection plan = protection(use, id, request.white(), ItemConstants.hasWhiteScrollProtection(target.getFlag()), now);
                    if (plan == null) {
                        announceCannotScroll(c, spirit);
                        return;
                    }
                    protectedSlot = plan.active();
                    byte oldLevel = target.getLevel();
                    byte oldSlots = target.getUpgradeSlots();
                    // scrollEquipWithId 原地改装备。所有材料和目标均在锁内核准后才可以掷骰。
                    Item scrolled = ii.scrollEquipWithId(target, id, protectedSlot, 0, chr.isGM());
                    if (plan.payment() != null) consume(use, plan.payment(), changes);
                    consume(use, scroll, changes);
                    changes.add(new ModifyInventory(3, target));
                    if (scrolled == null && !ItemId.isWeddingRing(target.getItemId())) {
                        result = ScrollResult.CURSE;
                        if (equipSlot < 0) chr.unequippedItem(target);
                        equips.removeItem(equipSlot);
                    } else {
                        boolean success = scrolled != null && (target.getLevel() > oldLevel
                                || (ItemConstants.isCleanSlate(id) && target.getUpgradeSlots() == oldSlots + 1)
                                || ItemConstants.isFlagModifier(id, target.getFlag()));
                        result = success ? ScrollResult.SUCCESS : ScrollResult.FAIL;
                        changes.add(new ModifyInventory(0, target));
                    }
                } finally {
                    second.unlockInventory();
                }
            } finally {
                first.unlockInventory();
            }
            c.sendPacket(PacketCreator.modifyInventory(true, changes));
            chr.getMap().broadcastMessage(PacketCreator.getScrollEffect(chr.getId(), result, spirit, protectedSlot));
            if (equipSlot < 0 && result != ScrollResult.FAIL) chr.equipChanged();
        } finally {
            c.releaseClient();
        }
    }

    private static void announceCannotScroll(Client c, boolean legendarySpirit) {
        c.sendPacket(PacketCreator.getInventoryFull());

        if (legendarySpirit) {
            // c.sendPacket(PacketCreator.getScrollEffect(c.getPlayer().getId(), Equip.ScrollResult.FAIL, false, false));
            // 上面是原来的，下面三行是新加的，具体原理我也不懂，纯属瞎猫碰到死耗子。
            // 不更新Inventory的话，客户端会假死；legendarySpirit 不改成 true 的话，客户端匠人之魂就不会播放动画，取消和关闭按钮也不能恢复成可点击状态
            // 修复思路及推测结论：直接给身上的装备砸卷，当砸卷次数为0时服务端会发送else里的Inventory封包，而匠人之魂在次数为0时没发这个包（>0时有），所以由此推测 ->
            // 砸卷操作无论装备剩余次数是否为0，客户端都会向服务器发起砸卷请求，在这个过程中客户端会给背包加锁，客户端收到Inventory封包才会解除这个锁，所以原来没有这个封包的时候客户端的锁就解不了，导致假死。
            c.sendPacket(PacketCreator.getScrollEffect(c.getPlayer().getId(), ScrollResult.FAIL, true, false));
            c.getPlayer().message("由于砸卷次数不足或其他原因导致的砸卷失败，本次不消耗卷轴。");
        }
    }

    private static boolean canScroll(int scrollid, int itemid) {
        int sid = scrollid / 100;

        switch (sid) {
            case 20492: //scroll for accessory (pendant, belt, ring)
                return canScroll(ItemId.RING_STR_100_SCROLL, itemid) || canScroll(ItemId.DRAGON_STONE_SCROLL, itemid) ||
                        canScroll(ItemId.BELT_STR_100_SCROLL, itemid);

            default:
                return (scrollid / 100) % 100 == (itemid / 10000) % 100;
        }
    }
}
