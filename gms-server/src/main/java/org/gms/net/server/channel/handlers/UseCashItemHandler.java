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

import org.gms.client.CannoneerTraining;
import org.gms.client.MercedesTraining;
import org.gms.client.PathfinderTraining;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.SkillMacro;
import org.gms.client.creator.veteran.BowmanCreator;
import org.gms.client.creator.veteran.MagicianCreator;
import org.gms.client.creator.veteran.PirateCreator;
import org.gms.client.creator.veteran.ThiefCreator;
import org.gms.client.creator.veteran.WarriorCreator;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Equip.ScrollResult;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.client.processor.npc.DueyProcessor;
import org.gms.client.processor.stat.AssignAPProcessor;
import org.gms.client.processor.stat.AssignSPProcessor;
import org.gms.config.GameConfig;
import org.gms.constants.game.GameConstants;
import org.gms.constants.id.ItemId;
import org.gms.constants.id.MapId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.constants.skills.Aran;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.out.SendNoteSuccessPacket;
import org.gms.net.server.Server;
import org.gms.service.SlotPurchaseService;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.server.ItemInformationProvider;
import org.gms.server.Shop;
import org.gms.server.ShopFactory;
import org.gms.server.StatEffect;
import org.gms.server.TimerManager;
import org.gms.server.maps.AbstractMapObject;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.Kite;
import org.gms.server.maps.Mist;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.MapleTVEffect;
import org.gms.server.maps.PlayerShopItem;
import org.gms.service.NoteService;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.function.IntFunction;

import static java.util.concurrent.TimeUnit.DAYS;
import static java.util.concurrent.TimeUnit.SECONDS;

public final class UseCashItemHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(UseCashItemHandler.class);

    private final NoteService noteService;

    public UseCashItemHandler(NoteService noteService) {
        this.noteService = noteService;
    }

    @Override
    public void handlePacket(InPacket p, Client c) {
        final Character player = c.getPlayer();

        long timeNow = currentServerTime();
        if (timeNow - player.getLastUsedCashItem() < 3000) {
            if (p.available() >= Short.BYTES + Integer.BYTES) {
                p.readShort();
                int type = p.readInt() / 10000;
                if (type == 557) c.sendPacket(PacketCreator.sendHammerMessage());
                if (type == 561) c.sendPacket(PacketCreator.sendVegaScroll(0x42));
            }
            player.dropMessage(1, I18nUtil.getMessage("UseCashItemHandler.handlePacket.message9"));
            c.enableActions();
            return;
        }
        player.setLastUsedCashItem(timeNow);

        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        short position = p.readShort(); //使用的道具位置
        int itemId = p.readInt();
        int itemType = itemId / 10000;  //装备类型

        // 七彩棱镜 5782000：双击仅开窗，不经过 itemType 分发/消耗；
        // 真正消耗一枚棱镜发生在 0x11D CONFIRM 成功确认染色时。
        if (itemId == 5782000) {
            player.sendPacket(org.gms.server.coloring.ColoringPrismPackets.open());
            c.enableActions();
            return;
        }

        Inventory cashInv = player.getInventory(InventoryType.CASH);
        if (itemType == 505) {
            InventoryTransfer payment = resetPoints(c, p, position, itemId, cashInv, timeNow, SkillFactory::getSkill);
            if (payment != null) {
                payment.notifyPlayer(player);
            } else {
                c.enableActions();
            }
            return;
        }
        if (itemType == 557) {
            // 金锤必须使用确认窗口提交的原槽，不允许下面的同 ID 跨槽回退。
            ViciousHammer result = c.getPlayer() == player && player.isAlive()
                    ? ViciousHammer.apply(p, position, itemId, cashInv,
                            player.getInventory(InventoryType.EQUIP), ii, timeNow) : null;
            if (result != null) {
                result.payment().notifyPlayer(player);
                c.sendPacket(PacketCreator.sendHammerData(result.used()));
                if (result.succeeded()) player.forceUpdateItem(result.target());
            } else {
                c.sendPacket(PacketCreator.sendHammerMessage());
            }
            c.enableActions();
            return;
        }
        if (itemType == 561) {
            // 维加只认原现金格。和金锤一样，必须在下方同 ID 跨格回退前处理。
            if (!c.tryacquireClient()) {
                c.sendPacket(PacketCreator.sendVegaScroll(0x42));
                c.enableActions();
                return;
            }
            try {
                VegaResult result = c.getPlayer() == player && player.isAlive()
                        ? applyVega(p, position, itemId, cashInv, player.getInventory(InventoryType.EQUIP),
                                player.getInventory(InventoryType.USE), ii, player.isGM())
                        : null;
                if (result == null) {
                    c.sendPacket(PacketCreator.sendVegaScroll(0x42));
                    return;
                }
                c.sendPacket(PacketCreator.sendVegaScroll(0x40));
                result.payment().notifyPlayer(player);
                c.sendPacket(PacketCreator.modifyInventory(true, result.changes()));
                c.sendPacket(PacketCreator.sendVegaScroll(result.effect() == ScrollResult.SUCCESS ? 0x41 : 0x43));
                player.getMap().broadcastMessage(PacketCreator.getScrollEffect(player.getId(), result.effect(), false, false));
            } finally {
                c.releaseClient();
                c.enableActions();
            }
            return;
        }
        if (itemType == 543) {
            // 只允许提交时的原格，不能借用下方同 ID 查找回退。
            if (!c.tryacquireClient()) {
                c.enableActions();
                return;
            }
            try {
                useCharacterCard(p, c, player, position, itemId);
            } finally {
                c.releaseClient();
                c.enableActions();
            }
            return;
        }
        Item toUse = cashInv.getItem(position);
        if (toUse == null || toUse.getItemId() != itemId) {
            toUse = cashInv.findById(itemId);

            if (toUse == null) {
                c.enableActions();
                return;
            }

            position = toUse.getPosition();
        }

        if (toUse.getQuantity() < 1) {
            c.enableActions();
            return;
        }

        String medal = "";
        Item medalItem = player.getInventory(InventoryType.EQUIPPED).getItem((short) -49);
        if (medalItem != null) {
            medal = "<" + ii.getName(medalItem.getItemId()) + "> ";
        }

        if (itemType == 504) { // vip teleport rock//缩地石
            String error1 = I18nUtil.getMessage("UseCashItemHandler.handlePacket.error1");
            boolean vip = p.readByte() == 1 && itemId / 1000 >= 5041;
            remove(c, position, itemId);
            boolean success = false;
            if (!vip) {
                int mapId = p.readInt();
                if (itemId / 1000 >= 5041 || mapId / 100000000 == player.getMapId() / 100000000) { //check vip or same continent
                    MapleMap targetMap = c.getChannelServer().getMapFactory().getMap(mapId);
                    if (!FieldLimit.CANNOTVIPROCK.check(targetMap.getFieldLimit()) && (targetMap.getForcedReturnId() == MapId.NONE || MapId.isMapleIsland(mapId))) {
                        success = player.tryForceChangeMap(targetMap, targetMap.getRandomPlayerSpawnpoint());
                    } else {
                        player.dropMessage(1, error1);
                    }
                } else {
                    player.dropMessage(1, I18nUtil.getMessage("UseCashItemHandler.handlePacket.message1"));
                }
            } else {
                String name = p.readString();
                Character victim = c.getChannelServer().getPlayerStorage().getCharacterByName(name);

                if (victim != null) {
                    MapleMap targetMap = victim.getMap();
                    if (!FieldLimit.CANNOTVIPROCK.check(targetMap.getFieldLimit()) && (targetMap.getForcedReturnId() == MapId.NONE || MapId.isMapleIsland(targetMap.getId()))) {
                        if (!victim.isGM() || victim.gmLevel() <= player.gmLevel()) {   // thanks Yoboes for noticing non-GM's being unreachable through rocks
                            success = player.tryForceChangeMap(targetMap, targetMap.findClosestPlayerSpawnpoint(victim.getPosition()));
                        } else {
                            player.dropMessage(1, error1);
                        }
                    } else {
                        player.dropMessage(1, I18nUtil.getMessage("UseCashItemHandler.handlePacket.message2"));
                    }
                } else {
                    player.dropMessage(1, I18nUtil.getMessage("UseCashItemHandler.handlePacket.message3"));
                }
            }

            if (!success) {
                InventoryManipulator.addById(c, itemId, (short) 1);
                c.enableActions();
            }
        } else if (itemType == 506) {//操作道具的现金物品、取名、封印、孵化
            Item eq = null;
            if (itemId == 5060000) { // Item tag.
                int equipSlot = p.readShort();
                if (equipSlot == 0) {
                    return;
                }
                eq = player.getInventory(InventoryType.EQUIPPED).getItem((short) equipSlot);
                eq.setOwner(player.getName());
            } else if (itemId == 5060001 || itemId == 5061000 || itemId == 5061001 || itemId == 5061002 || itemId == 5061003) { // Sealing lock
                InventoryType type = InventoryType.getByType((byte) p.readInt());
                eq = player.getInventory(type).getItem((short) p.readInt());
                if (eq == null) { //Check if the type is EQUIPMENT?
                    return;
                }
                short flag = eq.getFlag();
                if (eq.getExpiration() > -1 && (eq.getFlag() & ItemConstants.LOCK) != ItemConstants.LOCK) {
                    return; //No perma items pls
                }
                flag |= ItemConstants.LOCK;
                eq.setFlag(flag);

                long period = 0;
                if (itemId == 5061000) {
                    period = 7;
                } else if (itemId == 5061001) {
                    period = 30;
                } else if (itemId == 5061002) {
                    period = 90;
                } else if (itemId == 5061003) {
                    period = 365;
                }

                if (period > 0) {
                    long expiration = eq.getExpiration() > -1 ? eq.getExpiration() : currentServerTime();
                    eq.setExpiration(expiration + DAYS.toMillis(period));
                }

                // double-remove found thanks to BHB
            } else if (itemId == 5060002) { // Incubator
                byte inventory2 = (byte) p.readInt();
                short slot2 = (short) p.readInt();
                Item item2 = player.getInventory(InventoryType.getByType(inventory2)).getItem(slot2);
                if (item2 == null) // hacking
                {
                    return;
                }
                if (getIncubatedItem(c, itemId)) {
                    InventoryManipulator.removeFromSlot(c, InventoryType.getByType(inventory2), slot2, (short) 1, false);
                    remove(c, position, itemId);
                }
                return;
            }
            p.readInt(); // time stamp
            if (eq != null) {
                player.forceUpdateItem(eq);
                remove(c, position, itemId);
            }
        } else if (itemType == 507) {   //喇叭
            boolean whisper;
            switch ((itemId / 1000) % 10) {
                case 1: // Megaphone
                    if (player.getLevel() > 9) {
                        player.getClient().getChannelServer().broadcastPacket(PacketCreator.serverNotice(2, medal + player.getName() + " : " + p.readString()));
                    } else {
                        player.dropMessage(1, I18nUtil.getMessage("UseCashItemHandler.handlePacket.message4"));
                        return;
                    }
                    break;
                case 2: // Super megaphone
                    Server.getInstance().broadcastMessage(c.getWorld(), PacketCreator.serverNotice(3, c.getChannel(), medal + player.getName() + " : " + p.readString(), (p.readByte() != 0)));
                    break;
                case 5: // Maple TV
                    int tvType = itemId % 10;
                    boolean megassenger = false;
                    boolean ear = false;
                    Character victim = null;
                    if (tvType != 1) {
                        if (tvType >= 3) {
                            megassenger = true;
                            if (tvType == 3) {
                                p.readByte();
                            }
                            ear = 1 == p.readByte();
                        } else if (tvType != 2) {
                            p.readByte();
                        }
                        if (tvType != 4) {
                            victim = c.getChannelServer().getPlayerStorage().getCharacterByName(p.readString());
                        }
                    }
                    List<String> messages = new LinkedList<>();
                    StringBuilder builder = new StringBuilder();
                    for (int i = 0; i < 5; i++) {
                        String message = p.readString();
                        if (megassenger) {
                            builder.append(" ").append(message);
                        }
                        messages.add(message);
                    }
                    p.readInt();

                    if (!MapleTVEffect.broadcastMapleTVIfNotActive(player, victim, messages, tvType)) {
                        player.dropMessage(1, I18nUtil.getMessage("UseCashItemHandler.handlePacket.message5"));
                        return;
                    }

                    if (megassenger) {
                        Server.getInstance().broadcastMessage(c.getWorld(), PacketCreator.serverNotice(3, c.getChannel(), medal + player.getName() + " : " + builder, ear));
                    }

                    break;
                case 6: //item megaphone
                    String msg = medal + player.getName() + " : " + p.readString();
                    whisper = p.readByte() == 1;
                    Item item = null;
                    if (p.readByte() == 1) { //item
                        item = player.getInventory(InventoryType.getByType((byte) p.readInt())).getItem((short) p.readInt());
                        if (item == null) //hack
                        {
                            return;
                        }

                        // thanks Conrad for noticing that untradeable items should be allowed in megas
                    }
                    Server.getInstance().broadcastMessage(c.getWorld(), PacketCreator.itemMegaphone(msg, whisper, c.getChannel(), item));
                    break;
                case 7: //triple megaphone
                    int lines = p.readByte();
                    if (lines < 1 || lines > 3) //hack
                    {
                        return;
                    }
                    String[] msg2 = new String[lines];
                    for (int i = 0; i < lines; i++) {
                        msg2[i] = medal + player.getName() + " : " + p.readString();
                    }
                    whisper = p.readByte() == 1;
                    Server.getInstance().broadcastMessage(c.getWorld(), PacketCreator.getMultiMegaphone(msg2, c.getChannel(), whisper));
                    break;
                default: // 2026-12-01 P1：5070/5073/5074 等未匹配号段——补广播，杜绝"吞道具零反应"
                    // 心形(5073)/骷髅高质地(5074)/廉价(5070) 属高级喇叭族，按超级喇叭 type3 全服广播。
                    // 包体与超级喇叭同形（msg + 可选 whisper byte），按 available 守卫读取避免错位。
                    String simpleMsg = p.available() > 0 ? p.readString() : "";
                    boolean simpleWhisper = p.available() > 0 && p.readByte() != 0; // readByte 返回 int，!=0 得 boolean
                    while (p.available() > 0) { p.readByte(); }
                    Server.getInstance().broadcastMessage(c.getWorld(),
                            PacketCreator.serverNotice(3, c.getChannel(), medal + player.getName() + " : " + simpleMsg, simpleWhisper));
                    log.info("[Megaphone] 号段补广播: chr={}, itemId={}, msg={}", player.getName(), itemId, simpleMsg);
                    break;
            }
            remove(c, position, itemId);
        } else if (itemType == 508) {   //风筝    // thanks tmskdl12 for graduation banner; thanks ratency for first pointing lack of Kite handling
            Kite kite = new Kite(player, p.readString(), itemId);

            if (!GameConstants.isFreeMarketRoom(player.getMapId())) {
                player.getMap().spawnKite(kite);
                remove(c, position, itemId);
            } else {
                c.sendPacket(PacketCreator.sendCannotSpawnKite());
            }
        } else if (itemType == 509) {   //离线消息道具
            String sendTo = p.readString();
            String msg = p.readString();
            try {
                noteService.sendNormal(msg, player.getName(), sendTo);
                remove(c, position, itemId);
                c.sendPacket(new SendNoteSuccessPacket());
            } catch (Exception e) {
                log.error("Error sending note", e);
            }
        } else if (itemType == 510) {//音乐盒
            player.getMap().broadcastMessage(PacketCreator.musicChange("Jukebox/Congratulation"));
            remove(c, position, itemId);
        } else if (itemType == 512) {//场景消息
            if (ii.getStateChangeItem(itemId) != 0) {
                for (Character mChar : player.getMap().getCharacters()) {
                    ii.getItemEffect(ii.getStateChangeItem(itemId)).applyTo(mChar);
                }
            }
            player.getMap().startMapEffect(ii.getMsg(itemId).replaceFirst("%s", player.getName()).replaceFirst("%s", p.readString()), itemId);
            remove(c, position, itemId);
        } else if (itemType == 517) {//宠物取名
            Pet pet = player.getPet(0);
            if (pet == null) {
                c.enableActions();
                return;
            }
            String newName = p.readString();
            pet.setName(newName);
            pet.saveToDb();

            Item item = player.getInventory(InventoryType.CASH).getItem(pet.getPosition());
            if (item != null) {
                player.forceUpdateItem(item);
            }

            player.getMap().broadcastMessage(player, PacketCreator.changePetName(player, newName, (byte)0), true);
            c.enableActions();
            remove(c, position, itemId);
        } else if (itemType == 520) {//钱袋子
            player.gainMeso(ii.getMeso(itemId), true, false, true);
            remove(c, position, itemId);
            c.enableActions();
        } else if (itemType == 523) {//猫头鹰商店搜索器
            int itemid = p.readInt();

            if (!GameConfig.getServerBoolean("use_enforce_item_suggestion")) {
                c.getWorldServer().addOwlItemSearch(itemid);
            }
            player.setOwlSearch(itemid);
            List<Pair<PlayerShopItem, AbstractMapObject>> hmsAvailable = c.getWorldServer().getAvailableItemBundles(itemid);
            if (!hmsAvailable.isEmpty()) {
                remove(c, position, itemId);
            }

            c.sendPacket(PacketCreator.owlOfMinerva(c, itemid, hmsAvailable));
            c.enableActions();

        } else if (itemType == 524) {//宠物食品
            boolean isUse = false;
            for (byte i = 0; i < 3; i++) {
                Pet pet = player.getPet(i);
                if (pet != null) {
                    Pair<Integer, Boolean> pair = pet.canConsume(itemId);
                    if (pair.getRight()) {
                        isUse = true;
                        pet.gainTamenessFullness(player, pair.getLeft(), 100, 1, true);
                        remove(c, position, itemId);
                        break;
                    }
                } else {
                    break;
                }
            }
            if (!isUse)
                player.dropMessage(1, I18nUtil.getMessage("UseCashItemHandler.handlePacket.message10")); //所有宠物都不匹配时弹出提示。
            c.enableActions();
        } else if (itemType == 528) {//臭屁和花香，改变周围角色表情
    //
            //以下修复不完美。
            if (itemId == 5281000) {//原理为在角色面前释放一个小型绿色雾气
                Rectangle bounds = new Rectangle((int) player.getPosition().getX(), (int) player.getPosition().getY(), 1, 1);
                StatEffect mse = new StatEffect();
                mse.setSourceId(2111003);
                Mist mist = new Mist(bounds, player, mse);
                player.getMap().spawnMist(mist, 10000, false, true,false);
    //                player.getMap().broadcastMessage(PacketCreator.getChatText(player.getId(), "Oh no, I farted!", false, 1));
                int emote = 8;   //设定表情为呕吐表情
                for (Character mChr : player.getMap().getCharacters()) {//循环当前地图的角色
                    if (mChr.isLoggedInWorld()) {
                        mChr.getMap().broadcastMessage(PacketCreator.facialExpression(mChr, emote));//向所有符合条件的角色发送更改表情的封包
                        mChr.changeFaceExpression(8);
                    }
                }
                } else {
                    notEnabled(player);
                }

        } else if (itemType == 529) {//家族表情留言板
            notEnabled(player);
        } else if (itemType == 530) {//变身石
            ii.getItemEffect(itemId).applyTo(player);
            remove(c, position, itemId);
        } else if (itemType == 533) {//特快使用券
            DueyProcessor.dueySendTalk(c, true);
        } else if (itemType == 537) {//黑板
            if (GameConstants.isFreeMarketRoom(player.getMapId())) {
                player.dropMessage(5, I18nUtil.getMessage("UseCashItemHandler.handlePacket.message6"));
                player.enableActions();
                return;
            }

            player.setChalkboard(p.readString());
            player.getMap().broadcastMessage(PacketCreator.useChalkboard(player, false));
            player.enableActions();
            //remove(c, position, itemId);  thanks Conrad for noticing chalkboards shouldn't be depleted upon use
        } else if (itemType == 539) {//情景喇叭
            List<String> strLines = new LinkedList<>();
            for (int i = 0; i < 4; i++) {
                strLines.add(p.readString());
            }

            final int world = c.getWorld();
            Server.getInstance().broadcastMessage(world, PacketCreator.getAvatarMega(player, medal, c.getChannel(), itemId, strLines, (p.readByte() != 0)));
            TimerManager.getInstance().schedule(() -> Server.getInstance().broadcastMessage(world, PacketCreator.byeAvatarMega()), SECONDS.toMillis(10));
            remove(c, position, itemId);
        } else if (itemType == 540) {//改名卡和换区卡
            p.readByte();
            p.readInt();
            if (itemId == ItemId.NAME_CHANGE) {//改名卡
                c.sendPacket(PacketCreator.showNameChangeCancel(player.cancelPendingNameChange()));
            } else if (itemId == ItemId.WORLD_TRANSFER) {//换区卡
                c.sendPacket(PacketCreator.showWorldTransferCancel(player.cancelPendingWorldTransfer()));
            }
            remove(c, position, itemId);
            c.enableActions();
        } else if (itemType == 545) { // MiuMiu's travel store  //包裹商人妙妙
            if (player.getShop() == null) {
                Shop shop = ShopFactory.getInstance().getShop(1338);
                if (shop != null) {
                    shop.sendShop(c);
                    remove(c, position, itemId);
                }
            } else {
                c.enableActions();
            }
        } else if (itemType == 550) { //Extend item expiration  //魔法沙漏 ，延长道具使用时长
            /*
            修复流程：
            1、读取传入的装备槽位
            2、判断是否现金装备，是否允许延长现金装备
            3、获取指定槽位的装备是否存在并判断是否为时限装备
            4、判断增加后时限是否超过指定天数
            5、修改有效时间
            6、移除魔法沙漏
             */
            boolean useCashEquip = false;       //是否允许对现金装备进行延期，需要客户端配合插件才能支持

            short itemSlot = p.readShort(); // 读取装备所在的槽位

            Item equip = player.getInventory(InventoryType.EQUIPPED).getItem(itemSlot);// 获取指定槽位的装备
            ItemInformationProvider.ItemCashInfo itemHourglass = ii.getItemCashInfo(itemId);        // 获取魔法沙漏的增加时间和天数上限

            if (itemSlot >= 0 || equip == null || equip.getExpiration() <= 0) { //判断是否为身上的装备以及装备是否存在时限
                player.dropMessage(1,I18nUtil.getMessage("UseCashItemHandler.handlePacket.message11"));
                c.enableActions();    //释放客户端锁，解除假死
                return;
            } else if (ii.isCash(equip.getItemId()) && !useCashEquip) { //判断是否为现金装备 以及 是否允许增加现金装备时限，需要客户端配合插件才能支持
                player.dropMessage(1,I18nUtil.getMessage("UseCashItemHandler.handlePacket.message12"));
                c.enableActions();    //释放客户端锁，解除假死
                return;
            } else if (itemHourglass == null) { //如果获取到的道具为空则表示不是xml文件里的魔法沙漏，如自定义添加的沙漏需要同步服务端xml
                notEnabled(player); // 如果不是预期的itemId，直接返回
                return;
            } else if (itemHourglass.addTime <= 0) {    //如果沙漏没有提供增加的时间则返回
                player.dropMessage(1,I18nUtil.getMessage("UseCashItemHandler.handlePacket.message13"));
                c.enableActions();    //释放客户端锁，解除假死
                return;
            }

            long addTime = itemHourglass.addTime * 1000;    //增加的毫秒数，wz的值为秒数，因此需要转为毫秒
            short addDay = (short) (itemHourglass.addTime / 60 / 60 / 24);         //增加的天数
            if (itemHourglass.maxDays > 0 && (equip.getExpiration() + addTime) > (System.currentTimeMillis() + (itemHourglass.maxDays * 24 * 60 * 60 * 1000L))) {  //如果天数大于0则计算两个时间戳的间隔时间增加后大于指定天数，则返回
                player.dropMessage(1,I18nUtil.getMessage("UseCashItemHandler.handlePacket.message14",itemHourglass.maxDays));
                c.enableActions();    //释放客户端锁，解除假死
                return;
            }
            equip.setExpiration(equip.getExpiration() + addTime); //给装备加上指定时间
            player.forceUpdateItem(equip);      //强制刷新装备状态属性
            remove(c, position, itemId); // 移除指定位置的物品

            player.dropMessage(5,I18nUtil.getMessage("UseCashItemHandler.handlePacket.message15",ii.getName(equip.getItemId()),addDay));
        } else if (itemType == 552) {
            InventoryType type = InventoryType.getByType((byte) p.readInt());
            short slot = (short) p.readInt();
            Item item = player.getInventory(type).getItem(slot);
            if (item == null || item.getQuantity() <= 0 || KarmaManipulator.hasKarmaFlag(item) || !ii.isKarmaAble(item.getItemId())) {
                c.enableActions();
                return;
            }

            KarmaManipulator.setKarmaFlag(item);
            player.forceUpdateItem(item);
            remove(c, position, itemId);
            c.enableActions();
        } else if (itemType == 552) { //DS EGG THING    //宿命剪刀
            c.enableActions();
        } else if (itemType == 590) { // 融合外观（Anvil）cash item 5900000
            handleAnvil(c, player, position, p);
        } else {
            log.warn("NEW CASH ITEM TYPE: {}, packet: {}", itemType, p);
            c.enableActions();
        }
        c.enableActions();
    }

    record VegaResult(InventoryTransfer payment, List<ModifyInventory> changes, ScrollResult effect) {}

    // 旧协议为 1、装备格、2、卷轴格，四个 int。先校验完整值，不能把扩容格截为 byte。
    static VegaResult applyVega(InPacket body, short cashSlot, int spellId, Inventory cash, Inventory equips,
                                Inventory use, ItemInformationProvider info, boolean gm) {
        if ((spellId != ItemId.VEGAS_SPELL_10 && spellId != ItemId.VEGAS_SPELL_60)
                || cashSlot <= 0 || cashSlot > cash.getSlotLimit() || body.available() != 4 * Integer.BYTES
                || body.readInt() != 1) return null;
        int equipIndex = body.readInt();
        if (body.readInt() != 2) return null;
        int scrollIndex = body.readInt();
        if (equipIndex <= 0 || equipIndex > equips.getSlotLimit()
                || scrollIndex <= 0 || scrollIndex > use.getSlotLimit()) return null;
        short equipSlot = (short) equipIndex;
        short scrollSlot = (short) scrollIndex;
        Item spell = cash.getItem(cashSlot);
        Item scroll = use.getItem(scrollSlot);
        if (!(equips.getItem(equipSlot) instanceof Equip target)
                || spell == null || spell.getItemId() != spellId || spell.getItemType() != 2
                || scroll == null || scroll.getItemType() != 2) return null;
        int id = scroll.getItemId();
        if (id / 10000 != 204 || HighVersionEnhanceItems.specialScroll(id)) return null;
        var stats = info.getEquipStats(id);
        int required = spellId == ItemId.VEGAS_SPELL_10 ? 10 : 60;
        if (stats == null || stats.getOrDefault("success", 0) != required) return null;
        var requirements = info.getScrollReqs(id);
        if (!requirements.isEmpty() && !requirements.contains(target.getItemId())) return null;
        InventoryTransfer payment = InventoryTransfer.remove(cash, spell, (short) 1);
        if (payment == null) return null;

        // 与普通砸卷保持同一锁顺序。现金格通过 tryLock 支付，三格全部通过才允许砸卷。
        List<ModifyInventory> changes = new ArrayList<>();
        equips.lockInventory();
        try {
            use.lockInventory();
            try {
                byte previous = target.getLevel();
                boolean paid = payment.apply(() -> {
                    long now = System.currentTimeMillis();
                    if (!ScrollHandler.original(cash, cashSlot, spell, now)
                            || !ScrollHandler.original(equips, equipSlot, target, now) || target.getQuantity() != 1
                            || !ScrollHandler.original(use, scrollSlot, scroll, now) || target.getUpgradeSlots() <= 0
                            || !ScrollHandler.applicable(id, target.getItemId(), target.getUpgradeSlots(), target.getFlag(), stats)
                            || (ItemConstants.isCleanSlate(id) && !info.canUseCleanSlate(target))) return false;
                    Item rolled = info.scrollEquipWithId(target, id, false, spellId, gm);
                    ScrollHandler.consume(use, scroll, changes);
                    changes.add(new ModifyInventory(3, target));
                    if (rolled == null && !ItemId.isWeddingRing(target.getItemId())) {
                        equips.removeItem(equipSlot);
                    } else {
                        changes.add(new ModifyInventory(0, target));
                    }
                    return true;
                });
                if (!paid) return null;
                ScrollResult effect = equips.getItem(equipSlot) != target ? ScrollResult.CURSE
                        : target.getLevel() > previous ? ScrollResult.SUCCESS : ScrollResult.FAIL;
                return new VegaResult(payment, changes, effect);
            } finally {
                use.unlockInventory();
            }
        } finally {
            equips.unlockInventory();
        }
    }

    /**
     * 融合外观：客户端发 USE_CASH_ITEM(0x4F) + short cashSlot + 5900000 + short skinPos + short basePos。
     * 左槽 skin（被牺牲）/右槽 base（保留），同为 Equip 且 itemId 不同 → base.anvilItemId = skin.itemId，
     * 消耗 anvil 道具 + skin 道具，刷新 base 外观。属性/真 itemId 不变。
     */
    private static void handleAnvil(Client c, org.gms.client.Character player, short cashSlot, InPacket p) {
        if (p.available() < 4) return;
        short skinPos = (short) p.readShort();
        short basePos = (short) p.readShort();
        org.gms.client.inventory.Inventory equip = player.getInventory(InventoryType.EQUIPPED);
        Item skin = equip.getItem(skinPos);
        Item base = equip.getItem(basePos);
        if (skin == null || base == null || !(skin instanceof Equip) || !(base instanceof Equip)) return;
        if (skin.getItemId() == base.getItemId()) return;
        ((Equip) base).setAnvilItemId(skin.getItemId());
        // 消耗皮肤道具（牺牲其外观）与 anvil cash 道具
        InventoryManipulator.removeFromSlot(c, InventoryType.EQUIPPED, skinPos, (short) 1, false);
        remove(c, cashSlot, 5900000);
        player.forceUpdateItem((Equip) base);
        player.equipChanged();
    }

    // 原槽、券种、两端点数均复核成功才扣一张券；不走同 ID 跨槽回退。
    static InventoryTransfer resetPoints(Client c, InPacket body, short slot, int itemId,
                                         Inventory cash, long now, IntFunction<Skill> skills) {
        if (itemId < ItemId.AP_RESET || itemId > 5050010 || body.available() != 2 * Integer.BYTES
                || slot <= 0 || slot > cash.getSlotLimit()) {
            return null;
        }
        int to = body.readInt();
        int from = body.readInt();
        if (from <= 0 || to <= 0 || from == to) {
            return null;
        }
        c.lockClient();
        try {
            Character player = c.getPlayer();
            Item scroll = cash.getItem(slot);
            if (player == null || !player.isAlive() || scroll == null || scroll.getItemId() != itemId
                    || scroll.getPosition() != slot || scroll.getItemType() != 2) {
                return null;
            }
            InventoryTransfer cost = InventoryTransfer.remove(cash, scroll, (short) 1);
            if (cost == null) {
                return null;
            }
            boolean applied = cost.apply(() -> {
                if (cash.getItem(slot) != scroll || scroll.getPosition() != slot
                        || (scroll.getExpiration() != -1 && scroll.getExpiration() <= now)) {
                    return false;
                }
                if (itemId == ItemId.AP_RESET || itemId == 5050010) {
                    return AssignAPProcessor.APResetAction(c, from, to);
                }
                return resetSkillPoint(c, player, itemId, from, to, skills);
            });
            if (applied && Job.isCannoneer(from / 10000)) player.refreshCannoneerPassives(from, to);
            return applied ? cost : null;
        } finally {
            c.unlockClient();
        }
    }

    static boolean supportsSkillReset(int itemId, Job job, int from, int to) {
        if (itemId < 5050001 || itemId > 5050009 || from == to || from <= 0 || to <= 0
                || !GameConstants.isInJobTree(from, job.getId()) || !GameConstants.isInJobTree(to, job.getId())
                || GameConstants.isHiddenSkills(from) || GameConstants.isHiddenSkills(to)
                || GameConstants.isPqSkill(from) || GameConstants.isPqSkill(to)
                || GameConstants.isGMSkills(from) || GameConstants.isGMSkills(to)
                || Skill.isVSkill(from) || Skill.isVSkill(to)) {
            return false;
        }
        int source = from / 10000;
        int target = to / 10000;
        if (Job.isMercedes(job.getId())
                && (!MercedesTraining.ordinary(from) || !MercedesTraining.ordinary(to))) return false;
        if (Job.isPathfinder(job.getId())
                && (!PathfinderTraining.ordinary(from) || !PathfinderTraining.ordinary(to))) return false;
        if (Job.isCannoneer(job.getId())
                && (!CannoneerTraining.ordinary(from) || !CannoneerTraining.ordinary(to))) return false;
        // 龙神卷覆盖相邻两个阶段，只能在各自阶段内部重置。
        if (job.getId() >= 2200 && job.getId() <= 2218) {
            return source == target && (source == 2200 || (source >= 2210 && source <= 2218))
                    && itemId == 5050005 + GameConstants.getSkillBook(source) / 2;
        }
        int rank = itemId - ItemId.AP_RESET;
        int fromRank = GameConstants.getJobBranch(Job.getById(source));
        int toRank = GameConstants.getJobBranch(Job.getById(target));
        return rank <= 4 && rank <= GameConstants.getJobBranch(job)
                && fromRank >= 1 && fromRank <= rank && (toRank == fromRank || toRank == rank);
    }

    private static boolean resetSkillPoint(Client c, Character player, int itemId, int from, int to,
                                           IntFunction<Skill> skills) {
        if (!supportsSkillReset(itemId, player.getJob(), from, to)) {
            return false;
        }
        Skill source = skills.apply(from);
        Skill target = skills.apply(to);
        if (source == null || target == null || !AssignSPProcessor.canSPAssign(c, from)
                || !AssignSPProcessor.canSPAssign(c, to)) {
            return false;
        }
        if (Job.isMercedes(player.getJob().getId())
                && !MercedesTraining.canSpend(from, to, player::learnedSkillRank)) return false;
        if (Job.isPathfinder(player.getJob().getId())
                && !PathfinderTraining.canSpend(from, to, player::learnedSkillRank)) return false;
        if (Job.isCannoneer(player.getJob().getId())
                && !CannoneerTraining.canSpend(from, to, player::learnedSkillRank)) return false;
        boolean night = org.gms.client.NightWalkerTraining.governs(from) || org.gms.client.NightWalkerTraining.governs(to);
        if (night && !org.gms.client.NightWalkerTraining.canSpend(player.getJob().getId(), from, to,
                player::learnedSkillRank)) return false;
        // 只转移实际学习的点数。getSkillLevel 会混入加成等级。
        SkillEntry spent = player.getSkills().get(source);
        SkillEntry dest = player.getSkills().getOrDefault(target, new SkillEntry((byte) 0, 0, -1));
        int max = target.getMaxLevel();
        // 与 JobSkillRules.learningLimit 一致，432 是二转，登录包的四转标记不限制学习。
        boolean fixedMastery = org.gms.client.NightWalkerTraining.fixedMastery(to);
        if (target.isFourthJob() && to / 10000 != 432 && !fixedMastery) {
            max = Math.min(max, dest.masterLevel);
        }
        if (night) max = org.gms.client.NightWalkerTraining.limit(to, max);
        if (spent == null || spent.skillLevel <= 0 || dest.skillLevel < 0 || dest.skillLevel >= max
                || dest.skillLevel == Byte.MAX_VALUE) {
            return false;
        }
        setResetSkill(player, skills, source, (byte) (spent.skillLevel - 1), spent.masterLevel, spent.expiration);
        setResetSkill(player, skills, target, (byte) (dest.skillLevel + 1),
                to / 10000 == 432 ? max : fixedMastery ? Math.max(dest.masterLevel, max) : dest.masterLevel, dest.expiration);
        if (spent.skillLevel == 1) {
            clearResetMacros(player, from);
        }
        return true;
    }

    private static void setResetSkill(Character player, IntFunction<Skill> skills, Skill skill, byte level,
                                      int mastery, long expiration) {
        player.changeSkillLevel(skill, level, mastery, expiration);
        // 与普通加点相同，战神挥击的二、三段不可独立分配。
        if (skill.getId() == Aran.FULL_SWING || skill.getId() == Aran.OVER_SWING) {
            boolean full = skill.getId() == Aran.FULL_SWING;
            Skill second = skills.apply(full ? Aran.HIDDEN_FULL_DOUBLE : Aran.HIDDEN_OVER_DOUBLE);
            Skill third = skills.apply(full ? Aran.HIDDEN_FULL_TRIPLE : Aran.HIDDEN_OVER_TRIPLE);
            if (second != null) player.changeSkillLevel(second, level, mastery, expiration);
            if (third != null) player.changeSkillLevel(third, level, mastery, expiration);
        }
    }

    private static void clearResetMacros(Character player, int from) {
        boolean updated = false;
        for (SkillMacro macro : player.getSkillMacros()) {
            if (macro == null || (macro.getSkill1() != from && macro.getSkill2() != from && macro.getSkill3() != from)) {
                continue;
            }
            if (macro.getSkill1() == from) macro.setSkill1(0);
            if (macro.getSkill2() == from) macro.setSkill2(0);
            if (macro.getSkill3() == from) macro.setSkill3(0);
            player.updateMacros(macro.getPosition(), macro);
            updated = true;
        }
        if (updated) {
            player.sendMacros();
        }
    }

    static boolean validCardJob(int job, int improveSp) {
        // 战士 hpGain、法师 mpGain 均为 11 项。其余职业未使用此参数，保留原协议。
        return switch (job) {
            case 0, 1 -> improveSp >= 0 && improveSp <= 10;
            case 2, 3, 4 -> true;
            default -> false;
        };
    }

    private static void useCharacterCard(InPacket p, Client c, Character player, short position, int itemId) {
        int status;
        if (itemId == SlotPurchaseService.SLOT_COUPON) {
            status = SlotPurchaseService.useCharacterCard(c, player, position, itemId, null);
        } else {
            if (p.available() < 30) return;
            String name = p.readString();
            if (p.available() < 28) return;
            int face = p.readInt();
            int hair = p.readInt();
            int hairColor = p.readInt();
            int skin = p.readInt();
            int gender = p.readInt();
            int job = p.readInt();
            int improveSp = p.readInt();
            if (ItemConstants.notValidHairColor(hairColor) || gender < 0 || gender > 1
                    || !validCardJob(job, improveSp) || hair < 0 || hair > Integer.MAX_VALUE - hairColor) {
                c.sendPacket(PacketCreator.sendMapleLifeError(2));
                return;
            }
            int style = hair + hairColor;
            status = SlotPurchaseService.useCharacterCard(c, player, position, itemId, () -> switch (job) {
                case 0 -> WarriorCreator.createCharacter(c, name, face, style, skin, gender, improveSp);
                case 1 -> MagicianCreator.createCharacter(c, name, face, style, skin, gender, improveSp);
                case 2 -> BowmanCreator.createCharacter(c, name, face, style, skin, gender, improveSp);
                case 3 -> ThiefCreator.createCharacter(c, name, face, style, skin, gender, improveSp);
                default -> PirateCreator.createCharacter(c, name, face, style, skin, gender, improveSp);
            });
        }
        if (!c.isSessionActive()) return;
        if (status == -3) {
            player.dropMessage(1, I18nUtil.getMessage("UseCashItemHandler.handlePacket.message7"));
        } else if (status == -1) {
            c.sendPacket(PacketCreator.sendMapleLifeNameError());
        } else if (status != 0) {
            c.sendPacket(PacketCreator.sendMapleLifeError(-status));
            player.dropMessage(1, I18nUtil.getMessage("SlotPurchase.retry"));
        } else if (itemId == SlotPurchaseService.SLOT_COUPON) {
            c.sendPacket(PacketCreator.showBoughtCharacterSlot(c.getCharacterSlots()));
        } else {
            c.sendPacket(PacketCreator.sendMapleLifeError(0));
            player.showHint(I18nUtil.getMessage("UseCashItemHandler.handlePacket.message8"));
        }
    }

    private static void remove(Client c, short position, int itemid) {
        Inventory cashInv = c.getPlayer().getInventory(InventoryType.CASH); // 获取玩家的现金库存
        cashInv.lockInventory(); // 锁定现金库存，防止并发修改
        try {
            Item it = cashInv.getItem(position); // 获取指定位置的物品
            if (it == null || it.getItemId() != itemid) { // 如果指定位置的物品为空或ID不匹配
                it = cashInv.findById(itemid); // 通过物品ID查找物品
                if (it != null) { // 如果找到物品
                    position = it.getPosition(); // 更新位置为找到物品的位置
                }
            }

            InventoryManipulator.removeFromSlot(c, InventoryType.CASH, position, (short) 1, true, false); // 从指定位置移除一个物品
        } finally {
            cashInv.unlockInventory(); // 解锁现金库存
        }
    }

    private static boolean getIncubatedItem(Client c, int id) {
        final int[] ids = {1012070, 1302049, 1302063, 1322027, 2000004, 2000005, 2020013, 2020015, 2040307, 2040509, 2040519, 2040521, 2040533, 2040715, 2040717, 2040810, 2040811, 2070005, 2070006, 4020009,};
        final int[] quantitys = {1, 1, 1, 1, 240, 200, 200, 200, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 3};
        int amount = 0;
        for (int i = 0; i < ids.length; i++) {
            if (i == id) {
                amount = quantitys[i];
            }
        }
        if (c.getPlayer().getInventory(InventoryType.getByType((byte) (id / 1000000))).isFull()) {
            return false;
        }
        InventoryManipulator.addById(c, id, (short) amount);
        return true;
    }

    private static void notEnabled(Character player) {
        player.dropMessage(1, I18nUtil.getMessage("UseCashItemHandler.handlePacket.message0"));
        player.enableActions();
    }
}
