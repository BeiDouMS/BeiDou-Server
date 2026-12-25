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
import org.gms.client.autoban.AutobanFactory;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.TradeOffer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.config.GameConfig;
import org.gms.constants.game.GameConstants;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.net.server.channel.Channel;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.server.ItemInformationProvider;
import org.gms.server.Trade;
import org.gms.server.CashTradeRoom;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.HiredMerchant;
import org.gms.server.maps.MapObject;
import org.gms.server.maps.MapObjectType;
import org.gms.server.maps.MiniGame;
import org.gms.server.maps.MiniGame.MiniGameType;
import org.gms.server.maps.PlayerShop;
import org.gms.server.maps.PlayerShopItem;
import org.gms.server.maps.Portal;
import org.gms.util.PacketCreator;

import java.awt.*;
import java.sql.SQLException;
import java.util.Arrays;

import static java.lang.Character.isISOControl;

/**
 * @author Matze
 * @author Ronan - concurrency safety and reviewed minigames
 */
public final class PlayerInteractionHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(PlayerInteractionHandler.class);

    public enum Action {
        CREATE(0),
        INVITE(2),
        DECLINE(3),
        VISIT(4),
        ROOM(5),
        CHAT(6),
        CHAT_THING(8),
        EXIT(0xA),
        OPEN_STORE(0xB),
        OPEN_CASH(0xE),
        SET_ITEMS(0xF),
        SET_MESO(0x10),
        CONFIRM(0x11),
        TRANSACTION(0x14),
        ADD_ITEM(0x16),
        BUY(0x17),
        UPDATE_MERCHANT(0x19),
        UPDATE_PLAYERSHOP(0x1A),
        REMOVE_ITEM(0x1B),
        BAN_PLAYER(0x1C),
        MERCHANT_THING(0x1D),
        OPEN_THING(0x1E),
        PUT_ITEM(0x21),
        MERCHANT_BUY(0x22),
        TAKE_ITEM_BACK(0x26),
        MAINTENANCE_OFF(0x27),
        MERCHANT_ORGANIZE(0x28),
        CLOSE_MERCHANT(0x29),
        REAL_CLOSE_MERCHANT(0x2A),
        MERCHANT_MESO(0x2B),
        SOMETHING(0x2D),
        VIEW_VISITORS(0x2E),
        VIEW_BLACKLIST(0x2F),
        ADD_TO_BLACKLIST(0x30),
        REMOVE_FROM_BLACKLIST(0x31),
        REQUEST_TIE(0x32),
        ANSWER_TIE(0x33),
        GIVE_UP(0x34),
        REQUEST_UNDO(0x36),
        ANSWER_UNDO(0x37),
        EXIT_AFTER_GAME(0x38),
        CANCEL_EXIT_AFTER_GAME(0x39),
        READY(0x3A),
        UN_READY(0x3B),
        EXPEL(0x3C),
        START(0x3D),
        GET_RESULT(0x3E),
        SKIP(0x3F),
        MOVE_OMOK(0x40),
        SELECT_CARD(0x44);
        final byte code;

        Action(int code) {
            this.code = (byte) code;
        }

        public byte getCode() {
            return code;
        }
    }

    private static int establishMiniroomStatus(Character chr, boolean isMinigame) {
        if (isMinigame && (chr.getTrade() != null || chr.getPlayerShop() != null || chr.getHiredMerchant() != null)) {
            return 2;
        }
        if (isMinigame && FieldLimit.CANNOTMINIGAME.check(chr.getMap().getFieldLimit())) {
            return 11;
        }

        if (chr.getChalkboard() != null) {
            return 13;
        }

        if (chr.getEventInstance() != null) {
            return 5;
        }

        return 0;
    }

    // 当前客户端的建房输入框最多 24 个标题字符和 12 个密码字符。
    // 先检查短整型字节长度，再走原 readString 的本地化解码。
    private static String roomText(InPacket p, int limit) {
        if (p.available() < Short.BYTES) return null;
        int position = p.getPosition();
        int bytes = p.readShort();
        if (bytes <= 0 || bytes > limit * 4 || bytes > p.available()) return null;
        p.seek(position);
        String text = p.readString();
        return text.isBlank() || text.codePointCount(0, text.length()) > limit
                || text.codePoints().anyMatch(cp -> cp == 0xfffd || isISOControl(cp)) ? null : text;
    }

    static String roomPassword(InPacket p) {
        if (p.available() == 0) return null;
        return switch (p.readByte()) {
            case 0 -> "";
            case 1 -> roomText(p, 12);
            default -> null;
        };
    }

    record MiniRoomSpec(String title, String password, int variant, int itemId, int pairs) {}

    static MiniRoomSpec roomSpec(InPacket p, int kind) {
        if (kind != 1 && kind != 2) return null;
        String title = roomText(p, 24);
        if (title == null) return null;
        String password = roomPassword(p);
        if (password == null || p.available() != 1) return null;
        int variant = p.readUnsignedByte();
        if (kind == 1) {
            return variant <= 11 ? new MiniRoomSpec(title, password, variant, ItemId.MINI_GAME_BASE + variant, 0) : null;
        }
        if (variant > 2) return null;
        int pairs = variant == 0 ? 6 : variant == 1 ? 10 : 15;
        return new MiniRoomSpec(title, password, variant, ItemId.MATCH_CARDS, pairs);
    }

    @Override
    public final void handlePacket(InPacket p, Client c) {
        if (!c.tryacquireClient()) {    // thanks GabrielSin for pointing dupes within player interactions
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        try {
            byte mode = p.readByte();
            final Character chr = c.getPlayer();

            Trade room = chr.getTrade();
            boolean cash = room != null && room.isCash();
            // 旧 0x0E 开店使用 6 字节。只将独立的 10 字节验证载荷分流，避免开店生日成为入场凭据。
            if (mode == Action.OPEN_CASH.getCode() && p.available() == 10) {
                int operation = p.readUnsignedByte();
                if (p.readByte() == CashTradeRoom.TYPE && (operation == 0 || operation == 4)) {
                    CashTradeRoom.verify(c, operation, p.readInt(), p.readInt());
                } else c.sendPacket(PacketCreator.enableActions());
                return;
            }
            if (mode == Action.OPEN_CASH.getCode() && p.available() != 6) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            if (cash && mode != Action.INVITE.getCode() && mode != Action.DECLINE.getCode()
                    && mode != Action.VISIT.getCode() && mode != Action.CHAT.getCode()
                    && mode != Action.EXIT.getCode() && mode != Action.SET_MESO.getCode()
                    && mode != Action.SET_ITEMS.getCode() && mode != Action.CONFIRM.getCode()) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            if (mode == Action.CREATE.getCode()) {
                if (!chr.isAlive()) {    // thanks GabrielSin for pointing this
                    chr.sendPacket(PacketCreator.getMiniRoomError(4));
                    return;
                }

                if (p.available() == 0) return;
                byte createType = p.readByte();
                if (chr.getMiniGame() != null) {
                    c.sendPacket(PacketCreator.getMiniRoomError(2));
                    return;
                }
                if (createType == CashTradeRoom.TYPE) {
                    CashTradeRoom.create(c, p);
                } else if (createType == 3) {  // trade
                    // 2026-11-30：安全区/活动地图禁交易（地图需配置 fieldLimit 0x800000 才生效）。
                    if (FieldLimit.CANNOTTRADE.check(chr.getMap().getFieldLimit())) {
                        chr.sendPacket(PacketCreator.getMiniRoomError(11));
                        return;
                    }
                    Trade.startTrade(chr);
                } else if (createType == 1 || createType == 2) {
                    int status = establishMiniroomStatus(chr, true);
                    if (status > 0) {
                        chr.sendPacket(PacketCreator.getMiniRoomError(status));
                        return;
                    }
                    MiniRoomSpec spec = roomSpec(p, createType);
                    if (spec == null || !chr.haveItem(spec.itemId())) {
                        chr.sendPacket(PacketCreator.getMiniRoomError(spec == null ? 13 : 6));
                        return;
                    }

                    MiniGame game = new MiniGame(chr, spec.title(), spec.password());
                    game.setPieceType(spec.variant());
                    game.setMatchesToWin(spec.pairs());
                    game.setGameType(createType == 1 ? MiniGameType.OMOK : MiniGameType.MATCH_CARD);
                    // 先把房主的初始 ROOM 排入发送队列，再允许 join 广播访客到场。
                    synchronized (game) {
                        chr.setMiniGame(game);
                        chr.getMap().addMapObject(game);
                        if (game.isOmok()) {
                            chr.getMap().broadcastMessage(PacketCreator.addOmokBox(chr, 1, 0));
                            game.sendOmok(c, spec.variant());
                        } else {
                            chr.getMap().broadcastMessage(PacketCreator.addMatchCardBox(chr, 1, 0));
                            game.sendMatchCard(c, spec.variant());
                        }
                    }
                } else if (createType == 4 || createType == 5) { // shop
                    if (!GameConstants.isFreeMarketRoom(chr.getMapId())) {
                        chr.sendPacket(PacketCreator.getMiniRoomError(15));
                        return;
                    }

                    int status = establishMiniroomStatus(chr, false);
                    if (status > 0) {
                        chr.sendPacket(PacketCreator.getMiniRoomError(status));
                        return;
                    }

                    if (!canPlaceStore(chr)) {
                        return;
                    }

                    String desc = p.readString();
                    p.skip(3);
                    int itemId = p.readInt();
                    if (chr.getInventory(InventoryType.CASH).countById(itemId) < 1) {
                        chr.sendPacket(PacketCreator.getMiniRoomError(6));
                        return;
                    }

                    if (ItemConstants.isPlayerShop(itemId)) {
                        PlayerShop shop = new PlayerShop(chr, desc, itemId);
                        chr.setPlayerShop(shop);
                        chr.getMap().addMapObject(shop);
                        shop.sendShop(c);
                        c.getWorldServer().registerPlayerShop(shop);
                        //c.sendPacket(PacketCreator.getPlayerShopRemoveVisitor(1));
                    } else if (ItemConstants.isHiredMerchant(itemId)) {
                        if (chr.hasMerchant() || c.getWorldServer().getHiredMerchant(chr.getId()) != null) {
                            chr.dropMessage(1, "You already have a store open.");
                            log.warn("Character {} attempted to create a duplicate HiredMerchant on channel {}",
                                    chr.getName(), c.getChannel());
                            return;
                        }

                        HiredMerchant merchant = new HiredMerchant(chr, desc, itemId);
                        Channel channelServer = chr.getClient().getChannelServer();
                        boolean channelAdded = channelServer.addHiredMerchant(chr.getId(), merchant);
                        boolean worldAdded = channelAdded && c.getWorldServer().registerHiredMerchant(merchant);
                        if (channelAdded && worldAdded) {
                            chr.setHiredMerchant(merchant);
                            chr.sendPacket(PacketCreator.getHiredMerchant(chr, merchant, true));
                        } else {
                            if (channelAdded) {
                                channelServer.removeHiredMerchant(chr.getId(), merchant);
                            }
                            chr.dropMessage(1, "You already have a store open.");
                            log.warn("Character {} could not create HiredMerchant because a channel or world instance already exists",
                                    chr.getName());
                        }
                    }
                }
            } else if (mode == Action.INVITE.getCode()) {
                Trade invitation = chr.getTrade();
                if (invitation == null || chr.getMiniGame() != null || invitation.getPartner() != null
                        || invitation.isFullTrade()) {
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }
                Character other = p.available() == Integer.BYTES ? chr.getMap().getCharacterById(p.readInt()) : null;
                // CREATE 已经占用交易位。邀请失败只释放本次空房，不影响已入场的交易。
                if (other == null || chr.getId() == other.getId() || other.getMiniGame() != null) {
                    Trade.rejectEmptyInvite(invitation, Trade.TradeResult.UNSUCCESSFUL);
                    return;
                }
                if (chr.getMap() != other.getMap() || chr.isChangingMaps() || other.isChangingMaps()
                        || chr.isAwayFromWorld() || other.isAwayFromWorld()
                        || chr.getPosition().distanceSq(other.getPosition()) > 400000) {
                    Trade.rejectEmptyInvite(invitation, Trade.TradeResult.UNSUCCESSFUL_ANOTHER_MAP);
                    return;
                }
                Trade.inviteTrade(chr, other);
            } else if (mode == Action.DECLINE.getCode()) {
                if (cash) {
                    if (p.available() == Integer.BYTES) room.rejectCash(p.readInt());
                } else if (p.available() == 0) Trade.declineTrade(chr);
            } else if (mode == Action.VISIT.getCode()) {
                if (cash) {
                    if (p.available() == 6) {
                        int id = p.readInt();
                        if (p.readShort() == 0) room.visitCash(c, id);
                    }
                    return;
                }
                if (chr.getMiniGame() != null) {
                    chr.sendPacket(PacketCreator.getMiniRoomError(2));
                    return;
                }
                Trade invitation = chr.getTrade();
                Trade partner = invitation == null ? null : invitation.getPartner();
                if (partner != null) {
                    // 交易同意只有 04。携带房间 ID 的 VISIT 不能因刚收到交易邀请而变成同意交易。
                    if (p.available() != 0) {
                        chr.sendPacket(PacketCreator.getMiniRoomError(2));
                        return;
                    }
                    if (chr.getTrade() == invitation && partner.getChr().getTrade() == partner
                            && !invitation.isFullTrade() && !partner.isFullTrade()) {
                        Trade.visitTrade(chr, partner.getChr());
                    } else {
                        chr.sendPacket(PacketCreator.getMiniRoomError(2));
                        return;
                    }
                } else {
                    if (isTradeOpen(chr)) {
                        return;
                    }

                    if (p.available() < Integer.BYTES) return;
                    int oid = p.readInt();
                    MapObject ob = chr.getMap().getMapObject(oid);
                    if (ob instanceof PlayerShop shop) {
                        shop.visitShop(chr);
                    } else if (ob instanceof MiniGame game) {
                        int status = chr.isAlive() ? establishMiniroomStatus(chr, true) : 4;
                        String pw = roomPassword(p);
                        if (status != 0) {
                            chr.sendPacket(PacketCreator.getMiniRoomError(status));
                        } else if (pw == null || p.available() != 0 || !game.checkPassword(pw)) {
                            chr.sendPacket(PacketCreator.getMiniRoomError(22));
                        } else if (!game.join(chr)) {
                            chr.sendPacket(PacketCreator.getMiniRoomError(2));
                        }
                    } else if (ob instanceof HiredMerchant merchant && chr.getHiredMerchant() == null) {
                        merchant.visitShop(chr);
                    }
                }
            } else if (mode == Action.CHAT.getCode()) { // chat lol
                HiredMerchant merchant = chr.getHiredMerchant();
                if (cash) {
                    String text = roomText(p, 128);
                    if (text != null && p.available() == 0) room.chat(text);
                } else if (chr.getTrade() != null) {
                    chr.getTrade().chat(p.readString());
                } else if (chr.getPlayerShop() != null) { //mini game
                    PlayerShop shop = chr.getPlayerShop();
                    if (shop != null) {
                        shop.chat(c, p.readString());
                    }
                } else if (chr.getMiniGame() != null) {
                    MiniGame game = chr.getMiniGame();
                    if (game != null) {
                        game.chat(c, p.readString());
                    }
                } else if (merchant != null) {
                    merchant.sendMessage(chr, p.readString());
                }
            } else if (mode == Action.EXIT.getCode()) {
                if (chr.getTrade() != null) {
                    Trade.cancelTrade(chr, Trade.TradeResult.PARTNER_CANCEL);
                } else {
                    chr.closePlayerShop();
                    chr.closeMiniGame(false);
                    chr.closeHiredMerchant(true);
                }
            } else if (mode == Action.OPEN_STORE.getCode() || mode == Action.OPEN_CASH.getCode()) {
                if (isTradeOpen(chr)) {
                    return;
                }

                if (mode == Action.OPEN_STORE.getCode()) {
                    p.readByte();    //01
                } else {
                    p.readShort();
                    int birthday = p.readInt();
                    if (!CashOperationHandler.checkBirthday(c, birthday)) { // birthday check here found thanks to lucasziron //感谢lucasziron，生日支票在这里找到了
                        c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message1")));
                        return;
                    }

                    c.sendPacket(PacketCreator.hiredMerchantOwnerMaintenanceLeave());
                }

                if (!canPlaceStore(chr)) {    // thanks Ari for noticing player shops overlapping on opening time   //感谢阿里注意到玩家商店在开放时间重叠
                    return;
                }

                PlayerShop shop = chr.getPlayerShop();
                HiredMerchant merchant = chr.getHiredMerchant();
                if (shop != null && shop.isOwner(chr)) {
                    if (GameConfig.getServerBoolean("use_erase_permit_on_open_shop")) {
                        try {
                            InventoryManipulator.removeById(c, InventoryType.CASH, shop.getItemId(), 1, true, false);
                        } catch (RuntimeException re) {
                        } // fella does not have a player shop permit... //这家伙没有玩家商店许可证。。。
                    }

                    chr.getMap().broadcastMessage(PacketCreator.updatePlayerShopBox(shop));
                    shop.setOpen(true);
                } else if (merchant != null && merchant.isOwner(chr)) {
                    chr.setHasMerchant(true);
                    merchant.setOpen(true);
                    chr.getMap().addMapObject(merchant);
                    chr.setHiredMerchant(null);
                    chr.getMap().broadcastMessage(PacketCreator.spawnHiredMerchantBox(merchant));
                }
            } else if (mode >= Action.REQUEST_TIE.getCode() && mode <= Action.SELECT_CARD.getCode()) {
                MiniGame game = chr.getMiniGame();
                if (game == null) return;
                if (mode == Action.READY.getCode() || mode == Action.UN_READY.getCode()) {
                    game.ready(chr, mode == Action.READY.getCode());
                } else if (mode == Action.START.getCode()) {
                    game.start(chr);
                } else if (mode == Action.GIVE_UP.getCode()) {
                    game.giveUp(chr);
                } else if (mode == Action.REQUEST_TIE.getCode()) {
                    game.requestTie(chr);
                } else if (mode == Action.ANSWER_TIE.getCode() && p.available() == 1) {
                    game.answerTie(chr, p.readByte());
                } else if (mode == Action.REQUEST_UNDO.getCode() && p.available() == 0) {
                    game.requestUndo(chr);
                } else if (mode == Action.ANSWER_UNDO.getCode() && p.available() == 1) {
                    game.answerUndo(chr, p.readByte());
                } else if (mode == Action.SKIP.getCode()) {
                    game.skipTurn(chr);
                } else if (mode == Action.MOVE_OMOK.getCode() && p.available() == 9) {
                    game.setPiece(p.readInt(), p.readInt(), p.readByte(), chr);
                } else if (mode == Action.SELECT_CARD.getCode() && p.available() == 2) {
                    game.selectCard(chr, p.readByte(), p.readByte());
                } else if (mode == Action.EXPEL.getCode()) {
                    game.expel(chr);
                } else if (mode == Action.EXIT_AFTER_GAME.getCode() || mode == Action.CANCEL_EXIT_AFTER_GAME.getCode()) {
                    game.setQuitAfterGame(chr, mode == Action.EXIT_AFTER_GAME.getCode());
                }
            } else if (mode == Action.SET_MESO.getCode()) {
                // 2026-11-30：状态错位时 trade/partner 可能为 null，加保护避免 NPE。
                Trade trade = chr.getTrade();
                if (trade == null || trade.getPartner() == null || p.available() != Long.BYTES) {
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }
                trade.setMeso(p.readLong());
            } else if (mode == Action.SET_ITEMS.getCode()) {
                if (room == null || p.available() != 6) {
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }
                ItemInformationProvider ii = ItemInformationProvider.getInstance();
                InventoryType ivType = InventoryType.getByType(p.readByte());
                short pos = p.readShort();
                short quantity = p.readShort();
                byte targetSlot = p.readByte();
                if (ivType.getType() < 1 || ivType.getType() > 5 || pos <= 0
                        || pos > chr.getInventory(ivType).getSlotLimit()) {
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }
                Item item = chr.getInventory(ivType).getItem(pos);

                if (!TradeOffer.validTarget(targetSlot)) {
                    log.warn(I18nUtil.getLogMessage("PlayerInteractionHandler.warn1"), chr.getName());
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }

                if (item == null) {
                    c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message2")));
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }
                // 只有已完成双方验证的独立现金房可以接收现金报价。拒绝宠物必须在卸下宠物之前。
                if (cash && !room.acceptsCashItem(item, quantity)) {
                    c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message6")));
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }
                if (!cash && !GameConfig.getServerBoolean("trade_limit_item_cash") && ii.isUnmerchable(item.getItemId())) {
                    if (ItemConstants.isPet(item.getItemId())) {
                        c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message3")));
                    } else {
                        c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message4")));
                    }
                    log.warn(I18nUtil.getLogMessage("PlayerInteractionHandler.warn2"), chr.getName(),item.getInventoryType().getName(),ItemInformationProvider.getInstance().getName(item.getItemId()),item.getItemId());
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }

                if (quantity < 1 || quantity > item.getQuantity()) {
                    c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message5")));  //交易物品数量不足
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }

                Trade trade = room;
                if (trade == chr.getTrade()) {
                    if ((quantity <= item.getQuantity() && quantity >= 0) || ItemConstants.isRechargeable(item.getItemId())) {
                        // 模板的不可丢弃限制可以配置，实例绑定（包括已用掉的剪刀）不能放行。
                        if (item.hasUntradeableFlag() || (!GameConfig.getServerBoolean("trade_limit_item_nodrop")
                                && ii.isDropRestricted(item.getItemId()) && !KarmaManipulator.hasKarmaFlag(item))) {
                            log.warn(I18nUtil.getLogMessage("PlayerInteractionHandler.warn3"), chr.getName(), item.getInventoryType().getName(), item.getItemId());
                            c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message6")));
                            c.sendPacket(PacketCreator.enableActions());
                            return;
                        }

                        Inventory inv = chr.getInventory(ivType);
                        if (!trade.canAddItem(inv, pos, targetSlot)) {
                            c.sendPacket(PacketCreator.enableActions());
                            return;
                        }
                        if (ItemConstants.isRechargeable(item.getItemId())) quantity = item.getQuantity();
                        // 收回已召唤宠物会取 petLock 并存档，宠物副本也会查库；不能占着背包锁等。
                        if (item.getPetId() >= 0) {
                            int petIdx = chr.getPetIndex(item.getPetId());
                            if (petIdx >= 0) {
                                var pet = chr.getPet(petIdx);
                                if (pet == null || pet.getUniqueId() != item.getPetId()) {
                                    c.sendPacket(PacketCreator.enableActions());
                                    return;
                                }
                                chr.unEquipPet(pet, true);
                            }
                        }
                        TradeOffer offer = TradeOffer.create(inv, item, quantity, targetSlot);
                        inv.lockInventory();
                        try {
                            if (offer == null || offer.slot() != pos || !offer.current()
                                    || (ItemConstants.isRechargeable(item.getItemId()) && quantity != item.getQuantity())) {
                                c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message2")));
                                c.sendPacket(PacketCreator.enableActions());
                                return;
                            }
                            if (!trade.addItem(offer)) {
                                c.sendPacket(PacketCreator.enableActions());
                                return;
                            }
                        } catch (Exception e) {
                            log.warn(I18nUtil.getLogMessage("PlayerInteractionHandler.warn4"), chr, ii.getName(item.getItemId()), item.getQuantity(), targetSlot, e);
                        } finally {
                            inv.unlockInventory();
                        }
                    }
                }
            } else if (mode == Action.CONFIRM.getCode()) {
                if (cash) {
                    room.confirmCash(p);
                } else if (p.available() == 0) {
                    Trade.completeTrade(chr);
                } else if (p.available() == Trade.Confirmation.BYTES) {
                    Trade.completeTrade(chr, new Trade.Confirmation(p.readInt(), p.readInt(), p.readLong(), p.readLong()));
                } else {
                    Trade.cancelTrade(chr, Trade.TradeResult.UNSUCCESSFUL);
                }
            } else if (mode == Action.ADD_ITEM.getCode() || mode == Action.PUT_ITEM.getCode()) {
                if (isTradeOpen(chr)) {
                    return;
                }

                InventoryType ivType = InventoryType.getByType(p.readByte());
                short slot = p.readShort();
                short bundles = p.readShort();
                Item ivItem = chr.getInventory(ivType).getItem(slot);

                if (ivItem == null || ivItem.isUntradeable()) {
                    c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message7")));
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                } else if (ItemInformationProvider.getInstance().isUnmerchable(ivItem.getItemId())) {
                    if (ItemConstants.isPet(ivItem.getItemId())) {
                        c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message8")));
                    } else {
                        c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message9")));
                    }

                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }

                short perBundle = p.readShort();

                if (ItemConstants.isRechargeable(ivItem.getItemId())) {
                    perBundle = 1;
                    bundles = 1;
                } else if (ivItem.getQuantity() < (bundles * perBundle)) {     // thanks GabrielSin for finding a dupe here //感谢GabrielSin在这里找到了一个骗子
                    c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message7")));
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }

                int price = p.readInt();
                if (perBundle <= 0 || perBundle * bundles > 2000 || bundles <= 0 || price <= 0 || price > Integer.MAX_VALUE) {
                    AutobanFactory.PACKET_EDIT.alert(chr, chr.getName() + I18nUtil.getMessage("PlayerInteractionHandler.message10"));
                    log.warn(I18nUtil.getLogMessage("PlayerInteractionHandler.warn5"),
                            chr.getName(), perBundle, perBundle * bundles, bundles, price);
                    return;
                }

                Item sellItem = ivItem.copyForTransfer();
                if (!ItemConstants.isRechargeable(ivItem.getItemId())) {
                    sellItem.setQuantity(perBundle);
                }

                PlayerShopItem shopItem = new PlayerShopItem(sellItem, bundles, price);
                PlayerShop shop = chr.getPlayerShop();
                HiredMerchant merchant = chr.getHiredMerchant();
                if (shop != null && shop.isOwner(chr)) {
                    Inventory inv = chr.getInventory(ivType);
                    inv.lockInventory();
                    try {
                        Item checkItem = inv.getItem(slot);
                        if (checkItem != ivItem || checkItem.getQuantity() < (bundles * perBundle)) {
                            c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message7")));
                            c.sendPacket(PacketCreator.enableActions());
                            return;
                        }

                        if (shop.isOpen() || !shop.addItem(shopItem)) { // thanks Vcoc for pointing an exploit with unlimited shop slots    //感谢Vcoc指出了一个具有无限商店插槽的漏洞
                            c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message11")));
                            return;
                        }

                        if (ItemConstants.isRechargeable(ivItem.getItemId())) {
                            InventoryManipulator.removeFromSlot(c, ivType, slot, ivItem.getQuantity(), true);
                        } else {
                            InventoryManipulator.removeFromSlot(c, ivType, slot, (short) (bundles * perBundle), true);
                        }
                    } finally {
                        inv.unlockInventory();
                    }

                    c.sendPacket(PacketCreator.getPlayerShopItemUpdate(shop));
                } else if (merchant != null && merchant.isOwner(chr)) {
                    if (ivType.equals(InventoryType.CASH) && merchant.isPublished()) {
                        c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message12")));
                        return;
                    }

                    Inventory inv = chr.getInventory(ivType);
                    inv.lockInventory();
                    try {
                        Item checkItem = inv.getItem(slot);
                        if (checkItem != ivItem || checkItem.getQuantity() < (bundles * perBundle)) {
                            c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message7")));
                            c.sendPacket(PacketCreator.enableActions());
                            return;
                        }

                        if (merchant.isOpen() || !merchant.addItem(shopItem)) { // thanks Vcoc for pointing an exploit with unlimited shop slots    //感谢Vcoc指出了一个具有无限商店插槽的漏洞
                            c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message11")));
                            return;
                        }

                        if (ItemConstants.isRechargeable(ivItem.getItemId())) {
                            InventoryManipulator.removeFromSlot(c, ivType, slot, ivItem.getQuantity(), true);
                        } else {
                            InventoryManipulator.removeFromSlot(c, ivType, slot, (short) (bundles * perBundle), true);
                        }
                    } finally {
                        inv.unlockInventory();
                    }

                    c.sendPacket(PacketCreator.updateHiredMerchant(merchant, chr));

                    if (GameConfig.getServerBoolean("use_enforce_merchant_save")) {
                        chr.saveCharToDB(false);
                    }

                    try {
                        merchant.saveItems(false);   // thanks Masterrulax for realizing yet another dupe with merchants/Fredrick   //感谢Masterrulax再次欺骗商家/弗雷德里克
                    } catch (SQLException ex) {
                        ex.printStackTrace();
                    }
                } else {
                    c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message13")));
                }
            } else if (mode == Action.REMOVE_ITEM.getCode()) {
                if (isTradeOpen(chr)) {
                    return;
                }

                PlayerShop shop = chr.getPlayerShop();
                if (shop != null && shop.isOwner(chr)) {
                    if (shop.isOpen()) {
                        c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message14")));
                        return;
                    }

                    int slot = p.readShort();
                    if (slot >= shop.getItems().size() || slot < 0) {
                        AutobanFactory.PACKET_EDIT.alert(chr, chr.getName() + I18nUtil.getMessage("PlayerInteractionHandler.message15"));
                        log.warn(I18nUtil.getLogMessage("PlayerInteractionHandler.warn6"), chr.getName(), slot);
                        c.disconnect(true, false);
                        return;
                    }

                    shop.takeItemBack(slot, chr);
                }
            } else if (mode == Action.MERCHANT_MESO.getCode()) {
                HiredMerchant merchant = chr.getHiredMerchant();
                if (merchant == null) {
                    return;
                }

                merchant.withdrawMesos(chr);

            } else if (mode == Action.VIEW_VISITORS.getCode()) {
                HiredMerchant merchant = chr.getHiredMerchant();
                if (merchant == null || !merchant.isOwner(chr)) {
                    return;
                }
                c.sendPacket(PacketCreator.viewMerchantVisitorHistory(merchant.getVisitorHistory()));
            } else if (mode == Action.VIEW_BLACKLIST.getCode()) {
                HiredMerchant merchant = chr.getHiredMerchant();
                if (merchant == null || !merchant.isOwner(chr)) {
                    return;
                }

                c.sendPacket(PacketCreator.viewMerchantBlacklist(merchant.getBlacklist()));
            } else if (mode == Action.ADD_TO_BLACKLIST.getCode()) {
                HiredMerchant merchant = chr.getHiredMerchant();
                if (merchant == null || !merchant.isOwner(chr)) {
                    return;
                }
                String chrName = p.readString();
                merchant.addToBlacklist(chrName);
            } else if (mode == Action.REMOVE_FROM_BLACKLIST.getCode()) {
                HiredMerchant merchant = chr.getHiredMerchant();
                if (merchant == null || !merchant.isOwner(chr)) {
                    return;
                }
                String chrName = p.readString();
                merchant.removeFromBlacklist(chrName);
            } else if (mode == Action.MERCHANT_ORGANIZE.getCode()) {
                HiredMerchant merchant = chr.getHiredMerchant();
                if (merchant == null || !merchant.isOwner(chr)) {
                    return;
                }

                merchant.withdrawMesos(chr);
                merchant.clearInexistentItems();

                if (merchant.getItems().isEmpty()) {
                    merchant.closeOwnerMerchant(chr);
                    return;
                }
                c.sendPacket(PacketCreator.updateHiredMerchant(merchant, chr));

            } else if (mode == Action.BUY.getCode() || mode == Action.MERCHANT_BUY.getCode()) {
                if (isTradeOpen(chr)) {
                    return;
                }

                int itemid = p.readByte();
                short quantity = p.readShort();
                if (quantity < 1) {
                    AutobanFactory.PACKET_EDIT.alert(chr, chr.getName() + I18nUtil.getMessage("PlayerInteractionHandler.message16"));
                    log.warn(I18nUtil.getLogMessage("PlayerInteractionHandler.warn7"), chr.getName(), itemid, quantity);
                    c.disconnect(true, false);
                    return;
                }
                PlayerShop shop = chr.getPlayerShop();
                HiredMerchant merchant = chr.getHiredMerchant();
                if (shop != null && shop.isVisitor(chr)) {
                    if (shop.buy(c, itemid, quantity)) {
                        shop.broadcast(PacketCreator.getPlayerShopItemUpdate(shop));
                    }
                } else if (merchant != null && !merchant.isOwner(chr)) {
                    merchant.buy(c, itemid, quantity);
                    merchant.broadcastToVisitorsThreadsafe(PacketCreator.updateHiredMerchant(merchant, chr));
                }
            } else if (mode == Action.TAKE_ITEM_BACK.getCode()) {
                if (isTradeOpen(chr)) {
                    return;
                }

                HiredMerchant merchant = chr.getHiredMerchant();
                if (merchant != null && merchant.isOwner(chr)) {
                    if (merchant.isOpen()) {
                        c.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("PlayerInteractionHandler.message14")));
                        return;
                    }

                    int slot = p.readShort();
                    if (slot >= merchant.getItems().size() || slot < 0) {
                        AutobanFactory.PACKET_EDIT.alert(chr, chr.getName() + I18nUtil.getMessage("PlayerInteractionHandler.message17"));
                        log.warn(I18nUtil.getLogMessage("PlayerInteractionHandler.warn6", chr.getName(), slot));
                        c.disconnect(true, false);
                        return;
                    }

                    merchant.takeItemBack(slot, chr);
                }
            } else if (mode == Action.CLOSE_MERCHANT.getCode()) {
                if (isTradeOpen(chr)) {
                    return;
                }

                HiredMerchant merchant = chr.getHiredMerchant();
                if (merchant != null) {
                    merchant.closeOwnerMerchant(chr);
                }
            } else if (mode == Action.MAINTENANCE_OFF.getCode()) {
                if (isTradeOpen(chr)) {
                    return;
                }

                HiredMerchant merchant = chr.getHiredMerchant();
                if (merchant != null) {
                    if (merchant.isOwner(chr)) {
                        if (merchant.getItems().isEmpty()) {
                            merchant.closeOwnerMerchant(chr);
                        } else {
                            merchant.clearMessages();
                            merchant.setOpen(true);
                            merchant.getMap().broadcastMessage(PacketCreator.updateHiredMerchantBox(merchant));
                        }
                    }
                }

                chr.setHiredMerchant(null);
                c.sendPacket(PacketCreator.enableActions());
            } else if (mode == Action.BAN_PLAYER.getCode()) {
                p.skip(1);

                PlayerShop shop = chr.getPlayerShop();
                if (shop != null && shop.isOwner(chr)) {
                    shop.banPlayer(p.readString());
                }
            }
        } finally {
            c.releaseClient();
        }
    }

    private static boolean isTradeOpen(Character chr) {
        if (chr.getTrade() != null) {   // thanks to Rien dev team  //感谢Rien开发团队
            //Apparently there is a dupe exploit that causes racing conditions when saving/retrieving from the db with stuff like trade open.
            //显然，在使用诸如trade open之类的东西从数据库中保存/检索时，有一个欺骗漏洞会导致赛车状态。
            chr.sendPacket(PacketCreator.enableActions());
            return true;
        }

        return false;
    }

    private static boolean canPlaceStore(Character chr) {
        try {
            for (MapObject mmo : chr.getMap().getMapObjectsInRange(chr.getPosition(), 23000, Arrays.asList(MapObjectType.HIRED_MERCHANT, MapObjectType.PLAYER))) {
                if (mmo instanceof Character mc) {
                    if (mc.getId() == chr.getId()) {
                        continue;
                    }

                    PlayerShop shop = mc.getPlayerShop();
                    if (shop != null && shop.isOwner(mc)) {
                        chr.sendPacket(PacketCreator.getMiniRoomError(13));
                        return false;
                    }
                } else {
                    chr.sendPacket(PacketCreator.getMiniRoomError(13));
                    return false;
                }
            }

            Point cpos = chr.getPosition();
            Portal portal = chr.getMap().findClosestTeleportPortal(cpos);
            if (portal != null && portal.getPosition().distance(cpos) < 120.0) {
                chr.sendPacket(PacketCreator.getMiniRoomError(10));
                return false;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return true;
    }
}
