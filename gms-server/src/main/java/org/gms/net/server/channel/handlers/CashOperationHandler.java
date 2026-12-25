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
import org.gms.client.Ring;
import org.gms.client.inventory.*;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.config.GameConfig;
import org.gms.constants.id.ItemId;
import org.gms.constants.game.GameConstants;
import org.gms.constants.inventory.ItemConstants;
import org.gms.dao.entity.CharactersDO;
import org.gms.dao.entity.ModifiedCashItemDO;
import org.gms.manager.ServerManager;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.net.server.Server;
import org.gms.service.CharacterService;
import org.gms.util.DatabaseConnection;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.server.CashShop;
import org.gms.server.CashTradeRules;
import org.gms.server.CashShop.CashItemFactory;
import org.gms.server.ItemInformationProvider;
import org.gms.service.NoteService;
import org.gms.service.SlotPurchaseService;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import java.util.*;

import static java.util.concurrent.TimeUnit.DAYS;

public final class CashOperationHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(CashOperationHandler.class);

    private final NoteService noteService;

    public CashOperationHandler(NoteService noteService) {
        this.noteService = noteService;
    }


    /**
     * 检查现金仓库库存容量是否足够
     *
     * @param c 客户端对象，用于发送通知消息
     * @param cs 现金商店对象，用于检查库存容量和限制
     * @param itemsToAdd 需要添加的道具数量
     * @return 如果容量足够返回 true，否则发送通知消息后返回 false
     */
    private static boolean ensureCashInventoryCapacity(Client c, CashShop cs, int itemsToAdd) {
        if (cs.canAddToInventory(itemsToAdd)) {
            return true;
        }
        c.sendPacket(PacketCreator.serverNotice(1,
                "现金仓库已满，最多只能保留 " + cs.getInventoryLimit() + " 个道具。"));
        c.enableCSActions();
        return false;
    }

    @Override
    public void handlePacket(InPacket p, Client c) {
        Character chr = c.getPlayer();
        CashShop cs = chr.getCashShop();

        final int action = p.readByte();

        // 095 魔方重洗：不经过现金商城，直接重洗装备潜能并回写（action 0x40）。
        if (action == 0x40) {
            c.tryacquireClient();
            try {
                final short slot = p.readShort();
                final Item item = chr.getInventory(InventoryType.EQUIP).getItem(slot);
                if (item instanceof Equip equip) {
                    final java.util.Random r = new java.util.Random();
                    equip.setPotential1(r.nextInt(50) + 1);
                    equip.setPotential2(r.nextInt(50) + 1);
                    equip.setPotential3(r.nextInt(50) + 1);
                    equip.setBonusPotential1(r.nextInt(50) + 1);
                    equip.setBonusPotential2(r.nextInt(50) + 1);
                    try (var con = DatabaseConnection.getConnection()) {
                        // 按项目原有方式经 ItemFactory.INVENTORY.saveItems 回写：
                        // 该方法先清空角色背包再按传入列表重建，因此必须传全量物品，
                        // 不能只传当前这一件装备，否则其它物品会被删除。
                        List<Pair<Item, InventoryType>> itemsWithType = new ArrayList<>();
                        for (InventoryType invType : InventoryType.values()) {
                            Inventory inv = chr.getInventory(invType);
                            if (inv == null) {
                                continue;
                            }
                            for (Item invItem : inv.list()) {
                                itemsWithType.add(new Pair<>(invItem, invType));
                            }
                        }
                        ItemFactory.INVENTORY.saveItems(itemsWithType, chr.getId(), con);
                    }
                    c.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(1, equip))));
                    c.sendPacket(PacketCreator.serverNotice(1, "魔方重洗完成。"));
                }
            } catch (Exception e) {
                log.error("Cube reroll failed", e);
            } finally {
                c.releaseClient();
            }
            c.enableActions();
            return;
        }

        // 095 自定义中文 UI（签到/兑换/排行/转职/传送）：action 0x50..0x54，不经过现金商城。
        if (action >= 0x50 && action <= 0x54) {
            c.tryacquireClient();
            try {
                final String[] names = { "每日签到", "兑换中心", "排行榜", "转职", "传送" };
                c.sendPacket(PacketCreator.serverNotice(1, "已请求：" + names[action - 0x50]));
                // TODO：在此接入各功能真实服务端逻辑（签到发奖 / 兑换 / 排行查询 / 转职 / 传送）。
            } finally {
                c.releaseClient();
            }
            c.enableActions();
            return;
        }

        if (!cs.isOpened()) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        if (c.tryacquireClient()) {     // thanks Thora for finding out an exploit within cash operations
            try {
                if (action == 0x03 || action == 0x1E) { // buy
                    p.readByte();
                    final int useNX = p.readInt();
                    final int snCS = p.readInt();
                    ModifiedCashItemDO cItem = CashItemFactory.getItem(snCS);
                    // 2026-12-04：抵用券(NX_PREPAID=4)购买按点卷价×2扣费（用户拍板）。
                    final int buyMultiplier = (useNX == CashShop.NX_PREPAID) ? 2 : 1;
                    if (!canBuyMultiplied(chr, cItem, cs.getCash(useNX), buyMultiplier)) {
                        log.error("Denied to sell cash item with SN {}", snCS); // preventing NPE here thanks to MedicOP
                        c.enableCSActions();
                        return;
                    }

                    if (action == 0x03) { // Item
                        if (ItemConstants.isCashStore(cItem.getItemId()) && chr.getLevel() < 16) {
                            c.enableCSActions();
                            return;
                        } else if (ItemConstants.isRateCoupon(cItem.getItemId()) && !GameConfig.getServerBoolean("use_supply_rate_coupons")) {
                            chr.dropMessage(1, "当前无法购买倍率券。");
                            c.enableCSActions();
                            return;
                        } else if (ItemConstants.isMapleLife(cItem.getItemId()) && chr.getLevel() < 30) {
                            c.enableCSActions();
                            return;
                        }

                        Item item = cItem.toItem();
                        if (!ensureCashInventoryCapacity(c, cs, 1)) {
                            return;
                        }
                        cs.gainCash(useNX, cItem, chr.getWorld(), buyMultiplier);  // 2026-12-04 prepaid x2
                        cs.addToInventory(item);
                        c.sendPacket(PacketCreator.showBoughtCashItem(item, c.getAccID()));
                    } else { // Package
                        List<Item> cashPackage = CashItemFactory.getPackage(cItem.getItemId());
                        if (!ensureCashInventoryCapacity(c, cs, cashPackage.size())) {
                            return;
                        }
                        cs.gainCash(useNX, cItem, chr.getWorld(), buyMultiplier); // 2026-12-04 prepaid x2
                        for (Item item : cashPackage) {
                            cs.addToInventory(item);
                        }
                        c.sendPacket(PacketCreator.showBoughtCashPackage(cashPackage, c.getAccID()));
                    }
                    c.sendPacket(PacketCreator.showCash(chr));
                } else if (action == 0x04) {//TODO check for gender with gift
                    int birthday = p.readInt();
                    ModifiedCashItemDO cItem = CashItemFactory.getItem(p.readInt());
                    CharacterService characterService = ServerManager.getApplicationContext().getBean(CharacterService.class);
                    CharactersDO charactersDO = characterService.findByName(p.readString());
                    String message = p.readString();
                    if (!canBuy(chr, cItem, cs.getCash(CashShop.NX_PREPAID)) || message.isEmpty() || message.length() > 73) {
                        c.enableCSActions();
                        return;
                    }
                    if (!checkBirthday(c, birthday)) {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xC4));
                        return;
                    } else if (charactersDO == null) {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xA9));
                        return;
                    } else if (Objects.equals(charactersDO.getAccountid(), c.getAccID())) {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xA8));
                        return;
                    }
                    cs.gainCash(4, cItem, chr.getWorld());
                    cs.gift(charactersDO.getId(), chr.getName(), message, cItem.getSn());
                    c.sendPacket(PacketCreator.showGiftSucceed(charactersDO.getName(), cItem));
                    c.sendPacket(PacketCreator.showCash(chr));

                    String noteMessage = chr.getName() + " 给你送了一份礼物！快去现金商城查看吧。";
                    noteService.sendNormal(noteMessage, chr.getName(), charactersDO.getName());

                    Character receiver = c.getChannelServer().getPlayerStorage().getCharacterByName(charactersDO.getName());
                    if (receiver != null) {
                        noteService.show(receiver);
                    }
                } else if (action == 0x1F) { // 2026-12-04 910段礼包送礼（客户端 CashShopGiftPacket::gift_for_sn）
                    // 字节对齐客户端：byte(0x1F) + int birthday + int sn + string name(收礼人) + string msg
                    // 注意：0x1F 不写支付int（仅29/35写），故此处无toCharge可读。
                    int birthday = p.readInt();
                    ModifiedCashItemDO cItem = CashItemFactory.getItem(p.readInt());
                    CharacterService characterService = ServerManager.getApplicationContext().getBean(CharacterService.class);
                    CharactersDO charactersDO = characterService.findByName(p.readString());
                    String message = p.readString();
                    if (cItem == null || !canBuy(chr, cItem, cs.getCash(CashShop.NX_PREPAID))
                            || message.isEmpty() || message.length() > 73) {
                        c.enableCSActions();
                        return;
                    }
                    if (!checkBirthday(c, birthday)) {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xC4));
                        return;
                    } else if (charactersDO == null) {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xA9));
                        return;
                    } else if (Objects.equals(charactersDO.getAccountid(), c.getAccID())) {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xA8));
                        return;
                    }
                    // 扣费：与0x04一致从NX_PREPAID扣；礼包只写一行gifts，
                    // 收礼人loadGifts()按外层SN自动逐件展开（CashShop.java:429-448）。
                    cs.gainCash(CashShop.NX_PREPAID, cItem, chr.getWorld());
                    cs.gift(charactersDO.getId(), chr.getName(), message, cItem.getSn());
                    c.sendPacket(PacketCreator.showGiftSucceed(charactersDO.getName(), cItem));
                    c.sendPacket(PacketCreator.showCash(chr));
                    String noteMessage = chr.getName() + " 给你送了一份礼包！快去现金商城查看吧。";
                    noteService.sendNormal(noteMessage, chr.getName(), charactersDO.getName());
                    Character receiver = c.getChannelServer().getPlayerStorage().getCharacterByName(charactersDO.getName());
                    if (receiver != null) {
                        noteService.show(receiver);
                    }
                } else if (action == 0x05) { // Modify wish list
                    cs.clearWishList();
                    for (byte i = 0; i < 10; i++) {
                        int sn = p.readInt();
                        ModifiedCashItemDO cItem = CashItemFactory.getItem(sn);
                        if (cItem != null && cItem.isSelling() && sn != 0) {
                            cs.addToWishList(sn);
                        }
                    }
                    c.sendPacket(PacketCreator.showWishList(chr, true));
                } else if (action >= 0x06 && action <= 0x08) {
                    if (!buySlots(p, c, chr, action)) c.enableCSActions();
                } else if (action == 0x0D) { // Take from Cash Inventory
                    Item item = cs.findByCashId(p.readInt());
                    if (item == null) {
                        c.enableCSActions();
                        return;
                    }
                    if (chr.getInventory(item.getInventoryType()).addItem(item) != -1) {
                        cs.removeFromInventory(item);
                        c.sendPacket(PacketCreator.takeFromCashInventory(item));

                        if (item instanceof Equip equip) {
                            if (equip.getRingId() >= 0) {
                                Ring ring = Ring.loadFromDb(equip.getRingId());
                                chr.addPlayerRing(ring);
                            }
                        }
                    }
                } else if (action == 0x0E) { // Put into Cash Inventory
                    int cashId = p.readInt();
                    p.skip(4);

                    byte invType = p.readByte();
                    if (invType < 1 || invType > 5) {
                        c.disconnect(false, false);
                        return;
                    }

                    Inventory mi = chr.getInventory(InventoryType.getByType(invType));
                    Item item = mi.findByCashId(cashId);
                    if (item != null && CashTradeRules.bound(item)) {
                        c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message6")));
                        c.enableCSActions();
                        return;
                    }
                    if (item == null) {
                        c.enableCSActions();
                        return;
                    } else if (c.getPlayer().getPetIndex(item.getPetId()) > -1) {
                        chr.getClient().sendPacket(PacketCreator.serverNotice(1, "当前正在装备中的宠物无法放入现金仓库。"));
                        c.enableCSActions();
                        return;
                    } else if (ItemId.isWeddingRing(item.getItemId()) || ItemId.isWeddingToken(item.getItemId())) {
                        chr.getClient().sendPacket(PacketCreator.serverNotice(1, "关系类道具无法放入现金仓库。"));
                        c.enableCSActions();
                        return;
                    }
                    if (!ensureCashInventoryCapacity(c, cs, 1)) {
                        return;
                    }
                    cs.addToInventory(item);
                    mi.removeSlot(item.getPosition());
                    c.sendPacket(PacketCreator.putIntoCashInventory(item, c.getAccID()));
                } else if (action == 0x1D) { //crush ring (action 28)
                    int birthday = p.readInt();
                    if (checkBirthday(c, birthday)) {
                        int toCharge = p.readInt();
                        int SN = p.readInt();
                        String recipientName = p.readString();
                        String text = p.readString();
                        ModifiedCashItemDO itemRing = CashItemFactory.getItem(SN);
                        Character partner = c.getChannelServer().getPlayerStorage().getCharacterByName(recipientName);
                        if (partner == null) {
                            chr.sendPacket(PacketCreator.serverNotice(1, "找不到你指定的对象。\r\n请确认对方在线且与你处于同一频道。"));
                        } else {

                          /*  if (partner.getGender() == chr.getGender()) {
                                chr.dropMessage(5, "You and your partner are the same gender, please buy a friendship ring.");
                                c.enableCSActions();
                                return;
                            }*/ //Gotta let them faggots marry too, hence why this is commented out <3 

                            if (!ensureCashInventoryCapacity(c, cs, 1)) {
                                return;
                            }
                            if (itemRing.toItem() instanceof Equip eqp) {
                                Pair<Integer, Integer> rings = Ring.createRing(itemRing.getItemId(), chr, partner);
                                eqp.setRingId(rings.getLeft());
                                cs.addToInventory(eqp);
                                c.sendPacket(PacketCreator.showBoughtCashItem(eqp, c.getAccID()));
                                cs.gainCash(toCharge, itemRing, chr.getWorld());
                                cs.gift(partner.getId(), chr.getName(), text, eqp.getSN(), rings.getRight());
                                chr.getCrushRings().add(Ring.loadFromDb(rings.getLeft()));
                                noteService.sendWithFame(text, chr.getName(), partner.getName());
                                noteService.show(partner);
                            }
                        }
                    } else {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xC4));
                    }

                    c.sendPacket(PacketCreator.showCash(c.getPlayer()));
                } else if (action == 0x20) {
                    int serialNumber = p.readInt();  // thanks GabrielSin for detecting a potential exploit with 1 meso cash items.
                    if (serialNumber / 10000000 != 8) {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xC0));
                        return;
                    }

                    ModifiedCashItemDO item = CashItemFactory.getItem(serialNumber);
                    if (item == null || !item.isSelling()) {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xC0));
                        return;
                    }

                    int itemId = item.getItemId();
                    int itemPrice = item.getPrice();
                    if (itemPrice <= 0) {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xC0));
                        return;
                    }

                    if (chr.getMeso() >= itemPrice) {
                        if (chr.canHold(itemId)) {
                            chr.gainMeso(-itemPrice, false);
                            InventoryManipulator.addById(c, itemId, (short) 1, "", -1);
                            c.sendPacket(PacketCreator.showBoughtQuestItem(itemId));
                        }
                    }
                    c.sendPacket(PacketCreator.showCash(c.getPlayer()));
                } else if (action == 0x23) { //Friendship :3
                    int birthday = p.readInt();
                    if (checkBirthday(c, birthday)) {
                        int payment = p.readByte();
                        p.skip(3); //0s
                        int snID = p.readInt();
                        ModifiedCashItemDO itemRing = CashItemFactory.getItem(snID);
                        String sentTo = p.readString();
                        String text = p.readString();
                        Character partner = c.getChannelServer().getPlayerStorage().getCharacterByName(sentTo);
                        if (partner == null) {
                            c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xBE));
                        } else {
                            // Need to check to make sure its actually an equip and the right SN...
                            if (!ensureCashInventoryCapacity(c, cs, 1)) {
                                return;
                            }
                            if (itemRing.toItem() instanceof Equip eqp) {
                                Pair<Integer, Integer> rings = Ring.createRing(itemRing.getItemId(), chr, partner);
                                eqp.setRingId(rings.getLeft());
                                cs.addToInventory(eqp);
                                c.sendPacket(PacketCreator.showBoughtCashRing(eqp, partner.getName(), c.getAccID()));
                                cs.gainCash(payment, -itemRing.getPrice());
                                cs.gift(partner.getId(), chr.getName(), text, eqp.getSN(), rings.getRight());
                                chr.getFriendshipRings().add(Ring.loadFromDb(rings.getLeft()));
                                noteService.sendWithFame(text, chr.getName(), partner.getName());
                                noteService.show(partner);
                            }
                        }
                    } else {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xC4));
                    }

                    c.sendPacket(PacketCreator.showCash(c.getPlayer()));
                } else if (action == 0x2E) { //name change
                    ModifiedCashItemDO cItem = CashItemFactory.getItem(p.readInt());
                    if (cItem == null || !canBuy(chr, cItem, cs.getCash(CashShop.NX_PREPAID))) {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0));
                        c.enableCSActions();
                        return;
                    }
                    if (cItem.getSn() == 50600000 && GameConfig.getServerBoolean("allow_cash_shop_name_change")) {
                        p.readString(); //old name
                        String newName = p.readString();
                        if (!Character.canCreateChar(newName) || chr.getLevel() < 10) { //(longest ban duration isn't tracked currently)
                            c.sendPacket(PacketCreator.showCashShopMessage((byte) 0));
                            c.enableCSActions();
                            return;
                        } else if (c.getTempBanCalendar() != null && (c.getTempBanCalendar().getTimeInMillis() + DAYS.toMillis(30)) > Calendar.getInstance().getTimeInMillis()) {
                            c.sendPacket(PacketCreator.showCashShopMessage((byte) 0));
                            c.enableCSActions();
                            return;
                        }
                        if (!ensureCashInventoryCapacity(c, cs, 1)) {
                            return;
                        }
                        if (chr.registerNameChange(newName)) { //success
                            Item item = cItem.toItem();
                            c.sendPacket(PacketCreator.showNameChangeSuccess(item, c.getAccID()));
                            cs.gainCash(4, cItem, chr.getWorld());
                            cs.addToInventory(item);
                        } else {
                            c.sendPacket(PacketCreator.showCashShopMessage((byte) 0));
                        }
                    }
                    c.enableCSActions();
                } else if (action == 0x31) { //world transfer
                    ModifiedCashItemDO cItem = CashItemFactory.getItem(p.readInt());
                    if (cItem == null || !canBuy(chr, cItem, cs.getCash(CashShop.NX_PREPAID))) {
                        c.sendPacket(PacketCreator.showCashShopMessage((byte) 0));
                        c.enableCSActions();
                        return;
                    }
                    if (cItem.getSn() == 50600001 && GameConfig.getServerBoolean("allow_cash_shop_world_transfer")) {
                        int newWorldSelection = p.readInt();

                        int worldTransferError = chr.checkWorldTransferEligibility();
                        if (worldTransferError != 0 || newWorldSelection >= Server.getInstance().getWorldsSize() || Server.getInstance().getWorldsSize() <= 1) {
                            c.sendPacket(PacketCreator.showCashShopMessage((byte) 0));
                            return;
                        } else if (newWorldSelection == c.getWorld()) {
                            c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xDC));
                            return;
                        } else if (c.getAvailableCharacterWorldSlots(newWorldSelection) < 1 || Server.getInstance().getAccountWorldCharacterCount(c.getAccID(), newWorldSelection) >= 3) {
                            c.sendPacket(PacketCreator.showCashShopMessage((byte) 0xDF));
                            return;
                        } else if (!ensureCashInventoryCapacity(c, cs, 1)) {
                            return;
                        } else if (chr.registerWorldTransfer(newWorldSelection)) {
                            Item item = cItem.toItem();
                            c.sendPacket(PacketCreator.showWorldTransferSuccess(item, c.getAccID()));
                            cs.gainCash(4, cItem, chr.getWorld());
                            cs.addToInventory(item);
                        } else {
                            c.sendPacket(PacketCreator.showCashShopMessage((byte) 0));
                        }
                    }
                    c.enableCSActions();
                } else {
                    log.warn("Unhandled action: {}, packet: {}", action, p);
                }
            } finally {
                c.releaseClient();
            }
        } else {
            c.sendPacket(PacketCreator.enableActions());
        }
    }

    private static boolean buySlots(InPacket p, Client c, Character chr, int action) {
        if (p.available() < (action == 0x08 ? 9 : 6)) return false;
        p.skip(1);
        int currency = p.readInt();
        int mode = action == 0x08 ? 1 : p.readByte();
        if (mode != 0 && mode != 1) return false;
        int cost = 4000;
        int amount = 4;
        int type = SlotPurchaseService.WAREHOUSE;
        ModifiedCashItemDO item = null;
        if (mode == 0) {
            if (action == 0x06) {
                if (p.available() < 1) return false;
                type = p.readByte();
                if (type < 1 || type > 4) return false;
            }
        } else {
            if (p.available() < 4) return false;
            int sn = p.readInt();
            item = CashItemFactory.getItem(sn);
            if (item == null || item.getSn() == null || item.getSn() != sn || !item.isSelling()
                    || item.getPrice() == null || item.getPrice() <= 0 || item.getItemId() == null) return false;
            cost = item.getPrice();
            type = slotProduct(action, item.getItemId());
            if (type < 0) return false;
            amount = action == 0x08 ? 1 : 8;
        }
        if (type == SlotPurchaseService.ACCOUNT && !c.canGainCharacterSlot()) {
            chr.dropMessage(1, I18nUtil.getMessage("CashOperationHandler.characterSlot.maxReached",
                    GameConstants.MAX_CHARACTER_SLOTS));
            return false;
        }
        if (!SlotPurchaseService.purchase(c, chr, currency, cost, type, amount)) {
            if (c.isSessionActive()) chr.dropMessage(1, I18nUtil.getMessage("SlotPurchase.retry"));
            return false;
        }
        switch (type) {
            case SlotPurchaseService.ACCOUNT -> c.sendPacket(PacketCreator.showBoughtCharacterSlot(c.getCharacterSlots()));
            case SlotPurchaseService.WAREHOUSE -> c.sendPacket(PacketCreator.showBoughtStorageSlots(chr.getStorage().getSlots()));
            default -> c.sendPacket(PacketCreator.showBoughtInventorySlots(type, chr.getSlots(type)));
        }
        c.sendPacket(PacketCreator.showCash(chr));
        if (item != null && !GameConfig.getServerBoolean("use_enforce_item_suggestion")) {
            Server.getInstance().getWorld(chr.getWorld()).addCashItemBought(item.getSn());
        }
        return true;
    }

    /** 旧商城按商品号精确匹配，不能通过任意廉价商品的 SN 指定扩容种类。 */
    static int slotProduct(int action, int itemId) {
        return switch (action) {
            case 0x06 -> switch (itemId) {
                case 9111000, 9112000, 9113000, 9114000 -> (itemId - 9110000) / 1000;
                default -> -1;
            };
            case 0x07 -> itemId == 9110000 ? SlotPurchaseService.WAREHOUSE : -1;
            case 0x08 -> itemId == SlotPurchaseService.SLOT_COUPON ? SlotPurchaseService.ACCOUNT : -1;
            default -> -1;
        };
    }

    public static boolean checkBirthday(Client c, int idate) {
        int year = idate / 10000;
        int month = (idate - year * 10000) / 100;
        int day = idate - year * 10000 - month * 100;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(0);
        cal.set(year, month - 1, day);
        return c.checkBirthDate(cal);
    }

    private static boolean canBuy(Character chr, ModifiedCashItemDO item, int cash) {
        if (item != null && item.isSelling() && item.getPrice() <= cash) {
            log.info("玩家 {} 购买了现金道具 {} (SN {}) 花费 {}", chr, ItemInformationProvider.getInstance().getName(item.getItemId()), item.getSn(), item.getPrice());
            return true;
        } else {
            return false;
        }
    }

    // 2026-12-04：抵用券×2的余额校验（buy专用，其它action仍走canBuy原价）。
    private static boolean canBuyMultiplied(Character chr, ModifiedCashItemDO item, int cash, int multiplier) {
        if (item != null && item.isSelling() && item.getPrice() * multiplier <= cash) {
            log.info("玩家 {} 购买了现金道具 {} (SN {}) 花费 {} (x{})", chr,
                ItemInformationProvider.getInstance().getName(item.getItemId()), item.getSn(),
                item.getPrice() * multiplier, multiplier);
            return true;
        }
        return false;
    }
}
