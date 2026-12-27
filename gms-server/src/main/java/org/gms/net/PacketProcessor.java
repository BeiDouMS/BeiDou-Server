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
package org.gms.net;

import org.gms.constants.net.ServerConstants;
import org.gms.net.netty.LoginServer;
import org.gms.net.opcodes.Opcode;
import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.server.channel.handlers.*;
import org.gms.net.server.handlers.CustomPacketHandler;
import org.gms.net.server.handlers.KeepAliveHandler;
import org.gms.net.server.handlers.LoginRequiringNoOpHandler;
import org.gms.net.server.handlers.login.AcceptToSHandler;
import org.gms.net.server.handlers.login.AfterLoginHandler;
import org.gms.net.server.handlers.login.CharSelectedHandler;
import org.gms.net.server.handlers.login.CharSelectedWithPicHandler;
import org.gms.net.server.handlers.login.CharlistRequestHandler;
import org.gms.net.server.handlers.login.CheckCharNameHandler;
import org.gms.net.server.handlers.login.CreateCharHandler;
import org.gms.net.server.handlers.login.DeleteCharHandler;
import org.gms.net.server.handlers.login.GuestLoginHandler;
import org.gms.net.server.handlers.login.LoginPasswordHandler;
import org.gms.net.server.handlers.login.RegisterPicHandler;
import org.gms.net.server.handlers.login.RegisterPinHandler;
import org.gms.net.server.handlers.login.RelogRequestHandler;
import org.gms.net.server.handlers.login.ServerStatusRequestHandler;
import org.gms.net.server.handlers.login.ServerlistRequestHandler;
import org.gms.net.server.handlers.login.SetGenderHandler;
import org.gms.net.server.handlers.login.ViewAllCharHandler;
import org.gms.net.server.handlers.login.ViewAllCharRegisterPicHandler;
import org.gms.net.server.handlers.login.ViewAllCharSelectedHandler;
import org.gms.net.server.handlers.login.ViewAllCharSelectedWithPicHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;

public final class PacketProcessor {
    private static final Logger log = LoggerFactory.getLogger(PacketProcessor.class);
    private static final Map<String, PacketProcessor> instances = new LinkedHashMap<>();

    private static ChannelDependencies channelDeps;

    private PacketHandler[] handlers;

    private PacketProcessor() {
        int maxRecvOp = 0;
        for (RecvOpcode op : RecvOpcode.values()) {
            if (op.getValue() > maxRecvOp) {
                maxRecvOp = op.getValue();
            }
        }
        handlers = new PacketHandler[maxRecvOp + 1];
    }

    public static void registerGameHandlerDependencies(ChannelDependencies channelDependencies) {
        PacketProcessor.channelDeps = channelDependencies;
    }

    public static PacketProcessor getLoginServerProcessor() {
        return getProcessor(LoginServer.WORLD_ID, LoginServer.CHANNEL_ID);
    }

    public static PacketProcessor getChannelServerProcessor(int world, int channel) {
        if (channelDeps == null) {
            throw new IllegalStateException("Unable to get channel server processor - dependencies are not registered");
        }

        return getProcessor(world, channel);
    }

    public PacketHandler getHandler(short packetId) {
        if (packetId < 0 || packetId >= handlers.length) {
            return null;
        }
        PacketHandler handler = handlers[packetId];
        return handler;
    }

    public void registerHandler(Opcode code, PacketHandler handler) {
        try {
            handlers[code.getValue()] = handler;
        } catch (ArrayIndexOutOfBoundsException e) {
            log.error("Error registering handler {}", code.getName(), e);
        }
    }

    public synchronized static PacketProcessor getProcessor(int world, int channel) {
        final String processorId = world + " " + channel;
        PacketProcessor processor = instances.get(processorId);
        if (processor == null) {
            processor = new PacketProcessor();
            processor.reset(channel);
            instances.put(processorId, processor);
        }
        return processor;
    }

    public void reset(int channel) {
        handlers = new PacketHandler[handlers.length];

        switch (ServerConstants.VERSION) {
            case 83:
                registerCommonHandlers();

                if (channel < 0) {
                    registerLoginHandlers();
                } else {
                    registerChannelHandlers();
                }
                break;
            default:
                log.warn("找不到指定的版本注册 Opcode Handler");
                break;
        }
    }

    private void registerCommonHandlers() {
        registerHandler(RecvOpcode.PONG, new KeepAliveHandler());
        registerHandler(RecvOpcode.CUSTOM_PACKET, new CustomPacketHandler());
        // 192 原生战斗统计（B2）：独立 opcode 956，与 CUSTOM_PACKET 子类型通道解耦。
        registerHandler(RecvOpcode.BATTLE_STATS_REQUEST, new org.gms.net.server.handlers.BattleStatsHandler());
        registerHandler(RecvOpcode.CHAT_EMOTICON, new org.gms.net.server.handlers.ChatEmoticonHandler());
        registerHandler(RecvOpcode.DAILY_CHECKIN, new org.gms.net.server.handlers.DailyCheckinHandler());
        // 2026-11-23 192 原生 28 天每日礼物（slot2，独立 handler，不触碰签到链路）。
        registerHandler(RecvOpcode.DAILY_GIFT_ACTION, new org.gms.net.server.handlers.DailyGiftHandler());
        registerHandler(RecvOpcode.WEAPON_TINT_ACTION, new org.gms.net.server.handlers.WeaponTintHandler());
        // 2026-11-21 七彩棱镜中文包：与巴西服旧包并存，opcode 不同互不干扰。
        registerHandler(RecvOpcode.COLORING_PRISM_ACTION, new org.gms.net.server.handlers.ColoringPrismHandler());
        // 2026-11-21 192 魔女森林 / 突破石移植。
        registerHandler(RecvOpcode.WITCH_FOREST_ACTION, new org.gms.net.server.handlers.WitchForestHandler());
        registerHandler(RecvOpcode.BREAKTHROUGH_STONE_ACTION, new org.gms.net.server.handlers.BreakthroughStoneHandler());
        // 2026-11-21 强化族移植：无外部服务依赖（概率走 EnhanceConfig 静态配置），直接 new。
        registerHandler(RecvOpcode.ENHANCE_ACTION, new EnhanceHandler());
    }

    private void registerLoginHandlers() {
        registerHandler(RecvOpcode.ACCEPT_TOS, new AcceptToSHandler());
        registerHandler(RecvOpcode.AFTER_LOGIN, new AfterLoginHandler());
        registerHandler(RecvOpcode.SERVERLIST_REREQUEST, new ServerlistRequestHandler());
        registerHandler(RecvOpcode.CHARLIST_REQUEST, new CharlistRequestHandler());
        registerHandler(RecvOpcode.CHAR_SELECT, new CharSelectedHandler());
        registerHandler(RecvOpcode.LOGIN_PASSWORD, new LoginPasswordHandler());
        registerHandler(RecvOpcode.RELOG, new RelogRequestHandler());
        registerHandler(RecvOpcode.SERVERLIST_REQUEST, new ServerlistRequestHandler());
        registerHandler(RecvOpcode.SERVERSTATUS_REQUEST, new ServerStatusRequestHandler());
        registerHandler(RecvOpcode.CHECK_CHAR_NAME, new CheckCharNameHandler());
        registerHandler(RecvOpcode.CREATE_CHAR, new CreateCharHandler());
        registerHandler(RecvOpcode.DELETE_CHAR, new DeleteCharHandler());
        registerHandler(RecvOpcode.VIEW_ALL_CHAR, new ViewAllCharHandler());
        registerHandler(RecvOpcode.PICK_ALL_CHAR, new ViewAllCharSelectedHandler());
        registerHandler(RecvOpcode.REGISTER_PIN, new RegisterPinHandler());
        registerHandler(RecvOpcode.GUEST_LOGIN, new GuestLoginHandler());
        registerHandler(RecvOpcode.REGISTER_PIC, new RegisterPicHandler());
        registerHandler(RecvOpcode.CHAR_SELECT_WITH_PIC, new CharSelectedWithPicHandler());
        registerHandler(RecvOpcode.SET_GENDER, new SetGenderHandler());
        registerHandler(RecvOpcode.VIEW_ALL_WITH_PIC, new ViewAllCharSelectedWithPicHandler());
        registerHandler(RecvOpcode.VIEW_ALL_PIC_REGISTER, new ViewAllCharRegisterPicHandler());
    }

    private void registerChannelHandlers() {
        registerHandler(RecvOpcode.NAME_TRANSFER, new TransferNameHandler());
        registerHandler(RecvOpcode.CHECK_CHAR_NAME, new TransferNameResultHandler());
        registerHandler(RecvOpcode.WORLD_TRANSFER, new TransferWorldHandler());
        registerHandler(RecvOpcode.CHANGE_CHANNEL, new ChangeChannelHandler());
        registerHandler(RecvOpcode.STRANGE_DATA, LoginRequiringNoOpHandler.getInstance());
        registerHandler(RecvOpcode.GENERAL_CHAT, new GeneralChatHandler());
        registerHandler(RecvOpcode.WHISPER, new WhisperHandler());
        registerHandler(RecvOpcode.NPC_TALK, new NPCTalkHandler());
        registerHandler(RecvOpcode.NPC_TALK_MORE, new NPCMoreTalkHandler());
        registerHandler(RecvOpcode.QUEST_ACTION, new QuestActionHandler());
        registerHandler(RecvOpcode.GRENADE_EFFECT, new GrenadeEffectHandler());
        registerHandler(RecvOpcode.NPC_SHOP, new NPCShopHandler());
        registerHandler(RecvOpcode.ITEM_SORT, new InventoryMergeHandler());
        registerHandler(RecvOpcode.ITEM_MOVE, new ItemMoveHandler());
        registerHandler(RecvOpcode.MESO_DROP, new MesoDropHandler());
        registerHandler(RecvOpcode.PLAYER_LOGGEDIN, new PlayerLoggedinHandler(channelDeps.noteService()));
        registerHandler(RecvOpcode.CHANGE_MAP, new ChangeMapHandler());
        registerHandler(RecvOpcode.MOVE_LIFE, new MoveLifeHandler());
        registerHandler(RecvOpcode.CLOSE_RANGE_ATTACK, new CloseRangeDamageHandler());
        registerHandler(RecvOpcode.RANGED_ATTACK, new RangedAttackHandler());
        registerHandler(RecvOpcode.MAGIC_ATTACK, new MagicDamageHandler());
        registerHandler(RecvOpcode.TAKE_DAMAGE, new TakeDamageHandler());
        registerHandler(RecvOpcode.MOVE_PLAYER, new MovePlayerHandler());
        registerHandler(RecvOpcode.USE_CASH_ITEM, new UseCashItemHandler(channelDeps.noteService()));
        registerHandler(RecvOpcode.USE_ITEM, new UseItemHandler());
        registerHandler(RecvOpcode.USE_RETURN_SCROLL, new UseItemHandler());
        registerHandler(RecvOpcode.USE_UPGRADE_SCROLL, new ScrollHandler());
        registerHandler(RecvOpcode.USE_SUMMON_BAG, new UseSummonBagHandler());
        registerHandler(RecvOpcode.FACE_EXPRESSION, new FaceExpressionHandler());
        registerHandler(RecvOpcode.HEAL_OVER_TIME, new HealOvertimeHandler());
        registerHandler(RecvOpcode.ITEM_PICKUP, new ItemPickupHandler());
        registerHandler(RecvOpcode.CHAR_INFO_REQUEST, new CharInfoRequestHandler());
        registerHandler(RecvOpcode.SPECIAL_MOVE, new SpecialMoveHandler());
        registerHandler(RecvOpcode.USE_INNER_PORTAL, new InnerPortalHandler());
        registerHandler(RecvOpcode.CANCEL_BUFF, new CancelBuffHandler());
        registerHandler(RecvOpcode.CANCEL_ITEM_EFFECT, new CancelItemEffectHandler());
        registerHandler(RecvOpcode.PLAYER_INTERACTION, new PlayerInteractionHandler());
        registerHandler(RecvOpcode.RPS_ACTION, new RPSActionHandler());
        registerHandler(RecvOpcode.DISTRIBUTE_AP, new DistributeAPHandler());
        registerHandler(RecvOpcode.DISTRIBUTE_SP, new DistributeSPHandler());
        registerHandler(RecvOpcode.CHANGE_KEYMAP, new KeymapChangeHandler());
        registerHandler(RecvOpcode.CHANGE_MAP_SPECIAL, new ChangeMapSpecialHandler());
        registerHandler(RecvOpcode.STORAGE, new StorageHandler());
        registerHandler(RecvOpcode.GIVE_FAME, new GiveFameHandler());
        registerHandler(RecvOpcode.PARTY_OPERATION, new PartyOperationHandler());
        registerHandler(RecvOpcode.DENY_PARTY_REQUEST, new DenyPartyRequestHandler());
        registerHandler(RecvOpcode.MULTI_CHAT, new MultiChatHandler());
        registerHandler(RecvOpcode.USE_DOOR, new DoorHandler());
        registerHandler(RecvOpcode.ENTER_MTS, new EnterMTSHandler());
        registerHandler(RecvOpcode.ENTER_CASHSHOP, new EnterCashShopHandler());
        registerHandler(RecvOpcode.DAMAGE_SUMMON, new DamageSummonHandler());
        registerHandler(RecvOpcode.MOVE_SUMMON, new MoveSummonHandler());
        registerHandler(RecvOpcode.SUMMON_ATTACK, new SummonDamageHandler());
        registerHandler(RecvOpcode.BUDDYLIST_MODIFY, new BuddylistModifyHandler());
        registerHandler(RecvOpcode.USE_ITEMEFFECT, new UseItemEffectHandler());
        registerHandler(RecvOpcode.USE_CHAIR, new UseChairHandler());
        registerHandler(RecvOpcode.CANCEL_CHAIR, new CancelChairHandler());
        registerHandler(RecvOpcode.DAMAGE_REACTOR, new ReactorHitHandler());
        registerHandler(RecvOpcode.GUILD_OPERATION, new GuildOperationHandler());
        registerHandler(RecvOpcode.DENY_GUILD_REQUEST, new DenyGuildRequestHandler());
        registerHandler(RecvOpcode.BBS_OPERATION, new BBSOperationHandler());
        registerHandler(RecvOpcode.SKILL_EFFECT, new SkillEffectHandler());
        registerHandler(RecvOpcode.MESSENGER, new MessengerHandler());
        registerHandler(RecvOpcode.NPC_ACTION, new NPCAnimationHandler());
        registerHandler(RecvOpcode.CHECK_CASH, new TouchingCashShopHandler());
        registerHandler(RecvOpcode.CASHSHOP_OPERATION, new CashOperationHandler(channelDeps.noteService()));
        registerHandler(RecvOpcode.COUPON_CODE, new CouponCodeHandler());
        registerHandler(RecvOpcode.SPAWN_PET, new SpawnPetHandler());
        registerHandler(RecvOpcode.MOVE_PET, new MovePetHandler());
        registerHandler(RecvOpcode.PET_CHAT, new PetChatHandler());
        registerHandler(RecvOpcode.PET_COMMAND, new PetCommandHandler());
        registerHandler(RecvOpcode.PET_FOOD, new PetFoodHandler());
        registerHandler(RecvOpcode.PET_LOOT, new PetLootHandler());
        // 2026-12-08: 删除192拾取通道(PetLoot192Handler)，全链路归一到083 PET_LOOT。
        registerHandler(RecvOpcode.BAG_WINDOW, new BagWindowHandler()); // 2026-11-30 收纳背包
        registerHandler(RecvOpcode.AUTO_AGGRO, new AutoAggroHandler());
        registerHandler(RecvOpcode.MONSTER_BOMB, new MonsterBombHandler());
        registerHandler(RecvOpcode.CANCEL_DEBUFF, new CancelDebuffHandler());
        registerHandler(RecvOpcode.USE_SKILL_BOOK, new SkillBookHandler());
        registerHandler(RecvOpcode.SKILL_MACRO, new SkillMacroHandler());
        registerHandler(RecvOpcode.NOTE_ACTION, new NoteActionHandler(channelDeps.noteService()));
        registerHandler(RecvOpcode.CLOSE_CHALKBOARD, new CloseChalkboardHandler());
        registerHandler(RecvOpcode.USE_MOUNT_FOOD, new UseMountFoodHandler());
        registerHandler(RecvOpcode.MTS_OPERATION, new MTSHandler());
        registerHandler(RecvOpcode.RING_ACTION, new RingActionHandler(channelDeps.noteService()));
        registerHandler(RecvOpcode.SPOUSE_CHAT, new SpouseChatHandler());
        registerHandler(RecvOpcode.PET_AUTO_POT, new PetAutoPotHandler());
        registerHandler(RecvOpcode.PET_EXCLUDE_ITEMS, new PetExcludeItemsHandler());
        registerHandler(RecvOpcode.OWL_ACTION, new UseOwlOfMinervaHandler());
        registerHandler(RecvOpcode.OWL_WARP, new OwlWarpHandler());
        registerHandler(RecvOpcode.TOUCH_MONSTER_ATTACK, new TouchMonsterDamageHandler());
        registerHandler(RecvOpcode.TROCK_ADD_MAP, new TrockAddMapHandler());
        registerHandler(RecvOpcode.HIRED_MERCHANT_REQUEST, new HiredMerchantRequest());
        registerHandler(RecvOpcode.MOB_BANISH_PLAYER, new MobBanishPlayerHandler());
        registerHandler(RecvOpcode.MOB_DAMAGE_MOB, new MobDamageMobHandler());
        registerHandler(RecvOpcode.REPORT, new ReportHandler());
        registerHandler(RecvOpcode.MONSTER_BOOK_COVER, new MonsterBookCoverHandler());
        registerHandler(RecvOpcode.AUTO_DISTRIBUTE_AP, new AutoAssignHandler());
        registerHandler(RecvOpcode.MAKER_SKILL, new MakerSkillHandler());
        registerHandler(RecvOpcode.USE_TREASUER_CHEST, new UseTreasureChestHandler());
        registerHandler(RecvOpcode.OPEN_FAMILY_PEDIGREE, new OpenFamilyPedigreeHandler());
        registerHandler(RecvOpcode.OPEN_FAMILY, new OpenFamilyHandler());
        registerHandler(RecvOpcode.ADD_FAMILY, new FamilyAddHandler());
        registerHandler(RecvOpcode.SEPARATE_FAMILY_BY_SENIOR, new FamilySeparateHandler());
        registerHandler(RecvOpcode.SEPARATE_FAMILY_BY_JUNIOR, new FamilySeparateHandler());
        registerHandler(RecvOpcode.USE_FAMILY, new FamilyUseHandler());
        registerHandler(RecvOpcode.CHANGE_FAMILY_MESSAGE, new FamilyPreceptsHandler());
        registerHandler(RecvOpcode.FAMILY_SUMMON_RESPONSE, new FamilySummonResponseHandler());
        registerHandler(RecvOpcode.USE_HAMMER, new UseHammerHandler());
        registerHandler(RecvOpcode.SCRIPTED_ITEM, new ScriptedItemHandler());
        registerHandler(RecvOpcode.TOUCHING_REACTOR, new TouchReactorHandler());
        registerHandler(RecvOpcode.BEHOLDER, new BeholderHandler());
        registerHandler(RecvOpcode.ADMIN_COMMAND, new AdminCommandHandler());
        registerHandler(RecvOpcode.ADMIN_LOG, new AdminLogHandler());
        registerHandler(RecvOpcode.ALLIANCE_OPERATION, new AllianceOperationHandler());
        registerHandler(RecvOpcode.DENY_ALLIANCE_REQUEST, new DenyAllianceRequestHandler());
        registerHandler(RecvOpcode.USE_SOLOMON_ITEM, new UseSolomonHandler());
        registerHandler(RecvOpcode.USE_GACHA_EXP, new UseGachaExpHandler());
        registerHandler(RecvOpcode.NEW_YEAR_CARD_REQUEST, new NewYearCardHandler());
        registerHandler(RecvOpcode.CASHSHOP_SURPRISE, new CashShopSurpriseHandler());
        // 2026-11-21 窗口商城（S10 移植）：CP 0x3730，与 CashShopWindowPackets / SendOpcode.CASHSHOP_WINDOW_SYNC 配对。
        registerHandler(RecvOpcode.CASHSHOP_WINDOW_ACTION, new CashShopWindowHandler());
        // 2026-11-25 拍卖行（197 TMS280 移植）：CP 0x3751，与 AuctionService / SendOpcode.AUCTION_* 配对。
        registerHandler(RecvOpcode.AUCTION_ACTION, new org.gms.net.server.channel.handlers.AuctionHandler());
        // 2026-11-25 精灵/怪物收藏（197 TMS280 移植）：CP 0x3760，与 FamiliarService / SendOpcode.FAMILIAR_* 配对。
        registerHandler(RecvOpcode.FAMILIAR_ACTION, new org.gms.net.server.channel.handlers.FamiliarHandler());
        // 2026-12-01 金币市场（282 jar 业务引擎移植）：CP 0x3763，与 MesoMarketService / SendOpcode.MESO_MARKET_* 配对。
        registerHandler(RecvOpcode.MESO_MARKET_ACTION, new org.gms.net.server.channel.handlers.MesoMarketHandler());
        // 2026-11-25 V 矩阵核心（197 TMS280 移植）：CP 0x3770，与 VCoreService / SendOpcode.VCORE_* 配对。
        registerHandler(RecvOpcode.VCORE_ACTION, new org.gms.net.server.channel.handlers.VCoreHandler());
        registerHandler(RecvOpcode.RUNE_ACTION, new org.gms.net.server.channel.handlers.VCoreRuneHandler());
        // 2026-11-30 HEXA 矩阵（6 转，TMS 282.3 原生号）：CP 0x0490，与 HexaMatrixService / SendOpcode.HEXA_* 配对。
        // 上行 265 布局（type 0/1/2/3/5/7/8），下行 0x0271..0x0275 简化布局，见 HexaMatrixHandler 顶部注释。
        registerHandler(RecvOpcode.HEXA_ACTION, new org.gms.net.server.channel.handlers.HexaMatrixHandler());
        // 2026-11-25 神秘/奥术之力（197 TMS280 移植）：CP 0x3780，与 ArcaneForceService / SendOpcode.FORCE_INFO 配对。
        registerHandler(RecvOpcode.FORCE_ACTION, new org.gms.net.server.channel.handlers.ForceHandler());
        // 2026-11-25 公会技能（197 TMS280 移植）：CP 0x3790，与 GuildSkillService / SendOpcode.GUILD_SKILL_* 配对。
        registerHandler(RecvOpcode.GUILD_SKILL_ACTION, new org.gms.net.server.channel.handlers.GuildSkillHandler());
        // 2026-11-25 强化卷轴品质（197 TMS280 移植）：CP 0x3794，与 EnchantScrollEntry / SendOpcode.SCROLL_QUALITY_* 配对。
        registerHandler(RecvOpcode.SCROLL_QUALITY_ACTION, new ScrollQualityHandler());
        // 2026-11-26 装备继承（传承卷轴 2538000，方案A）：CP 0x3797，与 SendOpcode.INHERIT_RESULT(0x3798) 配对。
        // 197 依据：ItemScrollHandler.java:546-550 mode==2 / :579-597 inheritEquip / Equip.java:332-380 inherit。
        registerHandler(RecvOpcode.INHERIT_ACTION, new org.gms.net.server.channel.handlers.InheritHandler());
        // 2026-12-18 游戏助手排行/市场：CP 0x37A1/0x37A3，与 SendOpcode.GAME_RANK_*/MARKET_* 配对。
        registerHandler(RecvOpcode.GAME_RANK_ACTION, new org.gms.net.server.channel.handlers.GameHelperHandler(true));
        registerHandler(RecvOpcode.MARKET_SEARCH_ACTION, new org.gms.net.server.channel.handlers.GameHelperHandler(false));
        // 2026-12-20 游戏助手怪物金币掉落查询 0x37A5
        registerHandler(RecvOpcode.GAME_HELPER_DROP, new org.gms.net.server.channel.handlers.GameHelperDropHandler());
        // 2026-12-20 游戏助手公告查询 0x37A6
        registerHandler(RecvOpcode.GAME_NOTICE_ACTION, new org.gms.net.server.channel.handlers.GameNoticeHandler());
        // 2026-12-21 游戏助手任务详情 0x37A8
        registerHandler(RecvOpcode.ANDROID_STYLE, new AndroidStyleHandler());
        registerHandler(RecvOpcode.HUNT_ASSIST, new HuntAssistHandler());
        registerHandler(RecvOpcode.GAME_QUEST_INFO, new org.gms.net.server.channel.handlers.GameQuestInfoHandler());
        registerHandler(RecvOpcode.WEATHER_LIGHTNING_READY, new WeatherLightningReadyHandler());
        // 伤害皮肤选择（0x3746/0x3747）
        registerHandler(RecvOpcode.BEAUTY_ACTION, new org.gms.net.server.handlers.BeautyHandler());
        registerHandler(RecvOpcode.DAMAGE_SKIN_APPLY, new org.gms.net.server.handlers.DamageSkinApplyHandler());
        registerHandler(RecvOpcode.DAMAGE_SKIN_PURCHASE, new org.gms.net.server.handlers.DamageSkinPurchaseHandler());
        // 2026-12-24 元素属性伤害系统：0x374C 切弹 / 0x374F 附魔动作
        registerHandler(RecvOpcode.ELEMENT_SWITCH_REQ, new ElementalSwitchHandler(false));
        registerHandler(RecvOpcode.ELEMENT_ENCHANT_ACTION, new ElementalSwitchHandler(true));
        registerHandler(RecvOpcode.USE_ITEM_REWARD, new ItemRewardHandler());
        registerHandler(RecvOpcode.USE_REMOTE, new RemoteGachaponHandler());
        registerHandler(RecvOpcode.ACCEPT_FAMILY, new AcceptFamilyHandler());
        registerHandler(RecvOpcode.DUEY_ACTION, new DueyHandler());
        registerHandler(RecvOpcode.USE_DEATHITEM, new UseDeathItemHandler());
        registerHandler(RecvOpcode.PLAYER_MAP_TRANSFER, new PlayerMapTransitionHandler());
        registerHandler(RecvOpcode.USE_MAPLELIFE, new UseMapleLifeHandler());
        registerHandler(RecvOpcode.USE_CATCH_ITEM, new UseCatchItemHandler());
        registerHandler(RecvOpcode.FIELD_DAMAGE_MOB, new FieldDamageMobHandler());
        registerHandler(RecvOpcode.MOB_DAMAGE_MOB_FRIENDLY, new MobDamageMobFriendlyHandler());
        registerHandler(RecvOpcode.PARTY_SEARCH_REGISTER, new PartySearchRegisterHandler());
        registerHandler(RecvOpcode.PARTY_SEARCH_START, new PartySearchStartHandler());
        registerHandler(RecvOpcode.PARTY_SEARCH_UPDATE, new PartySearchUpdateHandler());
        registerHandler(RecvOpcode.ITEM_SORT2, new InventorySortHandler());
        registerHandler(RecvOpcode.LEFT_KNOCKBACK, new LeftKnockbackHandler());
        registerHandler(RecvOpcode.SNOWBALL, new SnowballHandler());
        registerHandler(RecvOpcode.COCONUT, new CoconutHandler());
        registerHandler(RecvOpcode.ARAN_COMBO_COUNTER, new AranComboHandler());
        registerHandler(RecvOpcode.CLICK_GUIDE, new ClickGuideHandler());
        registerHandler(RecvOpcode.FREDRICK_ACTION, new FredrickHandler(channelDeps.fredrickProcessor()));
        registerHandler(RecvOpcode.MONSTER_CARNIVAL, new MonsterCarnivalHandler());
        registerHandler(RecvOpcode.REMOTE_STORE, new RemoteStoreHandler());
        registerHandler(RecvOpcode.WEDDING_ACTION, new WeddingHandler());
        registerHandler(RecvOpcode.WEDDING_TALK, new WeddingTalkHandler());
        registerHandler(RecvOpcode.WEDDING_TALK_MORE, new WeddingTalkMoreHandler());
        registerHandler(RecvOpcode.WATER_OF_LIFE, new UseWaterOfLifeHandler());
        registerHandler(RecvOpcode.ADMIN_CHAT, new AdminChatHandler());
        registerHandler(RecvOpcode.MOVE_DRAGON, new MoveDragonHandler());
        registerHandler(RecvOpcode.OPEN_ITEMUI, new RaiseUIStateHandler());
        registerHandler(RecvOpcode.USE_ITEMUI, new RaiseIncExpHandler());
        registerHandler(RecvOpcode.CHANGE_QUICKSLOT, new QuickslotKeyMappedModifiedHandler());
        registerHandler(RecvOpcode.SET_HPMPALERT, new SetHpMpAlertHandler());
        registerHandler(RecvOpcode.WORLD_MAP_PLAYERS, new WorldMapPlayersHandler());
        registerHandler(RecvOpcode.WORLD_MAP_DROP_REQUEST, new WorldMapDropRequestHandler());
        registerHandler(RecvOpcode.WORLD_MAP_QUEST_MARKS_REQUEST, new WorldMapQuestMarksHandler());
        // 2026-11-18 套装展示文案按需请求（0x177）
        registerHandler(RecvOpcode.SET_ITEM_BONUS_REQUEST, new org.gms.net.server.channel.handlers.SetItemBonusRequestHandler());
    }
}
