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
import org.gms.client.Disease;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.config.GameConfig;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.server.ItemInformationProvider;
import org.gms.server.mobvac.MobVacManager;
import org.gms.service.VCoreService;
import org.gms.server.SoulCollection;
import org.gms.server.StatEffect;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;

/**
 * @author Matze
 */
public final class UseItemHandler extends AbstractPacketHandler {
    @Override
    public final void handlePacket(InPacket p, Client c) {
        Character chr = c.getPlayer();

        if (!chr.isAlive()) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        p.readInt();
        short slot = p.readShort();
        int itemId = p.readInt();
        if (ii.isStorageOnlyBossMedal(itemId)) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        if (SoulCollection.supports(itemId)) {
            int count = SoulCollection.deposit(chr, slot, itemId);
            String msg = I18nUtil.getMessage(count >= 0 ? "Soul.stored" : "Soul.unavailable");
            chr.dropMessage(5, count >= 0 ? msg + " " + count + "/10" : msg);
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        if (ItemRewardHandler.toolGift(itemId)) {
            ItemRewardHandler.open(c, new ItemRewardHandler.Request(slot, itemId));
            return;
        }
        // 卷轴、白卷、配方、能手册和灵魂碎片不能走喝药分支。礼包已在上方独立结算。
        if (itemId / 10000 == 204 || itemId == 2340000 || itemId / 10000 == 251
                || itemId / 10000 == 229 || itemId / 10000 == 259 || FusionUse.shard(itemId)) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        Item toUse = chr.getInventory(InventoryType.USE).getItem(slot);
        // 2026-12-17 高版本武器突破石（26140xx）：原生语义是「拖到武器上」走砸卷协议，
        // 绝不能经 UseItemPacket 当普通消耗品吞掉。服务端兜底拒绝，防止旧客户端/异常包误损耗。
        if (itemId / 100 == 26140) {
            chr.message("突破石请拖拽到武器上使用，双击不会消耗。");
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        if (toUse != null && toUse.getQuantity() > 0 && toUse.getItemId() == itemId) {
            // 轮回石碑（2026-12-07，道具 2430023）：消耗品形态，无技能，效果与装备形态统一走 setDbg。
            // 本人重复用=重置续 1 小时并再扣 1 个；他人占用/特殊图拒绝且不消耗。
            if (itemId == 2435719) {
                // VCoreService 校验原格并结算，成功也不能再次 remove。
                boolean applied = VCoreService.openGemstone(chr, slot, itemId) == VCoreService.CODE_OK;
                if (applied) c.sendPacket(VCoreHandler.listPacket(chr));
                chr.dropMessage(5, I18nUtil.getMessage(applied ? "VCore.gem.applied" : "VCore.gem.unavailable"));
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            if (itemId == ItemId.MOB_VAC_ORB) {
                // 聚灵磁珠（2430099）：不消耗道具，由 MobVacManager 统一裁决策略/地图准入/开关切换。
                MobVacManager.handleUseItem(c, chr, slot);
                return;
            }
            if (itemId == ItemId.REINCARNATION_STONE) {
                if (!org.gms.reincarnation.ReincarnationSupport.tryActivateConsume(chr, itemId)) {
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }
                remove(c, slot); // 成功召唤才消耗
                return;
            } else if (itemId == ItemId.ALL_CURE_POTION) {
                chr.dispelDebuffs();
                remove(c, slot);
                return;
            } else if (itemId == ItemId.EYEDROP) {
                chr.dispelDebuff(Disease.DARKNESS);
                remove(c, slot);
                return;
            } else if (itemId == ItemId.TONIC) {
                chr.dispelDebuff(Disease.WEAKEN);
                chr.dispelDebuff(Disease.SLOW);
                remove(c, slot);
                return;
            } else if (itemId == ItemId.HOLY_WATER) {
                chr.dispelDebuff(Disease.SEAL);
                chr.dispelDebuff(Disease.CURSE);
                remove(c, slot);
                return;
            } else if (ItemConstants.isTownScroll(itemId)) {
                int banMap = chr.getMapId();
                int banSp = chr.getMap().findClosestPlayerSpawnpoint(chr.getPosition()).getId();
                long banTime = currentServerTime();

                if (ii.getItemEffect(toUse.getItemId()).applyTo(chr)) {
                    if (GameConfig.getServerBoolean("use_banishable_town_scroll")) {
                        chr.setBanishPlayerData(banMap, banSp, banTime);
                    }

                    remove(c, slot);
                } else if (itemId == 2030009 || itemId == 2030010) {
                    c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("UseItemHandler.message2")));
                    c.sendPacket(PacketCreator.enableActions());
                }
                return;
            } else if (ItemConstants.isAntibanishScroll(itemId)) {
                if (ii.getItemEffect(toUse.getItemId()).applyTo(chr)) {
                    remove(c, slot);
                } else {
                    chr.dropMessage(5, I18nUtil.getMessage("UseItemHandler.message1"));
                }
                return;
            }

            remove(c, slot);

            if (toUse.getItemId() != ItemId.HAPPY_BIRTHDAY) {
                ii.getItemEffect(toUse.getItemId()).applyTo(chr);
                if (toUse.getItemId() / 10000 == 238) {// 手动使用怪物卡片也入图鉴
                    chr.getMonsterBook().addCard(c, toUse.getItemId());
                }
            } else {
                StatEffect mse = ii.getItemEffect(toUse.getItemId());
                for (Character player : chr.getMap().getCharacters()) {
                    mse.applyTo(player);
                }
            }
        }
    }

    private void remove(Client c, short slot) {
        InventoryManipulator.removeFromSlot(c, InventoryType.USE, slot, (short) 1, false);
        c.sendPacket(PacketCreator.enableActions());
    }
}
