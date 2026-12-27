/* 
 This file is part of the OdinMS Maple Story Server
 Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
 Matthias Butz <matze@odinms.de>
 Jan Christian Meyer <vimes@odinms.de>

 This program is free software: you can redistribute it and/or modify
 it under the terms of the GNU Affero General Public License as
 published by the Free Software Foundation version 3 as published by
 the Free Software Foundation. You may not use, modify or distribute
 this program under any otheer version of the GNU Affero General Public
 License.

 This program is distributed in the hope that it will be useful,
 but WITHOUT ANY WARRANTY; witout even the implied warranty of
 MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 GNU Affero General Public License for more details.


 You should have received a copy of the GNU Affero General Public License
 along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.gms.client;

import org.gms.service.VCoreSpecial;
import org.gms.service.VCoreRune;
import org.gms.server.mobvac.MobVacManager;
import lombok.Getter;
import lombok.Setter;
import org.gms.client.autoban.AutobanManager;
import org.gms.client.creator.CharacterFactoryRecipe;
import org.gms.client.inventory.*;
import org.gms.client.inventory.Equip.StatUpgrade;
import org.gms.server.artisan.ArtisanProgress;
import org.gms.net.server.channel.handlers.StarForceStatTable;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.client.keybind.KeyBinding;
import org.gms.client.keybind.QuickslotBinding;
import org.gms.client.processor.action.PetAutopotProcessor;
import org.gms.client.processor.npc.FredrickProcessor;
import org.gms.config.GameConfig;
import org.gms.constants.HexaMatrixConstants;
import org.gms.constants.game.DelayedQuestUpdate;
import org.gms.constants.game.ExpTable;
import org.gms.constants.game.GameConstants;
import org.gms.constants.id.ItemId;
import org.gms.constants.id.MapId;
import org.gms.constants.id.MobId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.constants.net.ServerConstants;
import org.gms.constants.skills.*;
import org.gms.constants.string.ExtendKey;
import org.gms.constants.string.ExtendType;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.*;
import org.gms.dao.mapper.CharacterSaveMapper;
import org.gms.exception.NotEnabledException;
import org.gms.manager.ServerManager;
import org.gms.model.pojo.NewYearCardRecord;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.PlayerBuffValueHolder;
import org.gms.net.server.PlayerCoolDownValueHolder;
import org.gms.net.server.Server;
import org.gms.net.server.channel.handlers.PetLootHandler;
import org.gms.net.server.channel.handlers.PetLootHandler.PickupResult;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.net.server.coordinator.world.InviteCoordinator;
import org.gms.net.server.guild.Alliance;
import org.gms.net.server.guild.Guild;
import org.gms.net.server.guild.GuildCharacter;
import org.gms.net.server.guild.GuildPackets;
import org.gms.net.server.services.task.world.CharacterSaveService;
import org.gms.net.server.services.type.WorldServices;
import org.gms.net.server.world.*;
import org.gms.scripting.AbstractPlayerInteraction;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.scripting.item.ItemScriptManager;
import org.gms.server.*;
import org.gms.server.setitem.SetBonus;
import org.gms.server.setitem.SetItemManager;
import org.gms.server.ExpLogger.ExpLogRecord;
import org.gms.server.ItemInformationProvider.ScriptedItem;
import org.gms.server.events.Events;
import org.gms.server.events.RescueGaga;
import org.gms.server.events.gm.Fitness;
import org.gms.server.events.gm.Ola;
import org.gms.server.life.*;
import org.gms.server.maps.*;
import org.gms.server.maps.MiniGame.MiniGameResult;
import org.gms.server.minigame.RockPaperScissor;
import org.gms.server.partyquest.AriantColiseum;
import org.gms.server.partyquest.MonsterCarnival;
import org.gms.server.partyquest.MonsterCarnivalParty;
import org.gms.server.partyquest.PartyQuest;
import org.gms.server.quest.Quest;
import org.gms.server.quest.medal.DynamicHairMedal;
import  org.gms.server.weather.WeatherLightning;
import org.gms.reincarnation.ReincarnationSkills;
import org.gms.service.*;
import org.gms.util.*;
import org.gms.util.packets.WeddingPackets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.lang.ref.WeakReference;
import java.sql.*;
import java.util.List;
import java.util.*;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.function.LongPredicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static java.util.concurrent.TimeUnit.*;

public class Character extends AbstractCharacterObject {
    @Getter
    private final transient ArtisanProgress artisan = new ArtisanProgress();
    private transient volatile ArtisanProgress.Bonus artisanBonus = ArtisanProgress.NONE;

    public void invalidateArtisanStats() {
        equipchanged = true;
    }
    private static final Logger log = LoggerFactory.getLogger(Character.class);
    public static final int DAMAGE_RANK_DOT_SKILL_ID = -1;

    @Getter
    @Setter
    private int world;
    @Getter
    @Setter
    private int id;
    @Getter
    @Setter
    private int accountId;
    @Getter
    @Setter
    private int level;
    @Getter
    @Setter
    private int rank;
    @Getter
    @Setter
    private int rankMove;
    @Getter
    @Setter
    private int jobRank;
    @Getter
    @Setter
    private int jobRankMove;
    @Setter
    @Getter
    private int gender;
    @Getter
    private int hair;
    @Setter
    @Getter
    private int face;
    @Setter
    @Getter
    private int fame;

    @Getter
    @Setter
    private int damageSkin;

    /** 玩家拥有的伤害皮肤（DB 权威，picker 用）。 */
    @Getter
    private final org.gms.client.DamageSkinInventory damageSkinInventory = new org.gms.client.DamageSkinInventory();

    @Getter
    @Setter
    private int questFame;
    @Getter
    @Setter
    private int initialSpawnPoint;
    @Setter
    private int mapId;
    @Getter
    private int currentPage;
    @Getter
    private int currentType = 0;
    @Getter
    private int currentTab = 1;
    @Setter
    @Getter
    private int itemEffect;
    @Setter
    @Getter
    private int guildId;
    @Setter
    @Getter
    private int guildRank;
    @Setter
    @Getter
    private int allianceRank;
    @Setter
    @Getter
    private int messengerPosition = 4;
    private int slots = 0;
    @Getter
    @Setter
    private int energyBar;
    private int gmLevel;
    @Getter
    private int ci = 0;
    @Getter
    private FamilyEntry familyEntry;
    @Setter
    @Getter
    private int familyId;
    @Setter
    private int bookCover;
    @Setter
    @Getter
    private int battleshipHp = 0;
    @Getter
    private long mesosTraded = 0;
    @Getter
    private int possibleReports = 10;
    @Getter
    @Setter
    private int ariantPoints;
    @Setter
    @Getter
    private int dojoPoints;
    @Getter
    @Setter
    private int vanquisherStage;
    @Setter
    @Getter
    private int dojoStage;
    @Getter
    private int dojoEnergy;
    @Getter
    @Setter
    private int vanquisherKills;
    private float expRate = 1;
    @Getter
    private float mesoRate = 1;
    @Getter
    private float dropRate = 1;
    private int expCoupon = 1, mesoCoupon = 1, dropCoupon = 1;
    @Getter
    @Setter
    private int omokwins;
    @Getter
    @Setter
    private int omokties;
    @Getter
    @Setter
    private int omoklosses;
    @Getter
    @Setter
    private int matchcardwins;
    @Getter
    @Setter
    private int matchcardties;
    @Getter
    @Setter
    private int matchcardlosses;
    @Getter
    @Setter
    private int owlSearch;
    @Setter
    @Getter
    private long lastfametime;
    @Setter
    @Getter
    private long lastUsedCashItem;
    private long lastExpression = 0;
    @Setter
    private long jailExpiration = -1;
    @Getter
    @Setter
    private long muteUntil = 0;   // D2：玩家禁言到期时间戳(ms)；0 = 未禁言

    // D2：玩家是否处于禁言期（原生 CHATLOG_ADD type:8 系统通道对应的禁言状态）。
    public boolean isMuted() {
        return System.currentTimeMillis() < muteUntil;
    }

    // 破功值（单段伤害上限）：角色属性，对齐参考端 BeiDou-Server 口径 ——
    // 创角默认 199999、上限 2.1e9、characters.limitBreak 持久化、变更即时 0x3730 下发。
    // 上线时 PlayerLoggedinHandler 下发；客户端取 min(配置 cap, 本值, 2^53)。
    // （历史注记：本包曾把它占位成 DamageLinesConfig.EXACT_INT_CAP 全局 cap，
    // 导致标题显示 2^53 巨值 —— 2026-11-05 按用户裁决 A 方案改回角色属性。）
    public static final long DEFAULT_LIMIT_BREAK = 199999L;
    public static final long MAX_LIMIT_BREAK = 2_100_000_000L;
    @Getter
    private long limitBreak = DEFAULT_LIMIT_BREAK;

    // 战斗属性 Profile 缓存（高版本伤害属性）：在套装/换装重算时刷新，伤害校验热点只读，避免每次攻击扫装备。
    private transient volatile org.gms.combat.stat.CombatStatProfile combatStatProfile = org.gms.combat.stat.CombatStatProfile.EMPTY;

    /** 供伤害校验热点读取；换装/套装重算时由 refreshCombatProfile 更新。 */
    public org.gms.combat.stat.CombatStatProfile getCombatStatProfile() {
        return combatStatProfile;
    }

    /** 重新聚合多来源战斗属性（当前仅套装来源有真实数据，其余 Provider 占位）。 */
    public void refreshCombatProfile() {
        try {
            this.combatStatProfile = org.gms.combat.provider.CombatProfileService.resolve(this);
        } catch (Throwable t) {
            // 启动早期/缓存未就绪时保持 EMPTY，绝不让属性刷新影响属性重算主流程
            this.combatStatProfile = org.gms.combat.stat.CombatStatProfile.EMPTY;
        }
    }

    private transient int localstr, localdex, localluk, localint_, localmagic, localwatk;
    private transient int flameAllStatPct;
    private transient OptionBonuses wornOptions = new OptionBonuses();
    private transient int equipmaxhp, equipmaxmp, equipstr, equipdex, equipluk, equipint_, equipmagic, equipwatk, localchairhp, localchairmp;
    private int localchairrate;
    @Getter
    private boolean hidden;
    private boolean equipchanged = true, berserk, hasMerchant, hasSandboxItem = false, whiteChat = false;
    @Setter
    private boolean canRecvPartySearchInvite = true;
    private boolean usedSafetyCharm = false;
    @Getter
    @Setter
    private int linkedLevel = 0;
    @Getter
    @Setter
    private String linkedName = null;
    @Getter
    @Setter
    private boolean finishedDojoTutorial;
    private final AtomicLong storageVersion = new AtomicLong();
    private long savedStorageVersion;
    @Getter
    @Setter
    private String name;
    private String chalktext;
    private String commandtext;
    @Setter
    private String dataString;
    @Getter
    @Setter
    private String search = null;
    private final AtomicBoolean mapTransitioning = new AtomicBoolean(true);  // player client is currently trying to change maps or log in the game map //玩家客户端当前正在尝试更改地图或登录游戏地图
    private final AtomicBoolean awayFromWorld = new AtomicBoolean(true);  // player is online, but on cash shop or mts
    private final AtomicLong exp = new AtomicLong();
    private final AtomicLong gachaExp = new AtomicLong();
    private final AtomicLong meso = new AtomicLong();
    private final AtomicInteger chair = new AtomicInteger(-1);
    @Getter
    private final transient WeatherLightning weatherLightning = new WeatherLightning();
    private long totalExpGained = 0;
    private long merchantmeso;
    @Getter
    @Setter
    private BuddyList buddylist;
    private EventInstanceManager eventInstance = null;
    @Setter
    @Getter
    private HiredMerchant hiredMerchant = null;
    @Getter
    @Setter
    private Client client;
    private GuildCharacter mgc = null;
    private PartyCharacter mpc = null;
    private Inventory[] inventory;
    @Setter
    @Getter
    private Job job = Job.BEGINNER;
    @Getter
    @Setter
    private Messenger messenger = null;
    @Getter
    @Setter
    private MiniGame miniGame;
    @Getter
    private RockPaperScissor rps;
    @Getter
    @Setter
    private Mount mapleMount;

    // ===== 2026-11-25 P0：机器人/心脏装备状态（197 逻辑参考；s9 无机器人实体系统） =====
    /** 当前穿戴的机器人道具 ID（0=未穿戴）。 */
    @Getter
    @Setter
    private int equippedAndroidItemId;
    /** 当前穿戴的心脏道具 ID（0=未穿戴）。s9 心脏槽位 -61/-161，197 是 -35（wire 不动）。 */
    @Getter
    @Setter
    private int equippedHeartItemId;

    private Party party;
    private final Pet[] pets = new Pet[3];
    @Getter
    @Setter
    private PlayerShop playerShop = null;
    @Getter
    @Setter
    private Shop shop = null;
    /**
     * NPC 商店回购列表（per-character、session-only，上限见 {@link #MAX_REPURCHASE_ITEMS}，2026-12-14 由原生 10 调为 50）。
     * 卖出时存入实际丢失 Item 的副本；BUY 分支 slot >= items.size() 时按
     * (slot - items.size()) 索引回购（197 MapleShop.java:53-56/121-150）。
     * login / logoff / 关店 / 切图 时清空（282 Char.java:292 session-only 语义）。
     */
    @Getter
    @Setter
    private List<RepurchaseItem> repurchaseItems = new ArrayList<>();
    /** 回购列表上限（2026-12-14 用户要求 10→50；原生为 10），超出时淘汰最早的一条 */
    public static final int MAX_REPURCHASE_ITEMS = 50;
    @Getter
    @Setter
    private SkinColor skinColor = SkinColor.NORMAL;
    @Getter
    @Setter
    private Storage storage = null;
    @Getter
    @Setter
    // 同一交易由两个频道会话和邀请计时器读写。房间内的状态变更仍走 Trade.roomLock。
    private volatile Trade trade = null;
    @Getter
    @Setter
    private MonsterBook monsterBook;
    @Getter
    @Setter
    private CashShop cashShop;
    private final Set<NewYearCardRecord> newyears = new LinkedHashSet<>();
    @Getter
    private final SavedLocation[] savedLocations;
    @Getter
    private final SkillMacro[] skillMacros = new SkillMacro[5];
    @Setter
    @Getter
    private List<Integer> lastmonthfameids;
    private final List<WeakReference<MapleMap>> lastVisitedMaps = new LinkedList<>();
    private WeakReference<MapleMap> ownedMap = new WeakReference<>(null);
    @Getter
    private final Map<Short, QuestStatus> quests;
    private final Set<Monster> controlled = new LinkedHashSet<>();
    private final Map<Integer, String> entered = new LinkedHashMap<>();
    private final Set<MapObject> visibleMapObjects = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<Skill, SkillEntry> skills = Collections.synchronizedMap(new LinkedHashMap<>());
    private final CharacterDataStore.SkillWrites skillWrites = new CharacterDataStore.SkillWrites();
    /** 2026-11-30 HEXA 矩阵（6 转）：核心技能/属性容器（仿 skills 容器 :419；状态经 HexaMatrixService 缓存 + HexaDAO 落库）。 */
    @Getter
    private final java.util.List<org.gms.client.inventory.HexaSkill> hexaSkills = new java.util.ArrayList<>();
    @Getter
    private final java.util.Map<Integer, org.gms.client.inventory.HexaStat> hexaStats = new java.util.LinkedHashMap<>();
    /** 2026-11-29 天赋系统：talentId → 当前等级（登录时由 CharacterService 加载）。 */
    private final Map<Integer, Integer> talentLevels = new LinkedHashMap<>();
    private final Map<Integer, Integer> activeCoupons = new LinkedHashMap<>();
    private final Map<Integer, Integer> activeCouponRates = new LinkedHashMap<>();
    private static final BuffStat[] CANNONEER_BLESSING_SLOTS = {
            BuffStat.ACC, BuffStat.AVOID
    };
    private final EnumMap<BuffStat, BuffStatValueHolder> effects = new EnumMap<>(BuffStat.class);
    private final Map<BuffStat, Byte> buffEffectsCount = new LinkedHashMap<>();
    private final Map<Disease, Long> diseaseExpires = new LinkedHashMap<>();
    private final Map<Integer, Map<BuffStat, BuffStatValueHolder>> buffEffects = new LinkedHashMap<>(); // non-overriding buffs thanks to Ronan
    private final Map<Integer, Long> buffExpires = new LinkedHashMap<>();
    @Getter
    private final Map<Integer, KeyBinding> keymap = new LinkedHashMap<>();
    private final Map<Integer, Summon> summons = new LinkedHashMap<>();
    private final Map<Integer, CooldownValueHolder> coolDowns = new LinkedHashMap<>();
    private final EnumMap<Disease, Pair<DiseaseValueHolder, MobSkill>> diseases = new EnumMap<>(Disease.class);
    @Getter
    @Setter
    private byte[] quickSlotLoaded;
    @Setter
    private QuickslotBinding quickSlotKeyMapped;
    private Door pdoor = null;
    private Map<Quest, Long> questExpirations = new LinkedHashMap<>();
    private ScheduledFuture<?> dragonBloodSchedule;
    private ScheduledFuture<?> hpDecreaseTask;
    private ScheduledFuture<?> beholderHealingSchedule, beholderBuffSchedule, berserkSchedule;
    private ScheduledFuture<?> skillCooldownTask = null;
    private ScheduledFuture<?> buffExpireTask = null;
    private ScheduledFuture<?> itemExpireTask = null;
    private ScheduledFuture<?> diseaseExpireTask = null;
    private ScheduledFuture<?> questExpireTask = null;
    private ScheduledFuture<?> recoveryTask = null;
    private ScheduledFuture<?> extraRecoveryTask = null;
    private ScheduledFuture<?> chairRecoveryTask = null;
    private ScheduledFuture<?> pendantOfSpirit = null; //1122017
    private ScheduledFuture<?> cpqSchedule = null;

    private ScheduledFuture<?> FamilyBuffTimer = null;
    private final Lock chrLock = new ReentrantLock(true);
    private final Lock evtLock = new ReentrantLock(true);
    private final Lock petLock = new ReentrantLock(true);
    private final AtomicBoolean petPickupBusy = new AtomicBoolean();
    private final Lock prtLock = new ReentrantLock();
    private final Lock cpnLock = new ReentrantLock();
    private final Map<Integer, Set<Integer>> excluded = new LinkedHashMap<>();
    @Getter
    private final Set<Integer> disabledPartySearchInvites = ConcurrentHashMap.newKeySet();
    private long portaldelay = 0;
    // 记录最近一次“瞬移类位移”发生时间（单调时钟纳秒，用于短时间内的距离检测防误判）
    // 存档持有角色锁直到数据库提交。位移校验只保护坐标、时限与剩余次数，避免阻塞频道处理。
    private final Object movementContextLock = new Object();
    private volatile long lastTeleportLikeMoveTime = 0;
    // 传送距离误判修正上下文：用于“传送前坐标 + 当前坐标”双坐标校验
    private static final long TELEPORT_DISTANCE_CONTEXT_EXPIRE_NS = MILLISECONDS.toNanos(1200L); // 保护窗口，过长会增加可利用面
    private static final byte TELEPORT_DISTANCE_CONTEXT_MAX_ATTACK_CHECKS = 2; // 最多保护 2 次攻击包
    private static final double TELEPORT_DISTANCE_CONTEXT_MIN_SHIFT_SQ = 1600.0; // 至少 40px 位移才建立上下文
    private Point teleportBeforePos = null; // 传送前服务端坐标（用于双坐标距离复核）
    private Point teleportAfterPos = null; // 传送后服务端坐标（用于确认确实发生了传送位移）
    private int teleportContextMapId = MapId.NONE; // 传送上下文所属地图，跨图后自动失效
    private long teleportContextExpireTime = 0L; // 传送上下文过期时间戳（单调时钟纳秒）
    private byte teleportContextRemainingChecks = 0; // 传送上下文剩余可用攻击校验次数
    // 宠物拾取传送补偿：内传送门后记录传送前玩家坐标，用于宠物旧位置物品捡取防误判
    private Point petLootTeleportBeforePos = null;
    private long petLootTeleportBeforePosTime = 0;
    private static final long PET_LOOT_TELEPORT_CONTEXT_EXPIRE_NS = MILLISECONDS.toNanos(1500L);
    // 普通移动距离误判修正上下文：只覆盖“移动包后紧跟攻击包”的极短时间窗
    private static final long MOVEMENT_DISTANCE_CONTEXT_EXPIRE_NS = MILLISECONDS.toNanos(350L);
    private static final byte MOVEMENT_DISTANCE_CONTEXT_MAX_ATTACK_CHECKS = 1;
    private static final double MOVEMENT_DISTANCE_CONTEXT_MIN_SHIFT_SQ = 400.0; // 至少 20px 位移才建立上下文
    private Point movementBeforePos = null;
    private Point movementAfterPos = null;
    private int movementContextMapId = MapId.NONE;
    private long movementContextExpireTime = 0L;
    private byte movementContextRemainingChecks = 0;
    @Getter
    @Setter
    private long lastCombo = 0;
    private short combocounter = 0;
    @Getter
    private final List<String> blockedPortals = new ArrayList<>();
    private final Map<Short, String> area_info = new LinkedHashMap<>();
    private final PotionJar potionJar = new PotionJar();

    public PotionJar getPotionJar() {
        return potionJar;
    }
    private AutobanManager autoBan;
    @Getter
    @Setter
    private boolean banned = false;
    private boolean blockCashShop = false;
    private boolean allowExpGain = true;
    private byte pendantExp = 0, doorSlot = -1;
    private final List<Integer> trockmaps = new ArrayList<>();
    private final List<Integer> viptrockmaps = new ArrayList<>();
    @Getter
    private Map<String, Events> events = new LinkedHashMap<>();
    @Setter
    @Getter
    private PartyQuest partyQuest = null;
    private final List<Pair<DelayedQuestUpdate, Object[]>> npcUpdateQuests = new LinkedList<>();
    @Setter
    @Getter
    private Dragon dragon = null;
    @Setter
    private Ring marriageRing;
    @Setter
    @Getter
    private int marriageItemId = -1;
    @Setter
    @Getter
    private int partnerId = -1;
    private final List<Ring> crushRings = new ArrayList<>();
    private final List<Ring> friendshipRings = new ArrayList<>();
    @Getter
    @Setter
    private volatile boolean loggedIn = false;
    private final CannoneerSlumber cannonSlumber = new CannoneerSlumber();

    public CannoneerSlumber cannonSlumber() {
        return cannonSlumber;
    }
    @Getter
    private boolean useCS;  //chaos scroll upon crafting item.
    private long npcCd;
    private int newWarpMap = -1;
    private boolean canWarpMap = true;  //only one "warp" must be used per call, and this will define the right one.
    private int canWarpCounter = 0;     //counts how many times "inner warps" have been called.
    private byte extraHpRec = 0, extraMpRec = 0;
    private short extraRecInterval;
    @Setter
    @Getter
    private int targetHpBarHash = 0;
    @Setter
    @Getter
    private long targetHpBarTime = 0;
    private long nextWarningTime = 0;
    private int banishMap = -1;
    private int banishSp = -1;
    private long banishTime = 0;
    @Setter
    private long lastExpGainTime;
    private boolean pendingNameChange; //only used to change name on logout, not to be relied upon elsewhere
    @Getter
    @Setter
    private long loginTime;
    @Setter
    @Getter
    private boolean chasing = false;

    private static final class DptPlayerStat {
        final int charId;
        String name;
        int jobId;
        long totalDamage = 0L;

        DptPlayerStat(int charId, String name, int jobId) {
            this.charId = charId;
            this.name = name;
            this.jobId = jobId;
        }
    }

    private static final class DptSkillStat {
        final int skillId;
        long totalDamage = 0L;
        long maxDamage = 0L;
        long minDamage = Long.MAX_VALUE;
        int count = 0;

        DptSkillStat(int skillId) {
            this.skillId = skillId;
        }
    }

    // 192 原生战斗统计（B2）运行时状态：与 dpt* 伤害榜字段完全隔离；按角色实例持有，不跨角色共享。
    // 全部统计字段仅服务端写，客户端只读（经 BATTLE_STATS_PARTY 下发）；口径为「实得」而非理论值。
    private boolean battleStatsActive = false;   // 当前角色统计是否开启
    private long battleStatsStartMs = 0L;        // 本次统计起始时间（ms），0 表示未开启
    private long battleStatsEndMs = 0L;          // 最近一次结束时间（ms），供时长计算
    private int battleStatsStartField = 0;       // 原生 m_nStartFieldID
    private int battleStatsEndField = 0;         // 原生 m_nEndFieldID
    private long battleStatsExp = 0L;            // 实得战斗经验（怪物击杀分配，personal+party）
    private long battleStatsMeso = 0L;           // 拾取金币增量（排除交易/任务）
    private long battleStatsKill = 0L;           // 服务端击杀结算记数
    private long battleStatsDamage = 0L;         // 本人累计伤害（复用 dptOnDamage 入口，见 dptOnDamage 内附加记录）
    // 192 原生全维度统计计数器（召唤伤/暴击/MISS/被击/仇恨；药水量按用户决议 UI 占位、显式预留）。
    private long battleStatsSummonDamage = 0L;   // 召唤伤累计（SummonDamageHandler 采点）
    private long battleStatsCritCount = 0L;      // 暴击次数（damage 行负号编码，AbstractDealDamageHandler:785/1133）
    private long battleStatsMissCount = 0L;      // MISS 次数（damage 行 =0）
    private long battleStatsHitTaken = 0L;       // 被击次数（TakeDamageHandler 采点）
    private long battleStatsAggroDamage = 0L;    // 仇恨累计（monster.aggroMonsterDamage，AbstractDealDamageHandler:393）

    private long dptStartMs = 0L;
    private long dptTotalDmg = 0L;
    private boolean dptActive = false;
    private final Map<Integer, DptPlayerStat> dptPlayerView = new LinkedHashMap<>();
    private final Map<Integer, DptSkillStat> dptSkillStats = new LinkedHashMap<>();

    private float mobExpRate = -1;

    @Getter
    private boolean familyBuff = false;
    private boolean familyParty = false;

    // 获取 FamilyExp 的值
    @Getter
    private float familyExp = 1;
    @Getter
    private float familyDrop = 1;
    /** 离线单测（无 Spring 或空上下文）时取 null，运行时由 Spring 上下文注入真实 bean。 */
    private static final org.springframework.context.ApplicationContext CTX = ServerManager.getApplicationContext();
    private static final CharacterService characterService = getBeanOrNull(CharacterService.class);
    private static final NameChangeService nameChangeService = getBeanOrNull(NameChangeService.class);
    private static final WorldTransferService worldTransferService = getBeanOrNull(WorldTransferService.class);
    private static final AccountService accountService = getBeanOrNull(AccountService.class);
    private static final HpMpAlertService hpMpAlertService = getBeanOrNull(HpMpAlertService.class);
    private static final InventoryService inventoryService = getBeanOrNull(InventoryService.class);

    private static <T> T getBeanOrNull(Class<T> type) {
        if (CTX == null) {
            return null;
        }
        try {
            return CTX.getBean(type);
        } catch (org.springframework.beans.factory.NoSuchBeanDefinitionException e) {
            return null;
        }
    }

    /** 各技能原始时间戳，仅被 >= MIN_INTERVAL 的正常包更新，暴发包透明通过 */
    private final ConcurrentHashMap<Integer, Long> normalAttackTimes = new ConcurrentHashMap<>();

    /**
     * 获取指定技能距上次攻击的间隔毫秒数，并更新最后攻击时间。
     * 间隔 < MIN_INTERVAL 时不更新时间戳，视为网络抖动透明跳过。
     * 首次调用或时钟回退时返回 Long.MAX_VALUE，本次不参与间隔判定。
     */
    public long getAttackInterval(int skillId, long now) {
        AtomicLong intervalRef = new AtomicLong(Long.MAX_VALUE);
        normalAttackTimes.compute(skillId, (ignored, prevTime) -> {
            long prev = prevTime != null ? prevTime : 0L;
            if (prev > 0L && now > prev) {
                intervalRef.set(now - prev);
            }
            long interval = intervalRef.get();
            if (interval != Long.MAX_VALUE && interval < MIN_INTERVAL) {
                return prev;
            }
            return Math.max(prev, now);
        });
        return intervalRef.get();
    }


    private Character() {
        super.setListener(new CharacterListener(this));
        useCS = false;
        setStance(0);
        inventory = new Inventory[InventoryType.values().length];
        savedLocations = new SavedLocation[SavedLocationType.values().length];

        for (InventoryType type : InventoryType.values()) {
            short b = 24;  // 上限×2：esp. USE/SETUP/ETC 升到 192（byte 会溢出成 -64）
            if (type == InventoryType.CASH) {
                b = 96;
            }
            inventory[type.ordinal()] = new Inventory(this, type, b);
        }
        inventory[InventoryType.CANHOLD.ordinal()] = new InventoryProof(this);

        for (int i = 0; i < SavedLocationType.values().length; i++) {
            savedLocations[i] = null;
        }
        quests = new LinkedHashMap<>();
        setPosition(new Point(0, 0));
    }

    public Job getJobStyle(byte opt) {
        return Job.getJobStyleInternal(this.getJob().getId(), opt);
    }

    public void setHair(int hair) {
        int oldHair = this.hair;
        this.hair = hair;
        DynamicHairMedal.onHairChanged(this, oldHair, hair);
    }

    public Job getJobStyle() {
        return getJobStyle((byte) ((this.getStr() > this.getDex()) ? 0x80 : 0x40));
    }

    public static Character getDefault(Client c) {
        Character ret = new Character();
        ret.client = c;
        ret.setGMLevel(0);
        ret.hp = 50;
        ret.setMaxHp(50);
        ret.mp = 5;
        ret.setMaxMp(5);
        ret.attrStr = 12;
        ret.attrDex = 5;
        ret.attrInt = 4;
        ret.attrLuk = 4;
        ret.map = null;
        ret.job = Job.BEGINNER;
        ret.level = 1;
        ret.accountId = c.getAccID();
        ret.buddylist = new BuddyList(20);
        ret.mapleMount = null;
        ret.getInventory(InventoryType.EQUIP).setSlotLimit(24);
        ret.getInventory(InventoryType.USE).setSlotLimit(24);
        ret.getInventory(InventoryType.SETUP).setSlotLimit(24);
        ret.getInventory(InventoryType.ETC).setSlotLimit(24);

        // Select a keybinding method
        boolean useCustomKeySet = GameConfig.getServerBoolean("use_custom_keyset");
        int[] selectedKey = GameConstants.getCustomKey(useCustomKeySet);
        int[] selectedType = GameConstants.getCustomType(useCustomKeySet);
        int[] selectedAction = GameConstants.getCustomAction(useCustomKeySet);

        for (int i = 0; i < selectedKey.length; i++) {
            ret.keymap.put(selectedKey[i], new KeyBinding(selectedType[i], selectedAction[i]));
        }

        //to fix the map 0 lol
        for (int i = 0; i < 5; i++) {
            ret.trockmaps.add(MapId.NONE);
        }
        for (int i = 0; i < 10; i++) {
            ret.viptrockmaps.add(MapId.NONE);
        }

        return ret;
    }

    public boolean isLoggedInWorld() {
        return this.isLoggedIn() && !this.isAwayFromWorld();
    }

    public boolean isAwayFromWorld() {
        return awayFromWorld.get();
    }

    public void setEnteredChannelWorld() {
        awayFromWorld.set(false);
        client.getChannelServer().removePlayerAway(id);

        if (canRecvPartySearchInvite) {
            this.getWorldServer().getPartySearchCoordinator().attachPlayer(this);
        }
    }

    public void setAwayFromChannelWorld() {
        setAwayFromChannelWorld(false);
    }

    public void setDisconnectedFromChannelWorld() {
        setAwayFromChannelWorld(true);
    }

    private void setAwayFromChannelWorld(boolean disconnect) {
        awayFromWorld.set(true);

        if (!disconnect) {
            client.getChannelServer().insertPlayerAway(id);
        } else {
            client.getChannelServer().removePlayerAway(id);
        }
    }

    public void updatePartySearchAvailability(boolean pSearchAvailable) {
        if (pSearchAvailable) {
            if (canRecvPartySearchInvite && getParty() == null) {
                this.getWorldServer().getPartySearchCoordinator().attachPlayer(this);
            }
        } else {
            if (canRecvPartySearchInvite) {
                this.getWorldServer().getPartySearchCoordinator().detachPlayer(this);
            }
        }
    }

    public boolean toggleRecvPartySearchInvite() {
        canRecvPartySearchInvite = !canRecvPartySearchInvite;

        if (canRecvPartySearchInvite) {
            updatePartySearchAvailability(getParty() == null);
        } else {
            this.getWorldServer().getPartySearchCoordinator().detachPlayer(this);
        }

        return canRecvPartySearchInvite;
    }

    public boolean isRecvPartySearchInviteEnabled() {
        return canRecvPartySearchInvite;
    }

    public void setSessionTransitionState() {
        client.setCharacterOnSessionTransitionState(this.getId());
        // 2026-11-29：把 GM 隐身意图随 session transition 存起来，换频道重连后
        // PlayerLoggedinHandler 据此恢复，避免 use_auto_hide_gm 覆盖玩家主动 !unhide。
        Server.getInstance().setGmHiddenOnTransition(this.getId(), this.hidden);
    }

    public void setCS(boolean cs) {
        useCS = cs;
    }

    public long getNpcCooldown() {
        return npcCd;
    }

    public void setNpcCooldown(long d) {
        npcCd = d;
    }

    public void addCooldown(int skillId, long startTime, long length) {
        final long original = length;
        length = org.gms.service.VCoreRune.limitCooldown(this, skillId, length);
        effLock.lock();
        chrLock.lock();
        try {
            this.coolDowns.put(skillId, new CooldownValueHolder(skillId, startTime, length));
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
        // The attack handler may already have echoed the unmodified template cooldown.
        if (length != original) {
            sendPacket(PacketCreator.skillCooldown(skillId, (int) ((length + 999L) / 1000L)));
        }
    }

    /** Compare with the snapshot used by the V core, under the same locks as addCooldown. */
    public boolean reduceVCoreCooldown(int id, long expectedStart, long expectedLength, long now, long reducedLength) {
        if (reducedLength < 0 || reducedLength >= expectedLength || now < expectedStart) return false;
        effLock.lock();
        chrLock.lock();
        try {
            CooldownValueHolder current = coolDowns.get(id);
            if (current == null || current.startTime != expectedStart || current.length != expectedLength
                    || now - expectedStart >= expectedLength) return false;
            if (reducedLength >= expectedLength - (now - expectedStart)) return false;
            if (reducedLength == 0) coolDowns.remove(id);
            else coolDowns.put(id, new CooldownValueHolder(id, now, reducedLength));
            return true;
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public Ring getRingById(int id) {
        Optional<Ring> ringOptional = getCrushRings().stream().filter(ring -> ring.getRingId() == id).findFirst();
        if (ringOptional.isPresent()) {
            return ringOptional.get();
        }
        ringOptional = getFriendshipRings().stream().filter(ring -> ring.getRingId() == id).findFirst();
        if (ringOptional.isPresent()) {
            return ringOptional.get();
        }
        if (marriageRing != null && marriageRing.getRingId() == id) {
            return marriageRing;
        }
        return null;
    }

    public int getRelationshipId() {
        return getWorldServer().getRelationshipId(id);
    }

    public boolean isMarried() {
        return marriageRing != null && partnerId > 0;
    }

    public boolean hasJustMarried() {
        EventInstanceManager eim = getEventInstance();
        if (eim != null) {
            String prop = eim.getProperty("groomId");

            if (prop != null) {
                return (Integer.parseInt(prop) == id || eim.getIntProperty("brideId") == id) &&
                        (mapId == MapId.CHAPEL_WEDDING_ALTAR || mapId == MapId.CATHEDRAL_WEDDING_ALTAR);
            }
        }

        return false;
    }

    public int addDojoPointsByMap(int mapId) {
        int pts = 0;
        if (dojoPoints < 17000) {
            pts = 1 + ((mapId - 1) / 100 % 100) / 6;
            if (!MapId.isPartyDojo(this.getMapId())) {
                pts++;
            }
            this.dojoPoints += pts;
        }
        return pts;
    }

    public void addMesosTraded(long gain) {
        this.mesosTraded += gain;
    }

    public void addPet(Pet pet) {
        petLock.lock();
        try {
            for (int i = 0; i < 3; i++) {
                if (pets[i] == null) {
                    pets[i] = pet;
                    return;
                }
            }
        } finally {
            petLock.unlock();
        }
    }

    public void addSummon(int id, Summon summon) {
        summons.put(id, summon);

        if (summon.isPuppet()) {
            map.addPlayerPuppet(this);
        }
    }

    public void addVisibleMapObject(MapObject mo) {
        visibleMapObjects.add(mo);
    }

    public void ban(String reason) {
        accountService.ban(this, reason);
    }

    public static boolean ban(String id, String reason, boolean accountId) {
        try {
            accountService.ban(id, reason, accountId);
            return true;
        } catch (Exception ex) {
            log.error(I18nUtil.getLogMessage("Character.ban.error1"), id, ex);
        }
        return false;
    }

    public int calculateMaxBaseDamage(int watk, WeaponType weapon) {
        int mainstat, secondarystat;
        if (getJob().isA(Job.THIEF) && weapon == WeaponType.DAGGER_OTHER) {
            weapon = WeaponType.DAGGER_THIEVES;
        }

        if (weapon == WeaponType.BOW || weapon == WeaponType.ANCIENT_BOW || weapon == WeaponType.DUAL_BOWGUN
                || weapon == WeaponType.CROSSBOW || weapon == WeaponType.GUN) {
            mainstat = localdex;
            secondarystat = localstr;
        } else if (weapon == WeaponType.CLAW || weapon == WeaponType.DAGGER_THIEVES) {
            mainstat = localluk;
            secondarystat = localdex + localstr;
        } else {
            mainstat = localstr;
            secondarystat = localdex;
        }
        return (int) Math.ceil(((weapon.getMaxDamageMultiplier() * mainstat + secondarystat) / 100.0) * watk);
    }

    public int calculateMaxBaseDamage(int watk) {
        int maxbasedamage;
        Item weapon_item = getInventory(InventoryType.EQUIPPED).getItem((short) -11);
        if (weapon_item != null) {
            maxbasedamage = calculateMaxBaseDamage(watk, ItemInformationProvider.getInstance().getWeaponType(weapon_item.getItemId()));
        } else {
            if (job.isA(Job.PIRATE) || job.isA(Job.THUNDERBREAKER1)) {
                double weapMulti = 3;
                if (job != Job.CANNONEER1 && job.getId() % 100 != 0) {
                    weapMulti = 4.2;
                }

                int attack = (int) Math.min(Math.floor((2D * getLevel() + 31) / 3), 31);
                maxbasedamage = (int) Math.ceil((localstr * weapMulti + localdex) * attack / 100.0);
            } else {
                maxbasedamage = 1;
            }
        }
        return maxbasedamage;
    }

    public int calculateMaxBaseMagicDamage(int matk) {
        int maxbasedamage = matk;
        int totalint = getTotalInt();

        if (totalint > 2000) {
            maxbasedamage -= 2000;
            maxbasedamage += (int) ((0.09033024267 * totalint) + 3823.8038);
        } else {
            maxbasedamage -= totalint;

            if (totalint > 1700) {
                maxbasedamage += (int) (0.1996049769 * Math.pow(totalint, 1.300631341));
            } else {
                maxbasedamage += (int) (0.1996049769 * Math.pow(totalint, 1.290631341));
            }
        }

        return (maxbasedamage * 107) / 100;
    }

    public void setCombo(short count) {
        if (count < combocounter) {
            cancelEffectFromBuffStat(BuffStat.ARAN_COMBO);
        }
        combocounter = (short) Math.min(30000, count);
        if (count > 0) {
            sendPacket(PacketCreator.showCombo(combocounter));
        }
    }

    public short getCombo() {
        return combocounter;
    }

    public boolean cannotEnterCashShop() {
        return blockCashShop;
    }

    public void toggleBlockCashShop() {
        blockCashShop = !blockCashShop;
    }

    public void toggleExpGain() {
        allowExpGain = !allowExpGain;
    }

    public void newClient(Client c) {
        this.loggedIn = true;
        // 原生回购 session-only：登录时清空上一会话可能残留的回购列表（282 Char.java:292）
        clearRepurchaseItems();
        c.setAccountName(this.client.getAccountName());//No null's for accountName
        this.setClient(c);
        this.map = c.getChannelServer().getMapFactory().getMap(getMapId());
        Portal portal = map.findClosestPlayerSpawnpoint(getPosition());
        if (portal == null) {
            portal = map.getPortal(0);
        }
        this.setPosition(portal.getPosition());
        this.initialSpawnPoint = portal.getId();
    }

    public String getMedalText() {
        String medal = "";
        final Item medalItem = getInventory(InventoryType.EQUIPPED).getItem((short) -49);
        if (medalItem != null) {
            medal = "<" + ItemInformationProvider.getInstance().getName(medalItem.getItemId()) + "> ";
        }
        return medal;
    }

    public void hide(boolean hide, boolean login) {
        if (isGM() && hide != this.hidden) {
            if (!hide) {
                getMap().beginPetReveal(this);
                this.hidden = false;
                sendPacket(PacketCreator.getGMEffect(0x10, (byte) 0));
                List<BuffStat> dsstat = Collections.singletonList(BuffStat.DARKSIGHT);
                getMap().broadcastGMMessage(this, PacketCreator.cancelForeignBuff(id, dsstat), false);
                getMap().broadcastSpawnPlayerMapObjectMessage(this, this, false);

                for (Summon ms : this.getSummonsValues()) {
                    getMap().broadcastNONGMMessage(this, PacketCreator.spawnSummon(ms, false), false);
                }

                for (MapObject mo : this.getMap().getMonsters()) {
                    Monster m = (Monster) mo;
                    m.aggroUpdateController();
                }
            } else {
                this.hidden = true;
                sendPacket(PacketCreator.getGMEffect(0x10, (byte) 1));
                if (!login) {
                    getMap().broadcastNONGMMessage(this, PacketCreator.removePlayerFromMap(getId()), false);
                }
                List<Pair<BuffStat, Integer>> ldsstat = Collections.singletonList(new Pair<BuffStat, Integer>(BuffStat.DARKSIGHT, 0));
                getMap().broadcastGMMessage(this, PacketCreator.giveForeignBuff(id, ldsstat), false);
                this.releaseControlledMonsters();
            }
            enableActions();
        }
    }

    public void hide(boolean hide) {
        hide(hide, false);
    }

    public void toggleHide(boolean login) {
        hide(!hidden, login);
    }

    public void cancelMagicDoor() {
        List<BuffStatValueHolder> mbsvhList = getAllStatups();
        for (BuffStatValueHolder mbsvh : mbsvhList) {
            if (mbsvh.effect.isMagicDoor()) {
                cancelEffect(mbsvh.effect, false, mbsvh.startTime);
                break;
            }
        }
    }

    private void cancelPlayerBuffs(List<BuffStat> buffstats) {
        if (client.getChannelServer().getPlayerStorage().getCharacterById(getId()) != null) {
            updateLocalStats();
            sendPacket(PacketCreator.cancelBuff(buffstats));
            if (!buffstats.isEmpty()) {
                getMap().broadcastMessage(this, PacketCreator.cancelForeignBuff(getId(), buffstats), false);
            }
        }
    }

    public static boolean canCreateChar(String name) {
        String lname = name.toLowerCase();
        for (String nameTest : ServerConstants.BLOCKED_NAMES) {
            if (lname.contains(nameTest)) {
                return false;
            }
        }
        return !existName(name) && Pattern.compile("[a-zA-Z0-9\u4e00-\u9fa5]{2,12}").matcher(name).matches(); // 加入对中文编码的检测
    }

    public static boolean existName(String name) {
        try {
            if (characterService.findByName(name) != null) {
                return true;
            }
            if (!nameChangeService.getAllNameChanges().isEmpty()) {
                return true;
            }
        } catch (Exception e) {
            log.error(I18nUtil.getLogMessage("Character.ban.error2"), e);
        }
        return false;
    }

    public boolean canDoor() {
        Door door = getPlayerDoor();
        return door == null || (door.isActive() && door.getElapsedDeployTime() > 5000);
    }

    public void setHasSandboxItem() {
        hasSandboxItem = true;
    }

    public void removeSandboxItems() {  // sandbox idea thanks to Morty
        if (!hasSandboxItem) {
            return;
        }

        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        for (InventoryType invType : InventoryType.values()) {
            Inventory inv = this.getInventory(invType);

            inv.lockInventory();
            try {
                for (Item item : new ArrayList<>(inv.list())) {
                    if (InventoryManipulator.isSandboxItem(item)) {
                        InventoryManipulator.removeFromSlot(client, invType, item.getPosition(), item.getQuantity(), false);
                        dropMessage(5, "[" + ii.getName(item.getItemId()) + "] " + I18nUtil.getMessage("Character.removeSandboxItems.message1"));
                    }
                }
            } finally {
                inv.unlockInventory();
            }
        }

        hasSandboxItem = false;
    }

    public void changeCI(int type) {
        this.ci = type;
    }

    /** 四转可见普通技能沿用本端模板上限。登录阶段仅修正快照，进图后才单发技能变动。 */
    public synchronized void refreshCannoneerSkills(boolean announce) {
        if (!Job.isCannoneer(job.getId())) return;
        if (learnedSkillRank(CannoneerTraining.COMPANION) == 0) {
            Skill companion = SkillFactory.getSkill(CannoneerTraining.COMPANION);
            if (companion != null && companion.getMaxLevel() == 1) {
                putAdvancementSkill(companion, (byte) 1, -1, announce);
            }
        }
        if (job != Job.CANNONEER4) return;
        for (int id : CannoneerTraining.FOURTH) {
            Skill template = SkillFactory.getSkill(id);
            if (template == null || template.getMaxLevel() <= 0) continue;
            int rank = learnedSkillRank(id);
            if (getMasterLevel(template) >= template.getMaxLevel()) continue;
            putAdvancementSkill(template, (byte) rank, getSkillExpiration(template), announce);
        }
        for (int id : CannoneerTraining.ACTIVE) {
            if (level < CannoneerTraining.unlockLevel(id) || learnedSkillRank(id) > 0) continue;
            Skill template = SkillFactory.getSkill(id);
            if (template != null && template.getMaxLevel() == 1) {
                putAdvancementSkill(template, (byte) 1, -1, announce);
            }
        }
    }

    public synchronized int cannoneerHyperPoints() {
        return job == Job.CANNONEER4 ? CannoneerTraining.remaining(level, this::learnedSkillRank) : 0;
    }

    public synchronized boolean canLearnCannoneerHyper(int id) {
        if (job != Job.CANNONEER4 || !CannoneerTraining.canChoose(id, level, this::learnedSkillRank)) return false;
        Skill template = SkillFactory.getSkill(id);
        return template != null && template.getMaxLevel() == 1;
    }

    public synchronized boolean learnCannoneerHyper(int id) {
        if (!canLearnCannoneerHyper(id)) return false;
        changeSkillLevel(SkillFactory.getSkill(id), (byte) 1, 1, -1);
        return true;
    }

    public synchronized void refreshMercedesSkills(boolean announce) {
        if (job != Job.MERCEDES4) return;
        for (int id : MercedesTraining.FOURTH) {
            Skill template = SkillFactory.getSkill(id);
            if (template == null || template.getMaxLevel() <= getMasterLevel(template)) continue;
            putAdvancementSkill(template, (byte) learnedSkillRank(id), getSkillExpiration(template), announce);
        }
        grantFixedArcherSkill(MercedesTraining.FIXED, announce);
        for (int id : MercedesTraining.ACTIVE) {
            if (level >= MercedesTraining.unlockLevel(id)) grantFixedArcherSkill(id, announce);
        }
    }

    public synchronized void refreshPathfinderSkills(boolean announce) {
        if (!Job.isPathfinder(job.getId())) return;
        for (int id : PathfinderTraining.FIXED) {
            if (id / 10000 <= job.getId()) grantFixedArcherSkill(id, announce);
        }
        if (job != Job.PATHFINDER4) return;
        for (int id : PathfinderTraining.FOURTH) {
            Skill template = SkillFactory.getSkill(id);
            if (template == null || template.getMaxLevel() <= getMasterLevel(template)) continue;
            putAdvancementSkill(template, (byte) learnedSkillRank(id), getSkillExpiration(template), announce);
        }
        for (int id : PathfinderTraining.ACTIVE) {
            if (level >= PathfinderTraining.unlockLevel(id)) grantFixedArcherSkill(id, announce);
        }
    }

    private void grantFixedArcherSkill(int id, boolean announce) {
        if (learnedSkillRank(id) > 0) return;
        Skill template = SkillFactory.getSkill(id);
        if (template != null && template.getMaxLevel() == 1) {
            putAdvancementSkill(template, (byte) 1, -1, announce);
        }
    }

    private void putAdvancementSkill(Skill template, byte rank, long expires, boolean announce) {
        if (announce) {
            changeSkillLevel(template, rank, template.getMaxLevel(), expires);
        } else {
            synchronized (skills) {
                detailCheckpoint.invalidateSkills();
                skills.keySet().removeIf(old -> old != template && old.getId() == template.getId());
                skills.put(template, new SkillEntry(rank, template.getMaxLevel(), expires));
            }
        }
    }

    public void setMasteries(int jobId) {
        if (Job.isMercedes(jobId)) {
            refreshMercedesSkills(true);
            return;
        }
        if (Job.isPathfinder(jobId)) {
            refreshPathfinderSkills(true);
            return;
        }
        if (Job.isCannoneer(jobId)) {
            refreshCannoneerSkills(true);
            return;
        }
        int[] skills = new int[]{0, 0, 0, 0};
        if (jobId == 112) {
            skills[0] = Hero.ACHILLES;
            skills[1] = Hero.MONSTER_MAGNET;
            skills[2] = Hero.BRANDISH;
        } else if (jobId == 122) {
            skills[0] = Paladin.ACHILLES;
            skills[1] = Paladin.MONSTER_MAGNET;
            skills[2] = Paladin.BLAST;
        } else if (jobId == 132) {
            skills[0] = DarkKnight.BEHOLDER;
            skills[1] = DarkKnight.ACHILLES;
            skills[2] = DarkKnight.MONSTER_MAGNET;
        } else if (jobId == 212) {
            skills[0] = FPArchMage.BIG_BANG;
            skills[1] = FPArchMage.MANA_REFLECTION;
            skills[2] = FPArchMage.PARALYZE;
        } else if (jobId == 222) {
            skills[0] = ILArchMage.BIG_BANG;
            skills[1] = ILArchMage.MANA_REFLECTION;
            skills[2] = ILArchMage.CHAIN_LIGHTNING;
        } else if (jobId == 232) {
            skills[0] = Bishop.BIG_BANG;
            skills[1] = Bishop.MANA_REFLECTION;
            skills[2] = Bishop.HOLY_SHIELD;
        } else if (jobId == 312) {
            skills[0] = Bowmaster.BOW_EXPERT;
            skills[1] = Bowmaster.HAMSTRING;
            skills[2] = Bowmaster.SHARP_EYES;
        } else if (jobId == 322) {
            skills[0] = Marksman.MARKSMAN_BOOST;
            skills[1] = Marksman.BLIND;
            skills[2] = Marksman.SHARP_EYES;
        } else if (jobId == 412) {
            skills[0] = NightLord.SHADOW_STARS;
            skills[1] = NightLord.SHADOW_SHIFTER;
            skills[2] = NightLord.VENOMOUS_STAR;
        } else if (jobId == 422) {
            skills[0] = Shadower.SHADOW_SHIFTER;
            skills[1] = Shadower.VENOMOUS_STAB;
            skills[2] = Shadower.BOOMERANG_STEP;
        } else if (jobId == 512) {
            skills[0] = Buccaneer.BARRAGE;
            skills[1] = Buccaneer.ENERGY_ORB;
            skills[2] = Buccaneer.SPEED_INFUSION;
            skills[3] = Buccaneer.DRAGON_STRIKE;
        } else if (jobId == 522) {
            skills[0] = Corsair.ELEMENTAL_BOOST;
            skills[1] = Corsair.BULLSEYE;
            skills[2] = Corsair.WRATH_OF_THE_OCTOPI;
            skills[3] = Corsair.RAPID_FIRE;
        } else if (jobId == 2112) {
            skills[0] = Aran.OVER_SWING;
            skills[1] = Aran.HIGH_MASTERY;
            skills[2] = Aran.FREEZE_STANDING;
        } else if (jobId == 2217) {
            skills[0] = Evan.MAPLE_WARRIOR;
            skills[1] = Evan.ILLUSION;
        } else if (jobId == 2218) {
            skills[0] = Evan.BLESSING_OF_THE_ONYX;
            skills[1] = Evan.BLAZE;
        }
        for (Integer skillId : skills) {
            if (skillId != 0) {
                Skill skill = SkillFactory.getSkill(skillId);
                if (skill == null) continue;
                final int skilllevel = getSkillLevel(skill);
                if (skilllevel > 0) {
                    continue;
                }

                changeSkillLevel(skill, (byte) 0, 10, -1);
            }
        }
    }

    private void broadcastChangeJob() {
        for (Character chr : map.getAllPlayers()) {
            Client chrC = chr.getClient();

            if (chrC != null) {     // propagate new job 3rd-person effects (FJ, Aran 1st strike, etc)
                this.sendDestroyData(chrC);
                this.sendSpawnData(chrC);
            }
        }

        // need to delay to ensure clientside has finished reloading character data     //需要延迟以确保客户端已完成重新加载角色数据
        TimerManager.getInstance().schedule(() -> {
            Character thisChr = Character.this;
            MapleMap map = thisChr.getMap();

            if (map != null) {
                map.broadcastMessage(thisChr, PacketCreator.showForeignEffect(thisChr.getId(), 8), false);
            }
        }, 777);
    }

    /** 0 表示当前角色不走这条路线，避免把 501 按尾号当成三转。 */
    public int nextCannoneerJob() {
        if (isCannoneerBeginner()) return Job.CANNONEER1.getId();
        return switch (job) {
            case CANNONEER1 -> Job.CANNONEER2.getId();
            case CANNONEER2 -> Job.CANNONEER3.getId();
            case CANNONEER3 -> Job.CANNONEER4.getId();
            default -> 0;
        };
    }

    public int nextCannoneerLevel() {
        return nextCannoneerJob() == 0 ? 0 : GameConstants.getJobMaxLevel(job);
    }

    public int nextMercedesJob() {
        return switch (job) {
            case WIND_ARCHER_BEGINNER -> Job.MERCEDES1.getId();
            case MERCEDES1 -> Job.MERCEDES2.getId();
            case MERCEDES2 -> Job.MERCEDES3.getId();
            case MERCEDES3 -> Job.MERCEDES4.getId();
            default -> 0;
        };
    }

    public int nextMercedesLevel() {
        return nextMercedesJob() == 0 ? 0 : GameConstants.getJobMaxLevel(job);
    }

    public synchronized boolean advanceMercedes(int target) {
        if (target <= 0 || target != nextMercedesJob() || level < nextMercedesLevel()
                || client == null || client.getPlayer() != this) return false;
        if (target == Job.MERCEDES1.getId()) {
            return advanceWithEquipment(target, MercedesTraining.BOWGUN, MercedesTraining.MAGIC_ARROW);
        }
        return applyJobChange(Job.getById(target), null);
    }

    public int nextPathfinderJob() {
        if (isPathfinderBeginner()) return Job.PATHFINDER1.getId();
        return switch (job) {
            case PATHFINDER1 -> Job.PATHFINDER2.getId();
            case PATHFINDER2 -> Job.PATHFINDER3.getId();
            case PATHFINDER3 -> Job.PATHFINDER4.getId();
            default -> 0;
        };
    }

    public int nextPathfinderLevel() {
        return nextPathfinderJob() == 0 ? 0 : GameConstants.getJobMaxLevel(job);
    }

    public synchronized boolean advancePathfinder(int target) {
        if (target <= 0 || target != nextPathfinderJob() || level < nextPathfinderLevel()
                || client == null || client.getPlayer() != this) return false;
        if (target == Job.PATHFINDER1.getId()) {
            return advanceWithEquipment(target, PathfinderTraining.BOW, PathfinderTraining.RELIC);
        }
        return applyJobChange(Job.getById(target), null);
    }

    /** 快速转职、凯琳和任务 2570 共用。确认重验原阶段，背包放不下时不改职业。 */
    public synchronized boolean advanceCannoneer(int target) {
        if (target <= 0 || target != nextCannoneerJob() || level < nextCannoneerLevel()) return false;
        int gift = target == 501 ? 1532000 : target == 530 ? 1352920 : 0;
        if (gift == 0) return applyJobChange(Job.getById(target), null);
        return advanceWithEquipment(target, gift);
    }

    // 一次预留所有新装备，并在同一批背包编辑成功后才对外报告转职。
    private boolean advanceWithEquipment(int target, int... gifts) {
        if (client == null || client.getPlayer() != this) return false;
        var items = ItemInformationProvider.getInstance();
        List<Item> equipment = new ArrayList<>(gifts.length);
        for (int gift : gifts) {
            if (!items.itemExists(gift)) return false;
            Item equip = items.getEquipById(gift);
            if (equip == null) return false;
            equipment.add(equip);
        }
        var bag = getInventory(InventoryType.EQUIP);
        InventoryTransfer award;
        bag.lockInventory();
        try {
            var plan = DropCapacity.plan(client, equipment);
            if (plan == null || plan.size() != equipment.size()
                    || plan.stream().anyMatch(part -> part.inventory() != bag)) return false;
            award = InventoryTransfer.receive(plan);
        } finally {
            bag.unlockInventory();
        }
        if (award == null || !applyJobChange(Job.getById(target), award)) return false;
        award.notifyPlayer(this);
        for (int gift : gifts) sendPacket(PacketCreator.getShowItemGain(gift, (short) 1));
        return true;
    }

    public synchronized void changeJob(Job newJob) {
        if (newJob == null) return;
        // 普通导师不得把双弩精灵变成其他弓手，也不能将其他新手改成 2002 再领首转装备。
        if (!isGM() && (newJob == Job.WIND_ARCHER_BEGINNER || Job.isMercedes(newJob.getId())
                || job == Job.WIND_ARCHER_BEGINNER || Job.isMercedes(job.getId()))) {
            advanceMercedes(newJob.getId());
            return;
        }
        if (!isGM() && Job.isPathfinder(newJob.getId())) {
            advancePathfinder(newJob.getId());
            return;
        }
        // 防止普通冒险家导师把带出生标记的新手转入 300，或把 330 转入其他弓手分支。
        if (!isGM() && nextPathfinderJob() != 0) return;
        if (!isGM() && Job.isCannoneer(newJob.getId())) {
            advanceCannoneer(newJob.getId());
            return;
        }
        applyJobChange(newJob, null);
    }

    private boolean applyJobChange(Job newJob, InventoryTransfer award) {
        boolean searchable = canRecvPartySearchInvite && getParty() == null;
        if (searchable) updatePartySearchAvailability(false);
        try {
            // 背包再次确认原格和数量后才切换职业。放入同一临界区，不在锁里发包。
            if (award == null) {
                job = newJob;
            } else if (!award.apply(() -> {
                int next = Job.isMercedes(newJob.getId()) ? nextMercedesJob()
                        : Job.isPathfinder(newJob.getId()) ? nextPathfinderJob() : nextCannoneerJob();
                if (client == null || client.getPlayer() != this || next != newJob.getId()) return false;
                job = newJob;
                return true;
            })) {
                return false;
            }
        } finally {
            if (searchable) updatePartySearchAvailability(true);
        }

        int spGain = 1;
        if (GameConstants.hasSPTable(newJob)) {
            spGain += 2;
        } else {
            if (newJob.getId() % 10 == 2) {
                spGain += 2;
            }

            if (GameConfig.getServerBoolean("use_enforce_job_sp_range")) {
                spGain = getChangedJobSp(newJob);
            }
        }

        if (spGain > 0) {
            gainSp(spGain, GameConstants.getSkillBook(newJob.getId()), true);
        }

        // thanks xinyifly for finding out missing AP awards (AP Reset can be used as a compass)
        if (newJob != Job.CANNONEER1 && newJob != Job.PATHFINDER1 && newJob.getId() % 100 >= 1) {
            if (this.isCygnus()) {
                gainAp(7, true);
            } else {
                if (GameConfig.getServerBoolean("use_starting_ap_4") || newJob.getId() % 10 >= 1) {
                    gainAp(5, true);
                }
            }
        } else {    // thanks Periwinks for noticing an AP shortage from lower levels
            if (GameConfig.getServerBoolean("use_starting_ap_4") && newJob.getId() % 1000 >= 1) {
                gainAp(4, true);
            }
        }

        if (!isGM()) {
            for (byte i = 1; i < 5; i++) {
                gainSlots(i, 4, true);
            }
        }

        int addhp = 0, addmp = 0;
        int job_ = job.getId() % 1000; // lame temp "fix"
        if (job_ == 100) {                      // 1st warrior
            addhp += Randomizer.rand(200, 250);
        } else if (job_ == 200) {               // 1st mage
            addmp += Randomizer.rand(100, 150);
        } else if (job == Job.CANNONEER1 || job == Job.PATHFINDER1 || job_ % 100 == 0) { // 1st others
            addhp += Randomizer.rand(100, 150);
            addmp += Randomizer.rand(25, 50);
        } else if (job_ > 0 && job_ < 200) {    // 2nd~4th warrior
            addhp += Randomizer.rand(300, 350);
        } else if (job_ < 300) {                // 2nd~4th mage
            addmp += Randomizer.rand(450, 500);
        } else {                  // 2nd~4th others
            addhp += Randomizer.rand(300, 350);
            addmp += Randomizer.rand(150, 200);
        }
        
        /*
        //aran perks?
        int newJobId = newJob.getId();
        if(newJobId == 2100) {          // become aran1
            addhp += 275;
            addmp += 15;
        } else if(newJobId == 2110) {   // become aran2
            addmp += 275;
        } else if(newJobId == 2111) {   // become aran3
            addhp += 275;
            addmp += 275;
        }
        */

        effLock.lock();
        statWlock.lock();
        try {
            addMaxMPMaxHP(addhp, addmp, true);
            recalcLocalStats();

            List<Pair<Stat, Integer>> statup = new ArrayList<>(7);
            statup.add(new Pair<>(Stat.HP, hp));
            statup.add(new Pair<>(Stat.MP, mp));
            statup.add(new Pair<>(Stat.MAXHP, clientMaxHp));
            statup.add(new Pair<>(Stat.MAXMP, clientMaxMp));
            statup.add(new Pair<>(Stat.AVAILABLEAP, remainingAp));
            statup.add(new Pair<>(Stat.AVAILABLESP, remainingSp[GameConstants.getSkillBook(job.getId())]));
            statup.add(new Pair<>(Stat.JOB, job.getId()));
            sendPacket(PacketCreator.updatePlayerStats(statup, true, this));
        } finally {
            statWlock.unlock();
            effLock.unlock();
        }

        setMPC(new PartyCharacter(this));
        silentPartyUpdate();

        if (dragon != null) {
            getMap().broadcastMessage(PacketCreator.removeDragon(dragon.getObjectId()));
            dragon = null;
        }

        if (this.guildId > 0) {
            getGuild().broadcast(PacketCreator.jobMessage(0, job.getId(), name), this.getId());
        }
        Family family = getFamily();
        if (family != null) {
            family.broadcast(PacketCreator.jobMessage(1, job.getId(), name), this.getId());
        }
        setMasteries(this.job.getId());
        guildUpdate();

        broadcastChangeJob();

        if (GameConstants.hasSPTable(newJob) && newJob.getId() != 2001) {
            if (getBuffedValue(BuffStat.MONSTER_RIDING) != null) {
                cancelBuffStats(BuffStat.MONSTER_RIDING);
            }
            createDragon();
        }

        if (GameConfig.getServerBoolean("use_announce_change_job")) {
            if (!this.isGM()) {
                broadcastAcquaintances(6, I18nUtil.getMessage("Character.Job.Change.message", getName(), GameConstants.ordinal(GameConstants.getJobBranch(newJob)), GameConstants.getJobName(this.job.getId())));        // thanks Vcoc for noticing job name appearing in uppercase here
            }
        }
        return true;
    }

    public void broadcastAcquaintances(int type, String message) {
        broadcastAcquaintances(PacketCreator.serverNotice(type, message));
    }

    public void broadcastAcquaintances(Packet packet) {
        buddylist.broadcast(packet, getWorldServer().getPlayerStorage());
        Family family = getFamily();
        if (family != null) {
            family.broadcast(packet, id);
        }

        Guild guild = getGuild();
        if (guild != null) {
            guild.broadcast(packet, id);
        }
        
        /*
        if(partnerid > 0) {
            partner.sendPacket(packet); not yet implemented
        }
        */
        sendPacket(packet);
    }

    public void changeKeybinding(int key, KeyBinding keybinding) {
        if (keybinding.getType() != 0) {
            keymap.put(key, keybinding);
        } else {
            keymap.remove(key);
        }
    }

    public void changeQuickslotKeybinding(byte[] aQuickslotKeyMapped) {
        this.quickSlotKeyMapped = new QuickslotBinding(aQuickslotKeyMapped);
    }

    public void broadcastStance(int newStance) {
        setStance(newStance);
        broadcastStance();
    }

    public void broadcastStance() {
        map.broadcastMessage(this, PacketCreator.movePlayer(id, this.getIdleMovement(), AbstractAnimatedMapObject.IDLE_MOVEMENT_PACKET_LENGTH), false);
    }

    public MapleMap getWarpMap(int map) {
        MapleMap warpMap;
        EventInstanceManager eim = getEventInstance();
        if (eim != null) {
            warpMap = eim.getMapInstance(map);
        } else if (this.getMonsterCarnival() != null && this.getMonsterCarnival().getEventMap().getId() == map) {
            warpMap = this.getMonsterCarnival().getEventMap();
        } else {
            warpMap = client.getChannelServer().getMapFactory().getMap(map);
        }
        return warpMap;
    }

    // for use ONLY inside OnUserEnter map scripts that requires a player to change map while still moving between maps.
    public void warpAhead(int map) {
        newWarpMap = map;
    }

    private void eventChangedMap(int map) {
        EventInstanceManager eim = getEventInstance();
        if (eim != null) {
            eim.changedMap(this, map);
        }
    }

    private void eventAfterChangedMap(int map) {
        EventInstanceManager eim = getEventInstance();
        if (eim != null) {
            eim.afterChangedMap(this, map);
        }
    }

    public boolean canRecoverLastBanish() {
        return System.currentTimeMillis() - this.banishTime < MINUTES.toMillis(5);
    }

    public Pair<Integer, Integer> getLastBanishData() {
        return new Pair<>(this.banishMap, this.banishSp);
    }

    public void clearBanishPlayerData() {
        this.banishMap = -1;
        this.banishSp = -1;
        this.banishTime = 0;
    }

    public void setBanishPlayerData(int banishMap, int banishSp, long banishTime) {
        this.banishMap = banishMap;
        this.banishSp = banishSp;
        this.banishTime = banishTime;
    }

    public void changeMapBanish(int mapid, String portal, String msg) {
        if (GameConfig.getServerBoolean("use_spikes_avoid_banish")) {
            for (Item it : this.getInventory(InventoryType.EQUIPPED).list()) {
                if ((it.getFlag() & ItemConstants.SPIKES) == ItemConstants.SPIKES) {
                    return;
                }
            }
        }

        int banMap = this.getMapId();
        int banSp = this.getMap().findClosestPlayerSpawnpoint(this.getPosition()).getId();
        long banTime = System.currentTimeMillis();

        if (msg != null) {
            dropMessage(5, msg);
        }

        MapleMap map_ = getWarpMap(mapid);
        Portal portal_ = map_.getPortal(portal);
        changeMap(map_, portal_ != null ? portal_ : map_.getRandomPlayerSpawnpoint());

        setBanishPlayerData(banMap, banSp, banTime);
    }

    public void changeMap(int map) {
        changeMap(map, null);
    }


    /**
     * 玩家角色更改地图
     * @param map   地图ID
     */
    public void changeMap(int map, Object pt) {
        MapleMap warpMap;
        EventInstanceManager eim = getEventInstance();

        if (eim != null) {
            warpMap = eim.getMapInstance(map);
        } else {
            warpMap = getMap(map, true);
            if (warpMap == null) return; //判断地图不存在则直接返回并发送提示消息。
        }

        Portal portal = switch (pt) {
            case null -> warpMap.getRandomPlayerSpawnpoint();
            case Integer i -> warpMap.getPortal(i);
            case String s -> warpMap.getPortal(s);
            case Portal p -> p;
            default -> warpMap.getPortal(0);
        };
        changeMap(warpMap, portal);
    }

    public void changeMap(MapleMap to) {
        changeMap(to, 0);
    }

    public void changeMap(MapleMap to, int portal) {
        changeMap(to, to.getPortal(portal));
    }

    public void changeMap(final MapleMap target, Portal pto) {
        if (target == null || (pto == null && target.getPortal(0) == null)) {
            sendPacket(PacketCreator.enableActions());
            return;
        }
        canWarpCounter++;

        eventChangedMap(target.getId());    // player can be dropped from an event here, hence the new warping target.  //玩家可以从这里的事件中退出，因此成为新的扭曲目标。
        MapleMap to = getWarpMap(target.getId());
        if (pto == null) {
            pto = to.getPortal(0);
        }
        changeMapInternal(to, pto.getPosition(), PacketCreator.getWarpToMap(to, pto.getId(), this));
        canWarpMap = false;

        canWarpCounter--;
        if (canWarpCounter == 0) {
            canWarpMap = true;
        }

        eventAfterChangedMap(this.getMapId());
    }

    public void changeMap(final MapleMap target, final Point pos) {
        canWarpCounter++;

        eventChangedMap(target.getId());
        MapleMap to = getWarpMap(target.getId());
        changeMapInternal(to, pos, PacketCreator.getWarpToMap(to, 0x80, pos, this));
        canWarpMap = false;

        canWarpCounter--;
        if (canWarpCounter == 0) {
            canWarpMap = true;
        }

        eventAfterChangedMap(this.getMapId());
    }

    public void forceChangeMap(final MapleMap target, Portal pto) {
        tryForceChangeMap(target, pto);
    }

    /** 目标实例接受入场后才退出原实例。缩地石等消耗品依据实际传送结果决定返还。 */
    public boolean tryForceChangeMap(final MapleMap target, Portal pto) {
        if (target == null || (pto == null && target.getPortal(0) == null)) return false;
        EventInstanceManager mapEim = target.getEventInstance();
        if (mapEim != null) {
            if (mapEim == getEventInstance()) {
                if (mapEim.getPlayerById(getId()) != this) return false;
                changeMap(target, pto);
                return getMap() == target;
            }
            if (!mapEim.admitForcedPlayer(this)) return false;
        }
        canWarpCounter++;
        eventChangedMap(MapId.NONE);

        if (mapEim != null) {
            EventInstanceManager playerEim = this.getEventInstance();
            if (playerEim != null) {
                playerEim.exitPlayer(this);
                if (playerEim.getPlayerCount() == 0) {
                    playerEim.dispose();
                }
            }

            // thanks Thora for finding an issue with players not being actually warped into the target event map (rather sent to the event starting map)
            //感谢Thora发现玩家实际上没有被扭曲到目标事件地图中（而是被发送到事件开始地图）的问题
            mapEim.registerPlayer(this, false);
            if (getEventInstance() != mapEim || mapEim.getPlayerById(getId()) != this) {
                if (--canWarpCounter == 0) canWarpMap = true;
                eventAfterChangedMap(getMapId());
                return false;
            }
        }

        if (pto == null) {
            pto = target.getPortal(0);
        }
        changeMapInternal(target, pto.getPosition(), PacketCreator.getWarpToMap(target, pto.getId(), this));
        canWarpMap = false;

        canWarpCounter--;
        if (canWarpCounter == 0) {
            canWarpMap = true;
        }

        eventAfterChangedMap(this.getMapId());
        return getMap() == target;
    }

    private boolean buffMapProtection() {
        int thisMapid = mapId;
        int returnMapid = client.getChannelServer().getMapFactory().getMap(thisMapid).getReturnMapId();

        effLock.lock();
        chrLock.lock();
        try {
            for (Entry<BuffStat, BuffStatValueHolder> mbs : effects.entrySet()) {
                if (mbs.getKey() == BuffStat.MAP_PROTECTION) {
                    byte value = (byte) mbs.getValue().value;

                    if (value == 1 && ((returnMapid == MapId.EL_NATH && thisMapid != MapId.ORBIS_TOWER_BOTTOM)
                            || returnMapid == MapId.INTERNET_CAFE)) {
                        return true;        //protection from cold
                    } else {
                        return value == 2 && (returnMapid == MapId.AQUARIUM || thisMapid == MapId.ORBIS_TOWER_BOTTOM);        //breathing underwater
                    }
                }
            }
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }

        for (Item it : this.getInventory(InventoryType.EQUIPPED).list()) {
            if ((it.getFlag() & ItemConstants.COLD) == ItemConstants.COLD
                    && ((returnMapid == MapId.EL_NATH && thisMapid != MapId.ORBIS_TOWER_BOTTOM)
                    || returnMapid == MapId.INTERNET_CAFE)) {
                return true;        //protection from cold
            }
        }

        return false;
    }

    public List<Integer> getLastVisitedMapIds() {
        List<Integer> lastVisited = new ArrayList<>(5);

        petLock.lock();
        try {
            for (WeakReference<MapleMap> lv : lastVisitedMaps) {
                MapleMap lvm = lv.get();

                if (lvm != null) {
                    lastVisited.add(lvm.getId());
                }
            }
        } finally {
            petLock.unlock();
        }

        return lastVisited;
    }

    public void partyOperationUpdate(Party party, List<Character> exPartyMembers) {
        List<WeakReference<MapleMap>> mapIds;

        petLock.lock();
        try {
            mapIds = new LinkedList<>(lastVisitedMaps);
        } finally {
            petLock.unlock();
        }

        List<Character> partyMembers = new LinkedList<>();
        for (Character mc : (exPartyMembers != null) ? exPartyMembers : this.getPartyMembersOnline()) {
            if (mc.isLoggedInWorld()) {
                partyMembers.add(mc);
            }
        }

        Character partyLeaver = null;
        if (exPartyMembers != null) {
            partyMembers.remove(this);
            partyLeaver = this;
        }

        MapleMap map = this.getMap();
        List<MapItem> partyItems = null;

        int partyId = exPartyMembers != null ? -1 : this.getPartyId();
        for (WeakReference<MapleMap> mapRef : mapIds) {
            MapleMap mapObj = mapRef.get();

            if (mapObj != null) {
                List<MapItem> partyMapItems = mapObj.updatePlayerItemDropsToParty(partyId, id, partyMembers, partyLeaver);
                if (map.hashCode() == mapObj.hashCode()) {
                    partyItems = partyMapItems;
                }
            }
        }

        if (partyItems != null && exPartyMembers == null) {
            map.updatePartyItemDropsToNewcomer(this, partyItems);
        }

        updatePartyTownDoors(party, this, partyLeaver, partyMembers);
    }

    private static void addPartyPlayerDoor(Character target) {
        Door targetDoor = target.getPlayerDoor();
        if (targetDoor != null) {
            target.applyPartyDoor(targetDoor, true);
        }
    }

    private static void removePartyPlayerDoor(Party party, Character target) {
        target.removePartyDoor(party);
    }

    private static void updatePartyTownDoors(Party party, Character target, Character partyLeaver, List<Character> partyMembers) {
        if (partyLeaver != null) {
            removePartyPlayerDoor(party, target);
        } else {
            addPartyPlayerDoor(target);
        }

        Map<Integer, Door> partyDoors = null;
        if (!partyMembers.isEmpty()) {
            partyDoors = party.getDoors();

            for (Character pchr : partyMembers) {
                Door door = partyDoors.get(pchr.getId());
                if (door != null) {
                    door.updateDoorPortal(pchr);
                }
            }

            for (Door door : partyDoors.values()) {
                for (Character pchar : partyMembers) {
                    DoorObject mdo = door.getTownDoor();
                    mdo.sendDestroyData(pchar.getClient(), true);
                    pchar.removeVisibleMapObject(mdo);
                }
            }

            if (partyLeaver != null) {
                Collection<Door> leaverDoors = partyLeaver.getDoors();
                for (Door door : leaverDoors) {
                    for (Character pchar : partyMembers) {
                        DoorObject mdo = door.getTownDoor();
                        mdo.sendDestroyData(pchar.getClient(), true);
                        pchar.removeVisibleMapObject(mdo);
                    }
                }
            }

            List<Integer> histMembers = party.getMembersSortedByHistory();
            for (Integer chrid : histMembers) {
                Door door = partyDoors.get(chrid);

                if (door != null) {
                    for (Character pchar : partyMembers) {
                        DoorObject mdo = door.getTownDoor();
                        mdo.sendSpawnData(pchar.getClient());
                        pchar.addVisibleMapObject(mdo);
                    }
                }
            }
        }

        if (partyLeaver != null) {
            Collection<Door> leaverDoors = partyLeaver.getDoors();

            if (partyDoors != null) {
                for (Door door : partyDoors.values()) {
                    DoorObject mdo = door.getTownDoor();
                    mdo.sendDestroyData(partyLeaver.getClient(), true);
                    partyLeaver.removeVisibleMapObject(mdo);
                }
            }

            for (Door door : leaverDoors) {
                DoorObject mdo = door.getTownDoor();
                mdo.sendDestroyData(partyLeaver.getClient(), true);
                partyLeaver.removeVisibleMapObject(mdo);
            }

            for (Door door : leaverDoors) {
                door.updateDoorPortal(partyLeaver);

                DoorObject mdo = door.getTownDoor();
                mdo.sendSpawnData(partyLeaver.getClient());
                partyLeaver.addVisibleMapObject(mdo);
            }
        }
    }

    private Integer getVisitedMapIndex(MapleMap map) {
        int idx = 0;
        for (WeakReference<MapleMap> mapRef : lastVisitedMaps) {
            if (map.equals(mapRef.get())) {
                return idx;
            }
            idx++;
        }
        return -1;
    }

    public void visitMap(MapleMap map) {
        petLock.lock();
        try {
            int idx = getVisitedMapIndex(map);

            if (idx == -1) {
                if (lastVisitedMaps.size() == GameConfig.getServerInt("map_visited_size")) {
                    lastVisitedMaps.removeFirst();
                }
            } else {
                WeakReference<MapleMap> mapRef = lastVisitedMaps.remove(idx);
                lastVisitedMaps.add(mapRef);
                return;
            }

            lastVisitedMaps.add(new WeakReference<>(map));
        } finally {
            petLock.unlock();
        }
    }

    public void setOwnedMap(MapleMap map) {
        ownedMap = new WeakReference<>(map);
    }

    public MapleMap getOwnedMap() {
        return ownedMap.get();
    }

    public void notifyMapTransferToPartner(int mapid) {
        if (partnerId > 0) {
            final Character partner = getWorldServer().getPlayerStorage().getCharacterById(partnerId);
            if (partner != null && !partner.isAwayFromWorld()) {
                partner.sendPacket(WeddingPackets.OnNotifyWeddingPartnerTransfer(id, mapid));
            }
        }
    }

    public void removeIncomingInvites() {
        InviteCoordinator.removePlayerIncomingInvites(id);
    }

    /**
     * 玩家更改地图 内部方法
     * @param to
     * @param pos
     * @param warpPacket
     */
    // 与频道公告分离，GM 停止报名后，已入场玩家仍能返回。不能把普通传送生成的 EVENT 当作报名。
    private final java.util.concurrent.atomic.AtomicReference<org.gms.server.events.gm.Event> channelActivity =
            new java.util.concurrent.atomic.AtomicReference<>();

    public boolean enterChannelActivity(org.gms.server.events.gm.Event event) {
        return channelActivity.compareAndSet(null, event);
    }

    public org.gms.server.events.gm.Event channelActivity() {
        return channelActivity.get();
    }

    public void exitChannelActivity(org.gms.server.events.gm.Event event) {
        if (event != null && channelActivity.compareAndSet(event, null)) event.release(getId());
    }

    private void changeMapInternal(final MapleMap to, final Point pos, Packet warpPacket) {
        if (!canWarpMap) {
            return;
        }
        if (getMap(to.getId(), true) == null) return; //判断地图不存在则直接返回并发送提示消息。

        this.mapTransitioning.set(true);
        weatherLightning.leaveMap();
        // 显式清空“传送距离校验上下文”，避免跨图后旧上下文残留
        clearTeleportDistanceContext();

        this.unregisterChairBuff();
        this.clearBanishPlayerData();
        Trade.cancelTrade(this, Trade.TradeResult.UNSUCCESSFUL_ANOTHER_MAP);
        this.closePlayerInteractions();
        // 原生切图重置：战斗统计运行时清理（dpt 伤害榜不动）。
        VCoreRune.leave(this);
        soulActive.clear(this);
        battleStatsOnLeave("change-map");

        Party e = null;
        if (this.getParty() != null && this.getParty().getEnemy() != null) {
            e = this.getParty().getEnemy();
        }
        final Party k = e;

        map.beginFieldTransfer(this);
        sendPacket(warpPacket);
        map.removePlayer(this);
        if (client.getChannelServer().getPlayerStorage().getCharacterById(getId()) != null) {
            map = to;
            var activity = channelActivity();
            if (activity != null && !activity.includes(to.getId())) exitChannelActivity(activity);
            setPosition(pos);
            map.addPlayer(this);
            visitMap(map);

            prtLock.lock();
            try {
                if (party != null) {
                    mpc.setMapId(to.getId());
                    sendPacket(PacketCreator.updateParty(client.getChannel(), party, PartyOperation.SILENT_UPDATE, null));
                    updatePartyMemberHPInternal();
                }
            } finally {
                prtLock.unlock();
            }
            if (Character.this.getParty() != null) {
                Character.this.getParty().setEnemy(k);
            }
            silentPartyUpdateInternal(getParty());  // EIM script calls inside
        } else {    //切换地图时卡住了
            log.warn(I18nUtil.getLogMessage("Character.Map.Change.warn2"), getName(), map.getMapName(), map.getId());
            client.disconnect(true, false);     // thanks BHB for noticing a player storage stuck case here
            return;
        }

        notifyMapTransferToPartner(map.getId());

        //alas, new map has been specified when a warping was being processed...
        if (newWarpMap != -1) {
            canWarpMap = true;

            int temp = newWarpMap;
            newWarpMap = -1;
            changeMap(temp);
        } else {
            // if this event map has a gate already opened, render it
            EventInstanceManager eim = getEventInstance();
            if (eim != null) {
                eim.recoverOpenedGate(this, map.getId());
            }

            // if this map has obstacle components moving, make it do so for this client
            sendPacket(PacketCreator.environmentMoveList(map.getEnvironment().entrySet()));
        }
    }

    /**
     * 玩家角色是否处于切换地图的状态
     * @return boolean
     */
    public boolean isChangingMaps() {
        return this.mapTransitioning.get();
    }

    /**
     *  设置地图转换完成
     */
    public void setMapTransitionComplete() {
        this.mapTransitioning.set(false);
    }

    public void changePage(int page) {
        this.currentPage = page;
    }

    public void changeSkillLevel(Skill skill, byte newLevel, int newMasterlevel, long expiration) {
        if (newLevel < 0) {
            removeSkill(skill, newLevel, newMasterlevel, null);
            return;
        }
        synchronized (skills) {
            if (newLevel == 0) detailCheckpoint.invalidateSkills();
            if (newLevel == 0 && skill.getId() == CannoneerSlumber.SKILL) cannonSlumber.clear();
            // 模板重载后同一技能号可能对应不同对象，保存时只允许一条逻辑记录。
            skills.keySet().removeIf(key -> key != skill && key.getId() == skill.getId());
            skills.put(skill, new SkillEntry(newLevel, newMasterlevel, expiration));
        }
        if (!GameConstants.isHiddenSkills(skill.getId())) {
            sendPacket(PacketCreator.updateSkill(skill.getId(), newLevel, newMasterlevel, expiration));
        }
    }

    /** 轮回技能使用 0 级回包隐藏图标，但内存和下次存档里都不能留下 0 级技能行。 */
    public void revokeReincarnationSkill(Skill skill) {
        if (skill != null && ReincarnationSkills.isReincarnationSkill(skill.getId())) {
            removeSkill(skill, (byte) 0, 0, null);
        }
    }

    private void removeSkill(Skill skill, byte displayLevel, int masterLevel, SkillEntry expired) {
        int skillId = skill.getId();
        var deletion = skillWrites.remove(skillId, () -> {
            synchronized (skills) {
                if (expired != null && skills.get(skill) != expired) return false;
                skills.keySet().removeIf(key -> key.getId() == skillId);
                if (skillId == CannoneerSlumber.SKILL) cannonSlumber.clear();
                detailCheckpoint.invalidateSkills();
                return true;
            }
        });
        if (deletion == null) return;
        sendPacket(PacketCreator.updateSkill(skillId, displayLevel, masterLevel, -1));
        if (getId() <= 0) return;
        // 先释放技能锁再申请独立连接。借用期间可能已经重学、重新删除或由主存档代为写入。
        try (var con = DatabaseConnection.getConnection()) {
            skillWrites.flush(con, getId(), deletion, () -> {
                synchronized (skills) {
                    return skills.keySet().stream().anyMatch(key -> key.getId() == skillId);
                }
            });
        } catch (SQLException | RuntimeException failure) {
            log.warn(I18nUtil.getLogMessage("Character.removeSkill.failed"), getId(), skillId, failure);
        }
    }

    public void changeTab(int tab) {
        this.currentTab = tab;
    }

    public void changeType(int type) {
        this.currentType = type;
    }

    public void checkBerserk(final boolean isHidden) {
        if (berserkSchedule != null) {
            berserkSchedule.cancel(false);
        }
        final Character chr = this;
        if (job.equals(Job.DARKKNIGHT)) {
            Skill BerserkX = SkillFactory.getSkill(DarkKnight.BERSERK);
            final int skilllevel = getSkillLevel(BerserkX);
            if (skilllevel > 0) {
                berserk = chr.getHp() * 100 / chr.getCurrentMaxHp() < BerserkX.getEffect(skilllevel).getX();
                berserkSchedule = TimerManager.getInstance().register(() -> {
                    if (awayFromWorld.get()) {
                        return;
                    }

                    sendPacket(PacketCreator.showOwnBerserk(skilllevel, berserk));
                    if (!isHidden) {
                        getMap().broadcastMessage(Character.this, PacketCreator.showBerserk(getId(), skilllevel, berserk), false);
                    } else {
                        getMap().broadcastGMMessage(Character.this, PacketCreator.showBerserk(getId(), skilllevel, berserk), false);
                    }
                }, 5000, 3000);
            }
        }
    }

    public void checkMessenger() {
        if (messenger != null && messengerPosition < 4 && messengerPosition > -1) {
            World worldz = getWorldServer();
            worldz.silentJoinMessenger(messenger.getId(), new MessengerCharacter(this, messengerPosition), messengerPosition);
            worldz.updateMessenger(getMessenger().getId(), name, client.getChannel());
        }
    }

    public void controlMonster(Monster monster) {
        if (cpnLock.tryLock()) {
            try {
                controlled.add(monster);
            } finally {
                cpnLock.unlock();
            }
        }
    }

    public void stopControllingMonster(Monster monster) {
        if (cpnLock.tryLock()) {
            try {
                controlled.remove(monster);
            } finally {
                cpnLock.unlock();
            }
        }
    }

    public int getNumControlledMonsters() {
        cpnLock.lock();
        try {
            return controlled.size();
        } finally {
            cpnLock.unlock();
        }
    }

    public Collection<Monster> getControlledMonsters() {
        cpnLock.lock();
        try {
            return new ArrayList<>(controlled);
        } finally {
            cpnLock.unlock();
        }
    }

    public void releaseControlledMonsters() {
        Collection<Monster> controlledMonsters;

        cpnLock.lock();
        try {
            controlledMonsters = new ArrayList<>(controlled);
            controlled.clear();
        } finally {
            cpnLock.unlock();
        }

        for (Monster monster : controlledMonsters) {
            monster.aggroRedirectController();
        }
    }

    /**
     * 处理拾取后立即消耗的道具逻辑
     *
     * @param itemId 物品的唯一标识ID，应符合游戏物品ID规范（消耗品类ID以2开头）
     * @return boolean 消耗是否成功应用：
     *                 - true: 道具效果已应用/处理完成
     *                 - false: 非消耗品或无需立即使用
     * @throws NullPointerException 如果无法获取物品信息或效果对象可能抛出
     *
     * @description
     * 实现以下核心逻辑：
     * 1. 验证物品是否为可消耗类型（ID首数字为2）
     * 2. 检查物品的"拾取即用"标记
     * 3. 处理队伍道具的特殊场景：
     *    - 普通队伍道具：对同地图存活队友应用效果
     *    - 全体治疗道具：解除队友异常状态
     * 4. 处理怪物卡片收集（ID 238xxxx类型）
     *
     * @example
     * // 典型使用场景
     * if(applyConsumeOnPickup(2001000)) {
     *     removeFromInventory(item); // 消耗后移除物品
     * }
     *
     * @note
     * - 物品ID格式约定：
     *   - 第1位：物品大类（2=消耗品）
     *   - 第2-4位：物品子类（238=怪物卡片）
     * - 队伍道具效果只会影响同地图的存活队友
     */
    public boolean applyConsumeOnPickup(final int itemId) {// 判断拾取后是否立即消耗道具的方法
        if (itemId / 1000000 != 2) {// 检查物品ID是否属于消耗品类（假设ID以2开头）
            return false; // 非消耗品直接返回不处理
        }
        ItemInformationProvider ii = ItemInformationProvider.getInstance();// 获取物品信息提供器实例
        if (!ii.isConsumeOnPickup(itemId)) {// 检查该物品是否标记为"拾取后立即使用"
            return false; // 无需立即使用则返回
        }
        if (ItemConstants.isPartyItem(itemId)) {// 判断是否为队伍共享类道具
            List<Character> partyMembers = this.getPartyMembersOnSameMap();// 获取同一地图内的队伍成员列表
            if (!ItemId.isPartyAllCure(itemId)) {// 处理非全体治疗类道具
                StatEffect mse = ii.getItemEffect(itemId);// 获取道具效果对象
                if (!partyMembers.isEmpty()) {
                    for (Character mc : partyMembers) {// 遍历存活队友并施加效果
                        if (mc.isAlive()) {
                            mse.applyTo(mc);
                        }
                    }
                } else if (this.isAlive()) {
                    mse.applyTo(this);// 无队友时对自己生效
                }
            } else {
                if (!partyMembers.isEmpty()) {// 处理全体治疗类道具（如解除异常状态）
                    for (Character mc : partyMembers) {
                        mc.dispelDebuffs(); // 解除队友debuff
                    }
                } else {
                    this.dispelDebuffs(); // 无队友时解除自身
                }
            }
        } else {
            ii.getItemEffect(itemId).applyTo(this);// 非队伍道具直接对自身生效
        }

        // 怪物卡片拾取自动入图鉴开关（GameConfig "monster_card_auto_use"，默认开启）
        if (GameConfig.getServerBoolean("monster_card_auto_use", true)) {
            if (itemId / 10000 == 238) {// 特殊处理怪物卡片收集（ID格式238xxxx）
                this.getMonsterBook().addCard(client, itemId); // 添加到怪物图鉴
            }
        } else {
            return false; // 关闭自动消耗：卡片进入背包，可手动使用（UseItemHandler 仍会入图鉴）
        }
        return true; // 成功执行消耗操作
    }

    public final void pickupItem(MapObject ob) {
        pickupItem(ob, -1, -1);
    }

    public final void pickupItem(MapObject ob, int petIndex) {
        if (petIndex < 0) {
            pickupItem(ob, -1, -1);
            return;
        }
        Pet picker = petIndex < 3 ? getPet(petIndex) : null;
        if (picker == null || !(ob instanceof MapItem drop)) {
            enableActions();
            return;
        }
        pickupPetItem(drop, (byte) petIndex, picker.getUniqueId());
    }

    public final void pickupPetItem(MapItem drop, byte slot, int petId) {
        if (slot < 0 || !petPickupBusy.compareAndSet(false, true)) {
            PetLootHandler.traceSettlement(this, slot, drop, PickupResult.BUSY);
            enableActions();
            return;
        }
        PickupResult result;
        try {
            result = pickupItem(drop, slot, petId);
        } finally {
            petPickupBusy.set(false);
        }
        PetLootHandler.traceSettlement(this, slot, drop, result);
    }

    private PickupResult pickupItem(MapObject ob, int petIndex, int petId) {
        if (ob == null) {                                               // pet index refers to the one picking up the item      //宠物指数是指捡起物品的人
            return PickupResult.NOT_FOUND;
        }

        PickupResult outcome = PickupResult.SETTLED;
        if (ob instanceof MapItem mapitem) {
            if (System.currentTimeMillis() - mapitem.getDropTime() < 400) {
                enableActions();
                return PickupResult.TOO_YOUNG;
            }

            // canBePickedBy 读/写 owner 字段,必须持 itemLock
            mapitem.lockItem();
            try {
                if (!mapitem.canBePickedBy(this)) {
                    enableActions();
                    return PickupResult.OWNERSHIP;
                }
            } finally {
                mapitem.unlockItem();
            }

            List<Character> mpcs = new LinkedList<>();
            if (!mapitem.isPersonal() && mapitem.getMeso() > 0 && !mapitem.isPickedUp()) {
                mpcs = getPartyMembersOnSameMap();
            }

            ScriptedItem itemScript = null;
            mapitem.lockItem();
            try {
                if (mapitem.isPickedUp()) {
                    sendPacket(PacketCreator.showItemUnavailable());
                    enableActions();
                    return PickupResult.TAKEN;
                }

                boolean isPet = petIndex > -1;
                if (mapitem.isPersonal() && (!mapitem.canBePickedBy(this) || !isAlive() || isChangingMaps()
                        || getMap() == null || !getMap().isCurrentPetDrop(mapitem))) {
                    enableActions();
                    return PickupResult.PERSONAL;
                }
                if (isPet) {
                    Pet picker = getPet(petIndex);
                    if (picker == null || !picker.isSummoned() || picker.getUniqueId() != petId
                            || !isAlive() || isChangingMaps() || getMap() == null || !getMap().isCurrentPetDrop(mapitem)) {
                        enableActions();
                        return PickupResult.STALE;
                    }
                    if (!mapitem.canBePickedBy(this)) {
                        enableActions();
                        return PickupResult.OWNERSHIP;
                    }
                    if (!PetLootHandler.canSettle(this, picker, (byte) petIndex, mapitem)) {
                        enableActions();
                        return PickupResult.RECHECK;
                    }
                }
                final Packet pickupPacket = PacketCreator.removeItemFromMap(mapitem.getObjectId(), (isPet) ? 5 : 2, this.getId(), isPet, petIndex);

                Item mItem = mapitem.getItem();
                boolean hasSpaceInventory = true;
                ItemInformationProvider ii = ItemInformationProvider.getInstance();
                if (ItemId.isNxCard(mapitem.getItemId()) || mapitem.getMeso() > 0 || ii.isConsumeOnPickup(mapitem.getItemId()) || (hasSpaceInventory = InventoryManipulator.checkSpace(client, mapitem.getItemId(), mItem.getQuantity(), mItem.getOwner()))) {
                    int mapId = this.getMapId();

                    if ((MapId.isSelfLootableOnly(mapId))) {//happyville trees and guild PQ
                        if (!mapitem.isPlayerDrop() || mapitem.getDropper().getObjectId() == client.getPlayer().getObjectId()) {
                            if (mapitem.getMeso() > 0) {
                                if (!mpcs.isEmpty()) {
                                    int mesosamm = mapitem.getMeso() / mpcs.size();
                                    for (Character partymem : mpcs) {
                                        if (partymem.isLoggedInWorld()) {
                                            partymem.gainMeso(mesosamm, true, true, false);
                                            // B2：组队平分的掉落金币计入各自战斗统计（仅掉落拾取路径）。
                                            partymem.battleStatsRecordMeso(mesosamm);
                                        }
                                    }
                                } else {
                                    this.gainMeso(mapitem.getMeso(), true, true, false);
                                    this.battleStatsRecordMeso(mapitem.getMeso());
                                }

                                this.getMap().pickItemDrop(pickupPacket, mapitem);
                            } else if (ItemId.isNxCard(mapitem.getItemId())) {
                                // Add NX to account, show effect and make item disappear   //添加点券到账户，是否展示捡到点券，并移除物品
                                int nxGain = (mapitem.getItemId() == ItemId.NX_CARD_100 ? 100 : 250) * mItem.getQuantity(); //使点券支持按数量相乘
                                this.getCashShop().gainCash(CashShop.NX_CREDIT, nxGain);

                                if (GameConfig.getServerBoolean("use_announce_nx_coupon_loot")) {       //捡到点券是否展示
                                    showHint(I18nUtil.getMessage("Character.pickupItem.message1", nxGain, this.getCashShop().getCash(CashShop.NX_CREDIT)), 300);
                                    //showHint("捡到 #e#b" + nxGain + " NX#k#n (" + this.getCashShop().getCash(CashShop.NX_CREDIT) + " NX)", 300);
                                }

                                this.getMap().pickItemDrop(pickupPacket, mapitem);
                            } else if (potionJar.autoFillItem(this, mItem, true)
                                    || InventoryManipulator.addFromDrop(client, mItem, true)) {
                                this.getMap().pickItemDrop(pickupPacket, mapitem);
                            } else {
                                enableActions();
                                return PickupResult.ADD_FAILED;
                            }
                        } else {
                            sendPacket(PacketCreator.showItemUnavailable());
                            enableActions();
                            return PickupResult.OWNERSHIP;
                        }
                        enableActions();
                        return PickupResult.SETTLED;
                    }

                    if (!this.needQuestItem(mapitem.getQuest(), mapitem.getItemId())) {
                        sendPacket(PacketCreator.showItemUnavailable());
                        enableActions();
                        return PickupResult.QUEST;
                    }

                    if (mapitem.getMeso() > 0) {
                        if (!mpcs.isEmpty()) {
                            int mesosamm = mapitem.getMeso() / mpcs.size();
                            for (Character partymem : mpcs) {
                                if (partymem.isLoggedInWorld()) {
                                    partymem.gainMeso(mesosamm, true, true, false);
                                    // B2：组队平分的掉落金币计入各自战斗统计（仅掉落拾取路径）。
                                    partymem.battleStatsRecordMeso(mesosamm);
                                }
                            }
                        } else {
                            this.gainMeso(mapitem.getMeso(), true, true, false);
                            this.battleStatsRecordMeso(mapitem.getMeso());
                        }
                    } else if (mItem.getItemId() / 10000 == 243) {
                        ScriptedItem info = ii.getScriptedItemInfo(mItem.getItemId());
                        if (info != null && info.runOnPickup()) {
                            itemScript = info;
                        } else {
                            if (!InventoryManipulator.addFromDrop(client, mItem, true)) {
                                enableActions();
                                return PickupResult.ADD_FAILED;
                            }
                        }
                    } else if (ItemId.isNxCard(mapitem.getItemId())) {
                        // Add NX to account, show effect and make item disappear
                        int nxGain = (mapitem.getItemId() == ItemId.NX_CARD_100 ? 100 : 250) * mItem.getQuantity(); //使点券支持按数量相乘
                        this.getCashShop().gainCash(CashShop.NX_CREDIT, nxGain);

                        if (GameConfig.getServerBoolean("use_announce_nx_coupon_loot")) {       //捡到点券是否展示
                            showHint(I18nUtil.getMessage("Character.pickupItem.message1", nxGain, this.getCashShop().getCash(CashShop.NX_CREDIT)), 300);
                            //showHint("捡到 #e#b" + nxGain + " NX#k#n (" + this.getCashShop().getCash(CashShop.NX_CREDIT) + " NX)", 300);
                        }
                    } else if (applyConsumeOnPickup(mItem.getItemId())) {//此段判断为处理捡取治疗道具和怪物卡加入图鉴
                    } else if (potionJar.autoFillItem(this, mItem, true)
                            || InventoryManipulator.addFromDrop(client, mItem, true)) {
                        if (mItem.getItemId() == ItemId.ARPQ_SPIRIT_JEWEL) {
                            updateAriantScore();
                        }
                    } else {
                        enableActions();
                        return PickupResult.ADD_FAILED;
                    }

                    this.getMap().pickItemDrop(pickupPacket, mapitem);
                } else if (!hasSpaceInventory) {
                    sendPacket(PacketCreator.getInventoryFull());
                    sendPacket(PacketCreator.getShowInventoryFull());
                    outcome = PickupResult.INVENTORY_FULL;
                }
            } finally {
                mapitem.unlockItem();
            }

            if (itemScript != null) {
                ItemScriptManager ism = ItemScriptManager.getInstance();
                ism.runItemScript(client, itemScript);
            }
        }
        enableActions();
        return outcome;
    }

    public int countItem(int itemid) {
        return inventory[ItemConstants.getInventoryType(itemid).ordinal()].countById(itemid);
    }

    public boolean canHold(int itemid) {
        return canHold(itemid, 1);
    }

    public boolean canHold(int itemid, int quantity) {
        return client.getAbstractPlayerInteraction().canHold(itemid, quantity);
    }

    public boolean canHoldUniques(List<Integer> itemids) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        for (Integer itemid : itemids) {
            if (ii.isPickupRestricted(itemid) && this.haveItem(itemid)) {
                return false;
            }
        }

        return true;
    }

    public boolean isRidingBattleship() {
        Integer bv = getBuffedValue(BuffStat.MONSTER_RIDING);
        return bv != null && bv.equals(Corsair.BATTLE_SHIP);
    }

    public void announceBattleshipHp() {
        sendPacket(PacketCreator.skillCooldown(5221999, battleshipHp));
    }

    public void decreaseBattleshipHp(int decrease) {
        this.battleshipHp -= decrease;
        if (battleshipHp <= 0) {
            Skill battleship = SkillFactory.getSkill(Corsair.BATTLE_SHIP);
            int cooldown = battleship.getEffect(getSkillLevel(battleship)).getCooldown();
            sendPacket(PacketCreator.skillCooldown(Corsair.BATTLE_SHIP, cooldown));
            addCooldown(Corsair.BATTLE_SHIP, Server.getInstance().getCurrentTime(), SECONDS.toMillis(cooldown));
            removeCooldown(5221999);
            cancelEffectFromBuffStat(BuffStat.MONSTER_RIDING);
        } else {
            announceBattleshipHp();
            addCooldown(5221999, 0, Long.MAX_VALUE);
        }
    }

    public void decreaseReports() {
        this.possibleReports--;
    }

    public void deleteGuild(int guildId) {
        characterService.deleteGuild(GuildsDO.builder().guildid((long) guildId).build());
    }

    private void nextPendingRequest(Client c) {
        CharacterNameAndId pendingBuddyRequest = c.getPlayer().getBuddylist().pollPendingRequest();
        if (pendingBuddyRequest != null) {
            c.sendPacket(PacketCreator.requestBuddylistAdd(pendingBuddyRequest.getId(), c.getPlayer().getId(), pendingBuddyRequest.getName()));
        }
    }

    private void notifyRemoteChannel(Client c, int remoteChannel, int otherCid, BuddyList.BuddyOperation operation) {
        Character player = c.getPlayer();
        if (remoteChannel != -1) {
            c.getWorldServer().buddyChanged(otherCid, player.getId(), player.getName(), c.getChannel(), operation);
        }
    }

    public void deleteBuddy(int otherCid) {
        BuddyList bl = getBuddylist();

        if (bl.containsVisible(otherCid)) {
            notifyRemoteChannel(client, getWorldServer().find(otherCid), otherCid, BuddyList.BuddyOperation.DELETED);
        }
        bl.remove(otherCid);
        sendPacket(PacketCreator.updateBuddylist(getBuddylist().getBuddies()));
        nextPendingRequest(client);
    }

    public static boolean deleteCharFromDB(Character player, int senderAccId) {
        try {
            characterService.deleteCharFromDB(player, senderAccId);
            // NOTE: 删除缓存,防止角色槽满后无法再次建立角色
            Server.getInstance().deleteCharacterEntry(senderAccId, player.getId());
            return true;
        } catch (Exception e) {
            log.error(I18nUtil.getLogMessage("Character.deleteCharFromDB.error1"), e);
        }
        return false;
    }

    private void stopChairTask() {
        chrLock.lock();
        try {
            if (chairRecoveryTask != null) {
                chairRecoveryTask.cancel(false);
                chairRecoveryTask = null;
            }
        } finally {
            chrLock.unlock();
        }
    }

    private static Pair<Integer, Pair<Integer, Integer>> getChairTaskIntervalRate(int maxhp, int maxmp) {
        /*
        此处2个参数CHAIR_EXTRA_HEAL_MULTIPLIER和CHAIR_EXTRA_HEAL_MAX_DELAY已被我删除
        1.在倍率固定的情况下，既不希望定时任务执行太快，又不希望定时任务执行太慢
        2.在固定最大时间的情况下，既不希望恢复量太大，又不希望恢复量太小
        3.关键是这2个参数又都能配置，在某些场景下，就会打破上述他自己设置的限制
        4.所以，这个参数需要个人进行复杂的计算才能配置，不能乱配，但他又放开让你都允许配置
        5.综上，这种属于既要又要，什么都要只会害了你，所以我把这2个参数都干掉了
        6.如果确实要放开允许配置，最多把CHAIR_EXTRA_HEAL_MAX_DELAY放开即可，这个参数还算有点意义，但也需要简单计算一下得到他合适的值
         */
        float toHeal = Math.max(maxhp, maxmp);
        float maxDuration = SECONDS.toMillis(21);

        int rate = 0;
        int minRegen = 1, maxRegen = 2559, midRegen = 1;
        while (minRegen < maxRegen) {
            midRegen = (int) ((minRegen + maxRegen) * 0.94);

            float procs = toHeal / midRegen;
            float newRate = maxDuration / procs;
            rate = (int) newRate;

            if (newRate < 420) {
                minRegen = (int) (1.2 * midRegen);
            } else if (newRate > 5000) {
                maxRegen = (int) (0.8 * midRegen);
            } else {
                break;
            }
        }

        float procs = maxDuration / rate;
        int hpRegen, mpRegen;
        if (maxhp > maxmp) {
            hpRegen = midRegen;
            mpRegen = (int) Math.ceil(maxmp / procs);
        } else {
            hpRegen = (int) Math.ceil(maxhp / procs);
            mpRegen = midRegen;
        }

        return new Pair<>(rate, new Pair<>(hpRegen, mpRegen));
    }

    private void updateChairHealStats() {
        statRlock.lock();
        try {
            if (localchairrate != -1) {
                return;
            }
        } finally {
            statRlock.unlock();
        }

        effLock.lock();
        statWlock.lock();
        try {
            Pair<Integer, Pair<Integer, Integer>> p = getChairTaskIntervalRate(localMaxHp, localMaxMp);

            localchairrate = p.getLeft();
            localchairhp = p.getRight().getLeft();
            localchairmp = p.getRight().getRight();
        } finally {
            statWlock.unlock();
            effLock.unlock();
        }
    }

    private void startChairTask() {
        if (chair.get() < 0) {
            return;
        }

        int healInterval;
        effLock.lock();
        try {
            updateChairHealStats();
            healInterval = localchairrate;
        } finally {
            effLock.unlock();
        }

        chrLock.lock();
        try {
            if (chairRecoveryTask != null) {
                stopChairTask();
            }

            chairRecoveryTask = TimerManager.getInstance().register(() -> {
                updateChairHealStats();
                final int healHP = localchairhp;
                final int healMP = localchairmp;

                if (Character.this.getHp() < localMaxHp) {
                    byte recHP = (byte) (healHP / 10);

                    sendPacket(PacketCreator.showOwnRecovery(recHP));
                    getMap().broadcastMessage(Character.this, PacketCreator.showRecovery(id, recHP), false);
                } else if (Character.this.getMp() >= localMaxMp) {
                    stopChairTask();    // optimizing schedule management when player is already with full pool.
                }

                addMPHP(healHP, healMP);
            }, healInterval, healInterval);
        } finally {
            chrLock.unlock();
        }
    }

    private void stopExtraTask() {
        chrLock.lock();
        try {
            if (extraRecoveryTask != null) {
                extraRecoveryTask.cancel(false);
                extraRecoveryTask = null;
            }
        } finally {
            chrLock.unlock();
        }
    }

    private void startExtraTask(final byte healHP, final byte healMP, final short healInterval) {
        chrLock.lock();
        try {
            startExtraTaskInternal(healHP, healMP, healInterval);
        } finally {
            chrLock.unlock();
        }
    }

    private void startExtraTaskInternal(final byte healHP, final byte healMP, final short healInterval) {
        extraRecInterval = healInterval;

        extraRecoveryTask = TimerManager.getInstance().register(() -> {
            if (getBuffSource(BuffStat.HPREC) == -1 && getBuffSource(BuffStat.MPREC) == -1) {
                stopExtraTask();
                return;
            }

            if (Character.this.getHp() < localMaxHp) {
                if (healHP > 0) {
                    sendPacket(PacketCreator.showOwnRecovery(healHP));
                    getMap().broadcastMessage(Character.this, PacketCreator.showRecovery(id, healHP), false);
                }
            }

            addMPHP(healHP, healMP);
        }, healInterval, healInterval);
    }

    public void disbandGuild() {
        if (guildId < 1 || guildRank != 1) {
            return;
        }
        try {
            Server.getInstance().disbandGuild(guildId);
        } catch (Exception e) {
            log.error(I18nUtil.getLogMessage("Character.disbandGuild.error1"), id, name, guildId, e);
        }
    }

    public void dispel() {
        if (!(GameConfig.getServerBoolean("use_undispel_holy_shield") && this.hasActiveBuff(Bishop.HOLY_SHIELD))) {
            List<BuffStatValueHolder> mbsvhList = getAllStatups();
            for (BuffStatValueHolder mbsvh : mbsvhList) {
                if (mbsvh.effect.isSkill()) {
                    if (mbsvh.effect.getBuffSourceId() != Aran.COMBO_ABILITY) { // check discovered thanks to Croosade dev team
                        cancelEffect(mbsvh.effect, false, mbsvh.startTime);
                    }
                }
            }
        }
    }

    public final boolean hasDisease(final Disease dis) {
        chrLock.lock();
        try {
            return diseases.containsKey(dis);
        } finally {
            chrLock.unlock();
        }
    }

    public final int getDiseasesSize() {
        chrLock.lock();
        try {
            return diseases.size();
        } finally {
            chrLock.unlock();
        }
    }

    public Map<Disease, Pair<Long, MobSkill>> getAllDiseases() {
        chrLock.lock();
        try {
            long curtime = Server.getInstance().getCurrentTime();
            Map<Disease, Pair<Long, MobSkill>> ret = new LinkedHashMap<>();

            for (Entry<Disease, Long> de : diseaseExpires.entrySet()) {
                Pair<DiseaseValueHolder, MobSkill> dee = diseases.get(de.getKey());
                DiseaseValueHolder mdvh = dee.getLeft();

                ret.put(de.getKey(), new Pair<>(mdvh.length - (curtime - mdvh.startTime), dee.getRight()));
            }

            return ret;
        } finally {
            chrLock.unlock();
        }
    }

    public void silentApplyDiseases(Map<Disease, Pair<Long, MobSkill>> diseaseMap) {
        chrLock.lock();
        try {
            long curTime = Server.getInstance().getCurrentTime();

            for (Entry<Disease, Pair<Long, MobSkill>> di : diseaseMap.entrySet()) {
                long expTime = curTime + di.getValue().getLeft();

                diseaseExpires.put(di.getKey(), expTime);
                diseases.put(di.getKey(), new Pair<>(new DiseaseValueHolder(curTime, di.getValue().getLeft()), di.getValue().getRight()));
            }
        } finally {
            chrLock.unlock();
        }
    }

    public void announceDiseases() {
        Set<Entry<Disease, Pair<DiseaseValueHolder, MobSkill>>> chrDiseases;

        chrLock.lock();
        try {
            // Poison damage visibility and diseases status visibility, extended through map transitions thanks to Ronan
            if (!this.isLoggedInWorld()) {
                return;
            }

            chrDiseases = new LinkedHashSet<>(diseases.entrySet());
        } finally {
            chrLock.unlock();
        }

        for (Entry<Disease, Pair<DiseaseValueHolder, MobSkill>> di : chrDiseases) {
            Disease disease = di.getKey();
            MobSkill skill = di.getValue().getRight();
            final List<Pair<Disease, Integer>> debuff = Collections.singletonList(new Pair<>(disease, Integer.valueOf(skill.getX())));

            if (disease != Disease.SLOW) {
                map.broadcastMessage(PacketCreator.giveForeignDebuff(id, debuff, skill));
            } else {
                map.broadcastMessage(PacketCreator.giveForeignSlowDebuff(id, debuff, skill));
            }
        }
    }

    public void collectDiseases() {
        for (Character chr : map.getAllPlayers()) {
            int cid = chr.getId();

            for (Entry<Disease, Pair<Long, MobSkill>> di : chr.getAllDiseases().entrySet()) {
                Disease disease = di.getKey();
                MobSkill skill = di.getValue().getRight();
                final List<Pair<Disease, Integer>> debuff = Collections.singletonList(new Pair<>(disease, Integer.valueOf(skill.getX())));

                if (disease != Disease.SLOW) {
                    this.sendPacket(PacketCreator.giveForeignDebuff(cid, debuff, skill));
                } else {
                    this.sendPacket(PacketCreator.giveForeignSlowDebuff(cid, debuff, skill));
                }
            }
        }
    }

    public void giveDebuff(final Disease disease, MobSkill skill) {
        // 2026-11-29 阶段2-1：逐病种免疫天赋（封印/黑暗/虚幻/昏迷/魅惑无效）。
        // 复用 talentLevels 容器，天赋等级 ×10% 抵抗概率（满级10=100%免疫），
        // 零协议改动、服务端 giveDebuff 统一入口真实生效。
        try {
            String diseaseName = disease.name();
            for (Map.Entry<Integer, Integer> t : talentLevels.entrySet()) {
                String immune = org.gms.combat.provider.TalentConfig.immuneDiseaseName(t.getKey());
                if (immune != null && immune.equals(diseaseName)) {
                    int resistPercent = t.getValue() * 10;  // 每级 +10%
                    if (resistPercent >= 100 || Randomizer.rand(0, 99) < resistPercent) {
                        return;  // 抵抗成功，不施加该状态
                    }
                    break;
                }
            }
        } catch (Throwable ignored) {
            // 天赋未就绪时跳过，保持原有施加逻辑
        }
        // 1B 真实生效（2026-11-28）：异常状态抗性（潜能 incAsrR → CombatStatProfile.asrR）
        // 按百分比抵抗疾病施加。放在 giveDebuff 统一入口，覆盖 MobSkill 与 StatEffect 全部来源。
        // asrR=100 必抵抗，asrR=0 不抵抗；HOLY_SHIELD 等原生免疫逻辑仍在下方保留。
        try {
            int asr = getCombatStatProfile().asrR;
            if (asr > 0 && Randomizer.rand(0, 99) < asr) {
                return;
            }
        } catch (Throwable ignored) {
            // profile 未就绪时跳过 ASR，保持原有施加逻辑
        }
        if (!hasDisease(disease) && getDiseasesSize() < 2) {
            if (!(disease == Disease.SEDUCE || disease == Disease.STUN)) {
                if (hasActiveBuff(Bishop.HOLY_SHIELD) || org.gms.server.VSkillAuras.protectedByWill(this)) {
                    return;
                }
            }

            chrLock.lock();
            try {
                long curTime = Server.getInstance().getCurrentTime();
                diseaseExpires.put(disease, curTime + skill.getDuration());
                diseases.put(disease, new Pair<>(new DiseaseValueHolder(curTime, skill.getDuration()), skill));
            } finally {
                chrLock.unlock();
            }

            if (disease == Disease.SEDUCE && chair.get() < 0) {
                sitChair(-1);
            }

            final List<Pair<Disease, Integer>> debuff = Collections.singletonList(new Pair<>(disease, Integer.valueOf(skill.getX())));
            sendPacket(PacketCreator.giveDebuff(debuff, skill));

            if (disease != Disease.SLOW) {
                map.broadcastMessage(this, PacketCreator.giveForeignDebuff(id, debuff, skill), false);
            } else {
                map.broadcastMessage(this, PacketCreator.giveForeignSlowDebuff(id, debuff, skill), false);
            }
        }
    }

    public void dispelDebuff(Disease debuff) {
        if (hasDisease(debuff)) {
            long mask = debuff.getValue();
            sendPacket(PacketCreator.cancelDebuff(mask));

            if (debuff != Disease.SLOW) {
                map.broadcastMessage(this, PacketCreator.cancelForeignDebuff(id, mask), false);
            } else {
                map.broadcastMessage(this, PacketCreator.cancelForeignSlowDebuff(id), false);
            }

            chrLock.lock();
            try {
                diseases.remove(debuff);
                diseaseExpires.remove(debuff);
            } finally {
                chrLock.unlock();
            }
        }
    }

    public void dispelDebuffs() {
        dispelDebuff(Disease.CURSE);
        dispelDebuff(Disease.DARKNESS);
        dispelDebuff(Disease.POISON);
        dispelDebuff(Disease.SEAL);
        dispelDebuff(Disease.WEAKEN);
        dispelDebuff(Disease.SLOW);    // thanks Conrad for noticing ZOMBIFY isn't dispellable
    }

    public void purgeDebuffs() {
        dispelDebuff(Disease.SEDUCE);
        dispelDebuff(Disease.ZOMBIFY);
        dispelDebuff(Disease.CONFUSE);
        dispelDebuffs();
    }

    public void cancelAllDebuffs() {
        chrLock.lock();
        try {
            diseases.clear();
            diseaseExpires.clear();
        } finally {
            chrLock.unlock();
        }
    }

    public void dispelSkill(int skillid) {
        List<BuffStatValueHolder> allBuffs = getAllStatups();
        for (BuffStatValueHolder mbsvh : allBuffs) {
            if (skillid == 0) {
                if (mbsvh.effect.isSkill() && (mbsvh.effect.getSourceId() % 10000000 == 1004 || dispelSkills(mbsvh.effect.getSourceId()))) {
                    cancelEffect(mbsvh.effect, false, mbsvh.startTime);
                }
            } else if (mbsvh.effect.isSkill() && mbsvh.effect.getSourceId() == skillid) {
                cancelEffect(mbsvh.effect, false, mbsvh.startTime);
            }
        }
    }

    private static boolean dispelSkills(int skillid) {
        return switch (skillid) {
            case DarkKnight.BEHOLDER, FPArchMage.ELQUINES, ILArchMage.IFRIT, Priest.SUMMON_DRAGON, Bishop.BAHAMUT,
                 Ranger.PUPPET, Ranger.SILVER_HAWK, Sniper.PUPPET, Sniper.GOLDEN_EAGLE, Hermit.SHADOW_PARTNER -> true;
            default -> false;
        };
    }

    public void changeFaceExpression(int emote) {
        long timeNow = Server.getInstance().getCurrentTime();
        // Client allows changing every 2 seconds. Give it a little bit of overhead for packet delays.
        if (timeNow - lastExpression > 1500) {
            lastExpression = timeNow;
            getMap().broadcastMessage(this, PacketCreator.facialExpression(this, emote), false);
        }
    }

    public void doHurtHp() {
        if (!(this.getInventory(InventoryType.EQUIPPED).findById(getMap().getHPDecProtect()) != null || buffMapProtection())) {
            addHP(-getMap().getHPDec());
            sendPacket(PacketCreator.onNotifyHPDecByField(getMap().getHPDec()));
        }
    }

    public void dropMessage(String message) {
        dropMessage(0, message);
    }

    /**
     * 给玩家角色发送消息
     * @param type  0=聊天窗[note]蓝色消息；1=中间弹窗；2=？；3=？；4=？；5=聊天窗红色消息；6=聊天窗黄色消息
     * @param message
     */
    public void dropMessage(int type, String message) {
        sendPacket(PacketCreator.serverNotice(type, message));
    }

    /**
     * 设置破功值（单段伤害上限）。夹到 [0, MAX_LIMIT_BREAK] 后立即 0x3730 下发，
     * 于是客户端标题与 clamp 在同一时刻跟上，不需要等下一次上线。
     */
    public void setLimitBreak(long value) {
        long clamped = Math.max(0L, Math.min(value, MAX_LIMIT_BREAK));
        this.limitBreak = clamped;
        syncLimitBreak();
    }

    public void gainLimitBreak(long amount) {
        setLimitBreak(limitBreak + amount);
    }

    /**
     * 197 武器级突破上限汇总（方案 C 混合，2026-11-25）：对齐 197 PlayerStats.getLimitBreak()
     * （server197 PlayerStats.java:8093-8110）。主武器(-11)/副手(-10) 取「突破卷累计 + 极限突破石加成」
     * 较大者，叠加角色破功值 limitBreak（192 突破石成长），clamp 到 [0, MAX_LIMIT_BREAK]。
     * 结果经 0x3730 单 long 下发；客户端 Damage.h:effective_cap 取 min(配置 cap, 本值, 2^53)。
     * WZ info/limitBreak 基础值本部署无数据（见 PLAN.md D3），故按 0 计。
     */
    public long computeEffectiveDamageCap() {
        long weaponLB = 0L;
        try {
            Inventory equipped = getInventory(InventoryType.EQUIPPED);
            Item mainWeapon = equipped == null ? null : equipped.getItem((short) -11);
            if (mainWeapon instanceof Equip) {
                weaponLB = ((Equip) mainWeapon).getTotalLimitBreak();
            }
            Item subWeapon = equipped == null ? null : equipped.getItem((short) -10);
            if (subWeapon instanceof Equip && ItemConstants.isWeapon(subWeapon.getItemId())) {
                weaponLB = Math.max(weaponLB, ((Equip) subWeapon).getTotalLimitBreak());
            }
        } catch (Exception e) {
            // 汇总失败不应阻断上线；退化为仅角色破功值。
            log.warn("[LimitBreak] computeEffectiveDamageCap failed for {}", getName(), e);
        }
        long combined = limitBreak + weaponLB;
        return Math.max(0L, Math.min(combined, MAX_LIMIT_BREAK));
    }

    /** 脚本兼容别名：破功伤害上限。 */
    public long getDamage() {
        return limitBreak;
    }

    /** 脚本兼容别名：破功伤害上限。 */
    public long getPGSXDJ() {
        return limitBreak;
    }

    public void gainPGSXDJ(long amount) {
        gainLimitBreak(amount);
    }

    /** 破功值下行（0x3730）：客户端同时写标题与生效 clamp。
     *  方案 C 后下发的是「角色破功值 + 武器突破汇总」的复合上限（computeEffectiveDamageCap）。 */
    public void syncLimitBreak() {
        if (client != null) {
            sendPacket(PacketCreator.limitBreakSync(computeEffectiveDamageCap()));
        }
    }

    public void enteredScript(String script, int mapid) {
        if (!entered.containsKey(mapid)) {
            entered.put(mapid, script);
        }
    }

    /** 下发战斗面板属性 0x175（fdR/damR/bossR/无视防御/暴击等），换装/登录/热更时调用。 */
    public void sendCombatPanelStats() {
        try {
            Packet panel = PacketCreator.setItemFinalDamageBonus(getCombatStatProfile(), getDamageSkin());
            if (panel instanceof OutPacket out) artisanBonus.writeTo(out);
            sendPacket(panel);
        } catch (Exception ignored) {
            // 启动早期/缓存未就绪时跳过，不影响属性主流程
        }
    }

    /**
     * 公共装备变更即时刷新（2026-12-21 高版本强化重构第一批）。
     * 强化/星之力/火花/卷轴品质修改 Equip 后统一调用，确保穿戴装备的本地属性、
     * 战斗 Profile、客户端装备栏与战斗面板一次性同步且不重复发 modifyInventory。
     */
    public void onEquipMutated(Equip equip) {
        if (equip == null) {
            return;
        }
        if (equip.getPosition() < 0) {
            equipChanged();
            reapplyLocalStats();
        }
        refreshCombatProfile();
        sendPacket(PacketCreator.modifyInventory(true,
                Collections.singletonList(new ModifyInventory(1, equip))));
        sendCombatPanelStats();
    }

    private final Object setPacketLock = new Object();

    private long setSnapshotRevision;
    private transient volatile SoulPanelStats soulPanel = SoulPanelStats.NONE;
    private transient volatile SoulPanelStats sentSoulPanel = SoulPanelStats.NONE;
    private transient boolean soulPanelReady;

    private void flushSoulPanel() {
        synchronized (setPacketLock) {
            SoulPanelStats current = soulPanel;
            if (!soulPanelReady || current.equals(sentSoulPanel)) return;
            sendPacket(current.packet());
            sentSoulPanel = current;
        }
    }

    public long beginSetSnapshot(boolean full) {
        synchronized (setPacketLock) {
            return full ? ++setSnapshotRevision : setSnapshotRevision;
        }
    }

    public void sendSetPackets(long revision, List<Packet> frames) {
        // 锁外读取宠物和背包，锁内丢弃过期快照并连续写出，避免互相穿插分片。
        synchronized (setPacketLock) {
            if (revision != setSnapshotRevision) return;
            for (Packet packet : frames) sendPacket(packet);
            soulPanelReady = true;
            flushSoulPanel();
        }
    }

    /** 读档期间可能已计算过装备缓存，宠物恢复后需要重新核实有效宠装。 */
    public void restoreWornStats() {
        synchronized (setPacketLock) {
            soulPanelReady = false;
            sentSoulPanel = SoulPanelStats.NONE;
        }
        equipchanged = true;
        reapplyLocalStats();
    }

    /** 收宠和替换宠装也会改变直接属性，不能只重发战斗百分比。 */
    public void refreshWornStats() {
        equipchanged = true;
        updateLocalStats();
        SetItemManager.sendSetBonusPackets(this);
        sendCombatPanelStats();
    }

    public void equipChanged() {
        refreshAndroidHeartState();
        getMap().broadcastUpdateCharLookMessage(this, this);
        refreshWornStats();
        // 197 武器突破上限：换装改变主/副武器突破值时即时重算并下发 0x3730
        // （197 PlayerStats.getLimitBreak 是实时汇总；s9 原本只在登录/突破石下发，这里补齐）。
        syncLimitBreak();
        if (getMessenger() != null) {
            getWorldServer().updateMessenger(getMessenger(), getName(), getWorld(), client.getChannel());
        }
    }

    public void cancelDiseaseExpireTask() {
        if (diseaseExpireTask != null) {
            diseaseExpireTask.cancel(false);
            diseaseExpireTask = null;
        }
    }

    public void diseaseExpireTask() {
        if (diseaseExpireTask == null) {
            diseaseExpireTask = TimerManager.getInstance().register(() -> {
                Set<Disease> toExpire = new LinkedHashSet<>();

                chrLock.lock();
                try {
                    long curTime = Server.getInstance().getCurrentTime();

                    for (Entry<Disease, Long> de : diseaseExpires.entrySet()) {
                        if (de.getValue() < curTime) {
                            toExpire.add(de.getKey());
                        }
                    }
                } finally {
                    chrLock.unlock();
                }

                for (Disease d : toExpire) {
                    dispelDebuff(d);
                }
            }, 1500);
        }
    }

    public void cancelBuffExpireTask() {
        if (buffExpireTask != null) {
            buffExpireTask.cancel(false);
            buffExpireTask = null;
        }
    }

    public void buffExpireTask() {
        if (buffExpireTask == null) {
            buffExpireTask = TimerManager.getInstance().register(() -> {
                Set<Entry<Integer, Long>> es;
                List<BuffStatValueHolder> toCancel = new ArrayList<>();

                effLock.lock();
                chrLock.lock();
                try {
                    es = new LinkedHashSet<>(buffExpires.entrySet());

                    long curTime = Server.getInstance().getCurrentTime();
                    for (Entry<Integer, Long> bel : es) {
                        if (curTime >= bel.getValue()) {
                            toCancel.add(buffEffects.get(bel.getKey()).entrySet().iterator().next().getValue());    //rofl
                        }
                    }
                } finally {
                    chrLock.unlock();
                    effLock.unlock();
                }

                for (BuffStatValueHolder mbsvh : toCancel) {
                    cancelEffect(mbsvh.effect, false, mbsvh.startTime);
                }
            }, 1500);
        }
    }

    public void cancelSkillCooldownTask() {
        if (skillCooldownTask != null) {
            skillCooldownTask.cancel(false);
            skillCooldownTask = null;
        }
    }

    public void skillCooldownTask() {
        if (skillCooldownTask == null) {
            skillCooldownTask = TimerManager.getInstance().register(() -> {
                Set<Entry<Integer, CooldownValueHolder>> es;

                effLock.lock();
                chrLock.lock();
                try {
                    es = new LinkedHashSet<>(coolDowns.entrySet());
                } finally {
                    chrLock.unlock();
                    effLock.unlock();
                }

                long curTime = Server.getInstance().getCurrentTime();
                for (Entry<Integer, CooldownValueHolder> bel : es) {
                    CooldownValueHolder mcdvh = bel.getValue();
                    if (curTime >= mcdvh.startTime + mcdvh.length) {
                        removeCooldown(mcdvh.skillId);
                        sendPacket(PacketCreator.skillCooldown(mcdvh.skillId, 0));
                    }
                }
            }, 1500);
        }
    }

    public void cancelExpirationTask() {
        if (itemExpireTask != null) {
            itemExpireTask.cancel(false);
            itemExpireTask = null;
        }
    }

    public void expirationTask() {
        if (itemExpireTask == null) {
            itemExpireTask = TimerManager.getInstance().register(() -> {
                boolean deletedCoupon = false;

                long expiration, currenttime = System.currentTimeMillis();
                for (var entry : getSkills().entrySet()) {
                    var skill = entry.getValue();
                    if (skill.expiration != -1 && skill.expiration < currenttime) {
                        removeSkill(entry.getKey(), (byte) -1, 0, skill);
                    }
                }

                List<Item> toberemove = new ArrayList<>();
                for (Inventory inv : inventory) {
                    for (Item item : inv.list()) {
                        expiration = item.getExpiration();

                        if (expiration != -1 && (expiration < currenttime) && ((item.getFlag() & ItemConstants.LOCK) == ItemConstants.LOCK)) {
                            short lock = item.getFlag();
                            lock &= ~(ItemConstants.LOCK);
                            item.setFlag(lock); //Probably need a check, else people can make expiring items into permanent items...
                            item.setExpiration(-1);
                            forceUpdateItem(item);   //TEST :3
                        } else if (expiration != -1 && expiration < currenttime) {
                            if (!ItemConstants.isPet(item.getItemId())) {
                                sendPacket(PacketCreator.itemExpired(item.getItemId()));
                                toberemove.add(item);
                                if (ItemConstants.isRateCoupon(item.getItemId())) {
                                    deletedCoupon = true;
                                }
                            } else {
                                Pet pet = item.getPet();   // thanks Lame for noticing pets not getting despawned after expiration time
                                if (pet != null) {
                                    unEquipPet(pet, true);
                                }

                                if (ItemConstants.isExpirablePet(item.getItemId())) {
                                    if (item.getPetId() > -1) {
                                        // 宠物道具真正过期销毁时，同时清理 pets/petignores，避免数据库残留孤儿数据。
                                        Pet.deleteFromDb(this, item.getPetId());
                                    }
                                    sendPacket(PacketCreator.itemExpired(item.getItemId()));
                                    toberemove.add(item);
                                } else {
                                    item.setExpiration(-1);
                                    forceUpdateItem(item);
                                }
                            }
                        }
                    }

                    if (!toberemove.isEmpty()) {
                        for (Item item : toberemove) {
                            InventoryManipulator.removeFromSlot(client, inv.getType(), item.getPosition(), item.getQuantity(), true);
                        }

                        ItemInformationProvider ii = ItemInformationProvider.getInstance();
                        for (Item item : toberemove) {
                            List<Integer> toadd = new ArrayList<>();
                            Pair<Integer, String> replace = ii.getReplaceOnExpire(item.getItemId());
                            if (replace.left > 0) {
                                toadd.add(replace.left);
                                if (!replace.right.isEmpty()) {
                                    dropMessage(replace.right);
                                }
                            }
                            for (Integer itemid : toadd) {
                                InventoryManipulator.addById(client, itemid, (short) 1);
                            }
                        }

                        toberemove.clear();
                    }

                    if (deletedCoupon) {
                        updateCouponRates();
                    }
                }
            }, 60000);
        }
    }

    public void forceUpdateItem(Item item) {
        final List<ModifyInventory> mods = new LinkedList<>();
        mods.add(new ModifyInventory(3, item));
        mods.add(new ModifyInventory(0, item));
        sendPacket(PacketCreator.modifyInventory(true, mods));
    }

    public void gainGachaExp() {
        long expgain = 0;
        long currentgexp = gachaExp.get();

        long levelUpNeed = ExpTable.getExpNeededForLevel(level) - exp.get();
        if (currentgexp >= levelUpNeed) {
            expgain += Math.max(0, levelUpNeed);

            long nextneed = ExpTable.getExpNeededForLevel(level + 1);
            if (currentgexp - expgain >= nextneed) {
                expgain += nextneed;
            }

            this.gachaExp.set(currentgexp - expgain);
        } else {
            expgain = this.gachaExp.getAndSet(0);
        }
        gainExp((int) expgain, false, true);
        updateSingleStat(Stat.GACHAEXP, this.gachaExp.get());
    }

    public void addGachaExp(int gain) {
        updateSingleStat(Stat.GACHAEXP, gachaExp.addAndGet(gain));
    }

    public void gainExp(long gain) {
        gainExp(gain, true, true);
    }

    public void gainExp(long gain, boolean show, boolean inChat) {
        gainExp(gain, show, inChat, true);
    }

    public void gainExp(long gain, boolean show, boolean inChat, boolean white) {
        gainExp(gain, 0, show, inChat, white);
    }

    public void gainExp(long gain, int party, boolean show, boolean inChat, boolean white) {
        if (gain > 0) {
            int rate = VCoreSpecial.experiencePercent(this) + VCoreRune.experiencePercent(this);
            if (rate > 0) gain = (long) (gain * (1.0 + rate / 100.0));
        }
        if (hasDisease(Disease.CURSE)) {
            gain *= 0.5;
            party *= 0.5;
        }

        // 2026-11-29 天赋系统：精神焕发——经验获取倍率（每级 +10%）。
        // 独立乘区，不动 expRate 容器（避免污染世界/等级/活动 coupon 链），
        // 对全部经验来源生效（打怪/任务/痛苦训练转经验）。
        try {
            int spirit = talentLevels.getOrDefault(
                    org.gms.combat.provider.TalentConfig.T_SPIRIT, 0);
            if (spirit > 0 && gain > 0) {
                gain = (long) (gain * (1.0 + 0.10 * spirit));
            }
        } catch (Throwable ignored) {
            // 天赋未就绪时跳过
        }

        if (gain < 0) {
            gain = Integer.MAX_VALUE;   // integer overflow, heh.
        }

        if (party < 0) {
            party = Integer.MAX_VALUE;  // integer overflow, heh.
        }

        int equip = (int) Math.min((long) (gain / 10) * pendantExp, Integer.MAX_VALUE);

        gainExpInternal(gain, equip, party, show, inChat, white);
    }

    public void loseExp(long loss, boolean show, boolean inChat) {
        loseExp(loss, show, inChat, true);
    }

    public void loseExp(long loss, boolean show, boolean inChat, boolean white) {
        gainExpInternal(-loss, 0, 0, show, inChat, white);
    }

    private void announceExpGain(long gain, int equip, int party, boolean inChat, boolean white) {
        // Only the 4-byte exp-gain *display* packet is clamped here.
        // Accumulated EXP uses AtomicLong (exp.addAndGet) and stays int64 for level 999.
        gain = Math.min(gain, Integer.MAX_VALUE);
        if (gain == 0) {
            if (party == 0) {
                return;
            }

            gain = party;
            party = 0;
            white = false;
        }

        sendPacket(PacketCreator.getShowExpGain((int) gain, equip, party, inChat, white));
    }

    private synchronized void gainExpInternal(long gain, int equip, int party, boolean show, boolean inChat, boolean white) {   // need of method synchonization here detected thanks to MedicOP
        long total = Math.max(gain + equip + party, -exp.get());

        if (level < getMaxLevel() && (allowExpGain || this.getEventInstance() != null)) {
            updateSingleStat(Stat.EXP, exp.addAndGet(total));
            totalExpGained += total;
            if (show) {
                announceExpGain(gain, equip, party, inChat, white);
            }
            while (exp.get() >= ExpTable.getExpNeededForLevel(level)) {
                levelUp(true);

                String msg = I18nUtil.getMessage("Character.levelUp.globalNotice", getName(), getMap().getMapName(), getLevel());
                if (GameConfig.getServerBoolean("use_announce_global_level_up") && !isGM()) {
                    for (Character player : getWorldServer().getPlayerStorage().getAllCharacters()) {
                        // 如果玩家在商城，将会以弹窗的形式发送，一堆弹窗会把玩家逼疯！
                        if (player.getCashShop().isOpened()) {
                            continue;
                        }
                        player.dropMessage(6, msg);
                    }
                    log.info(msg);
                }
                if (level == getMaxLevel()) {
                    setExp(0);
                    updateSingleStat(Stat.EXP, 0);
                    break;
                }
                if (GameConfig.getServerBoolean("use_level_up_protect")) break;
            }

            lastExpGainTime = System.currentTimeMillis();

            if (GameConfig.getServerBoolean("use_exp_gain_log")) {
                ExpLogRecord expLogRecord = new ExpLogger.ExpLogRecord(
                        getWorldServer().getExpRate(),
                        expCoupon,
                        totalExpGained,
                        exp.get(),
                        new Timestamp(lastExpGainTime),
                        id
                );
                ExpLogger.putExpLogRecord(expLogRecord);
            }

            totalExpGained = 0;
        }
    }

    private Pair<Integer, Integer> applyFame(int delta) {
        petLock.lock();
        try {
            int newFame = fame + delta;
            if (newFame < -30000) {
                delta = -(30000 + fame);
            } else if (newFame > 30000) {
                delta = 30000 - fame;
            }

            fame += delta;
            return new Pair<>(fame, delta);
        } finally {
            petLock.unlock();
        }
    }

    public void gainFame(int delta) {
        gainFame(delta, null, 0);
    }

    public boolean gainFame(int delta, Character fromPlayer, int mode) {
        Pair<Integer, Integer> fameRes = applyFame(delta);
        delta = fameRes.getRight();
        if (delta != 0) {
            int thisFame = fameRes.getLeft();
            updateSingleStat(Stat.FAME, thisFame);

            if (fromPlayer != null) {
                fromPlayer.sendPacket(PacketCreator.giveFameResponse(mode, getName(), thisFame));
                sendPacket(PacketCreator.receiveFame(mode, fromPlayer.getName()));
            } else {
                sendPacket(PacketCreator.getShowFameGain(delta));
            }

            return true;
        } else {
            return false;
        }
    }

    public boolean canHoldMeso(long gain) {  // meso 已支持 long，不再有 int 上限
        return true;
    }

    /** 已持有装备锁，不等待钱包锁。余额不足或钱包忙时拒绝整个升星请求。 */
    public boolean trySpendForStarForce(long cost) {
        return trySpendForEnhancement(cost);
    }

    /** 魔方和升星均在背包锁内调用，锁冲突时不等待。 */
    public boolean trySpendForEnhancement(long cost) {
        if (cost <= 0 || !petLock.tryLock()) return false;
        try {
            if (meso.get() < cost) return false;
            meso.addAndGet(-cost);
            return true;
        } finally {
            petLock.unlock();
        }
    }

    public void notifyStarForceBalance() {
        notifyEnhancementBalance();
    }

    public void notifyEnhancementBalance() {
        updateSingleStat(Stat.MESO, getMeso(), false);
    }

    public void gainMeso(long gain) {
        gainMeso(gain, true, false, true);
    }

    public void gainMeso(long gain, boolean show) {
        gainMeso(gain, show, false, false);
    }

    // 2026-11-30：金币飘字协议字段是 4B 有符号 int；DB 已迁 BIGINT，
    // 余额可超 21.47 亿，直接 (int) 强转会溢出成负数，这里饱和钳制到边界。
    private static int saturateToInt(long v) {
        if (v > Integer.MAX_VALUE) return Integer.MAX_VALUE;
        if (v < Integer.MIN_VALUE) return Integer.MIN_VALUE;
        return (int) v;
    }

    public void gainMeso(long gain, boolean show, boolean enableActions, boolean inChat) {
        long nextMeso;
        petLock.lock();
        try {
            nextMeso = (long) meso.get() + gain;  // thanks Thora for pointing integer overflow here
            if (nextMeso < 0) {
                gain = -meso.get();
            }
            nextMeso = meso.addAndGet(gain);
        } finally {
            petLock.unlock();
        }

        if (gain != 0) {
            updateSingleStat(Stat.MESO, (long) nextMeso, enableActions);
            if (show) {
                // 2026-11-30：getShowMesoGain 协议字段是 4B 有符号 int，
                // DB 已迁 BIGINT、余额可能超 21.47 亿，直接 (int) 强转会溢出成负数。
                sendPacket(PacketCreator.getShowMesoGain(saturateToInt(gain), inChat));
            }
        } else {
            enableActions();
        }
    }

    /**
     * 将金币扣除与调用方的数据库事务绑定。
     * 角色保存与其他金币变更在事务完成前都会等待，
     * 只有持久化成功后才发布新的内存余额。
     *
     * @param cost        需要扣除的正整数金币
     * @param persistence 接收扣费后余额，并在同一事务中持久化业务与金币
     * @return 事务和内存扣费是否均成功
     */
    public synchronized boolean spendMesoTransactionally(long cost, LongPredicate persistence) {
        if (cost <= 0 || !reconcileWallet()) {
            return false;
        }

        long balanceAfter;
        petLock.lock();
        try {
            long currentBalance = meso.get();
            if (currentBalance < cost) {
                return false;
            }

            balanceAfter = currentBalance - cost;
            boolean persisted;
            try {
                persisted = persistence.test(balanceAfter);
            } catch (RuntimeException e) {
                log.error(I18nUtil.getLogMessage("Character.spendMesoTransactionally.error1"),
                        id, cost, e);
                return false;
            }
            if (!persisted) {
                return false;
            }
            meso.set(balanceAfter);
        } finally {
            petLock.unlock();
        }

        try {
            updateSingleStat(Stat.MESO, balanceAfter, false);
            // 2026-11-30：同 gainMeso，协议 4B int 防溢出钳制。
            sendPacket(PacketCreator.getShowMesoGain(saturateToInt(-cost), true));
        } catch (RuntimeException e) {
            log.error(I18nUtil.getLogMessage("Character.spendMesoTransactionally.error2"),
                    id, cost, e);
        }
        return true;
    }

    // 仅在提交和随后的回执查询都失联时保留，下一次存档或日领必须先核实该笔。
    private transient Runnable pendingWalletCheck;

    private boolean reconcileWallet() {
        if (merchantReloadRequired) return false;
        if (pendingWalletCheck == null) return true;
        petLock.lock();
        try {
            synchronized (cashShop) {
                pendingWalletCheck.run();
                pendingWalletCheck = null;
                return true;
            }
        } catch (RuntimeException failure) {
            // 保留待核实回执，阻止旧余额写回，同时允许断线流程继续清理。
            log.error(I18nUtil.getLogMessage("Commerce.dailyFailed", id), failure);
            return false;
        } finally {
            petLock.unlock();
        }
    }

    /**
     * 与存档、金币及点券修改串行。回调必须原子提交两项新余额与业务回执，
     * 返回 true 后才更新本角色的内存，禁止在回调中发送游戏消息。
     */
    public synchronized boolean creditWalletTransactionally(long coins, int credit, BiPredicate<Long, Integer> commit,
                                                             BooleanSupplier confirmed) {
        if (!reconcileWallet()) return false;
        if (coins <= 0 || credit <= 0 || !isLoggedInWorld() || cashShop == null) return false;
        long balance;
        petLock.lock();
        try {
            synchronized (cashShop) {
                long current = meso.get();
                int nx = cashShop.getCash(CashShop.NX_CREDIT);
                if (current < 0 || nx < 0 || current > Long.MAX_VALUE - coins || nx > Integer.MAX_VALUE - credit) {
                    return false;
                }
                balance = current + coins;
                try {
                    if (!commit.test(balance, nx + credit)) return false;
                } catch (RuntimeException uncertain) {
                    pendingWalletCheck = () -> {
                        if (confirmed.getAsBoolean()) {
                            Math.addExact(cashShop.getCash(CashShop.NX_CREDIT), credit);
                            meso.set(Math.addExact(meso.get(), coins));
                            cashShop.gainCash(CashShop.NX_CREDIT, credit);
                        }
                    };
                    throw uncertain;
                }
                meso.set(balance);
                cashShop.gainCash(CashShop.NX_CREDIT, credit);
            }
        } finally {
            petLock.unlock();
        }

        try {
            updateSingleStat(Stat.MESO, balance, false);
            sendPacket(PacketCreator.getShowMesoGain(saturateToInt(coins), true));
        } catch (RuntimeException e) {
            // 余额已提交，推送失败也不能重发。
            log.error(I18nUtil.getLogMessage("Character.walletNotifyFailed"), id, e);
        }
        return true;
    }

    public void genericGuildMessage(int code) {
        this.sendPacket(GuildPackets.genericGuildMessage((byte) code));
    }

    public List<PlayerCoolDownValueHolder> getAllCooldowns() {
        List<PlayerCoolDownValueHolder> ret = new ArrayList<>();

        effLock.lock();
        chrLock.lock();
        try {
            for (CooldownValueHolder mcdvh : coolDowns.values()) {
                ret.add(new PlayerCoolDownValueHolder(mcdvh.skillId, mcdvh.startTime, mcdvh.length));
            }
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }

        return ret;
    }

    public void updateAriantScore() {
        updateAriantScore(0);
    }

    public void updateAriantScore(int dropQty) {
        AriantColiseum arena = this.getAriantColiseum();
        if (arena != null) {
            arena.updateAriantScore(this, countItem(ItemId.ARPQ_SPIRIT_JEWEL));

            if (dropQty > 0) {
                arena.addLostShards(dropQty);
            }
        }
    }

    public Long getBuffedStarttime(BuffStat effect) {
        effLock.lock();
        chrLock.lock();
        try {
            BuffStatValueHolder mbsvh = effects.get(effect);
            if (mbsvh == null) {
                return null;
            }
            return mbsvh.startTime;
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public Integer getBuffedValue(BuffStat effect) {
        effLock.lock();
        chrLock.lock();
        try {
            BuffStatValueHolder mbsvh = effects.get(effect);
            if (mbsvh == null) {
                return null;
            }
            return mbsvh.value;
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public int getBuffSource(BuffStat stat) {
        effLock.lock();
        chrLock.lock();
        try {
            BuffStatValueHolder mbsvh = effects.get(stat);
            if (mbsvh == null) {
                return -1;
            }
            return mbsvh.effect.getSourceId();
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public StatEffect getBuffEffect(BuffStat stat) {
        effLock.lock();
        chrLock.lock();
        try {
            BuffStatValueHolder mbsvh = effects.get(stat);
            if (mbsvh == null) {
                return null;
            } else {
                return mbsvh.effect;
            }
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    private List<BuffStatValueHolder> getAllStatups() {
        effLock.lock();
        chrLock.lock();
        try {
            List<BuffStatValueHolder> ret = new ArrayList<>();
            for (Map<BuffStat, BuffStatValueHolder> bel : buffEffects.values()) {
                ret.addAll(bel.values());
            }
            return ret;
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public List<PlayerBuffValueHolder> getAllBuffs() {  // buff values will be stored in an arbitrary order
        effLock.lock();
        chrLock.lock();
        try {
            long curtime = Server.getInstance().getCurrentTime();

            Map<Integer, PlayerBuffValueHolder> ret = new LinkedHashMap<>();
            for (Map<BuffStat, BuffStatValueHolder> bel : buffEffects.values()) {
                for (BuffStatValueHolder mbsvh : bel.values()) {
                    int srcid = mbsvh.effect.getBuffSourceId();
                    if (!ret.containsKey(srcid)) {
                        ret.put(srcid, new PlayerBuffValueHolder((int) (curtime - mbsvh.startTime), mbsvh.effect));
                    }
                }
            }
            return new ArrayList<>(ret.values());
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public boolean hasBuffFromSourceid(int sourceid) {
        effLock.lock();
        chrLock.lock();
        try {
            return buffEffects.containsKey(sourceid);
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public boolean hasActiveBuff(int sourceid) {
        LinkedList<BuffStatValueHolder> allBuffs;

        effLock.lock();
        chrLock.lock();
        try {
            allBuffs = new LinkedList<>(effects.values());
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }

        for (BuffStatValueHolder mbsvh : allBuffs) {
            if (mbsvh.effect.getBuffSourceId() == sourceid) {
                return true;
            }
        }
        return false;
    }

    private List<Pair<BuffStat, Integer>> getActiveStatupsFromSourceid(int sourceid) { // already under effLock & chrLock
        List<Pair<BuffStat, Integer>> ret = new ArrayList<>();
        List<Pair<BuffStat, Integer>> singletonStatups = new ArrayList<>();
        for (Entry<BuffStat, BuffStatValueHolder> bel : buffEffects.get(sourceid).entrySet()) {
            BuffStat mbs = bel.getKey();
            BuffStatValueHolder mbsvh = effects.get(bel.getKey());

            Pair<BuffStat, Integer> p;
            if (mbsvh != null) {
                p = new Pair<>(mbs, mbsvh.value);
            } else {
                p = new Pair<>(mbs, 0);
            }

            if (!isSingletonStatup(mbs)) {   // thanks resinate, Daddy Egg for pointing out morph issues when updating it along with other statups
                ret.add(p);
            } else {
                singletonStatups.add(p);
            }
        }

        ret.sort(Comparator.comparing(Pair::getLeft));

        if (!singletonStatups.isEmpty()) {
            singletonStatups.sort(Comparator.comparing(Pair::getLeft));

            ret.addAll(singletonStatups);
        }

        return ret;
    }

    private void addItemEffectHolder(Integer sourceid, long expirationtime, Map<BuffStat, BuffStatValueHolder> statups) {
        buffEffects.put(sourceid, statups);
        buffExpires.put(sourceid, expirationtime);
    }

    private boolean removeEffectFromItemEffectHolder(Integer sourceid, BuffStat buffStat) {
        Map<BuffStat, BuffStatValueHolder> lbe = buffEffects.get(sourceid);

        if (lbe.remove(buffStat) != null) {
            buffEffectsCount.put(buffStat, (byte) (buffEffectsCount.get(buffStat) - 1));

            if (lbe.isEmpty()) {
                buffEffects.remove(sourceid);
                buffExpires.remove(sourceid);
            }

            return true;
        }

        return false;
    }

    private void removeItemEffectHolder(Integer sourceid) {
        Map<BuffStat, BuffStatValueHolder> be = buffEffects.remove(sourceid);
        if (be != null) {
            for (Entry<BuffStat, BuffStatValueHolder> bei : be.entrySet()) {
                buffEffectsCount.put(bei.getKey(), (byte) (buffEffectsCount.get(bei.getKey()) - 1));
            }
        }

        buffExpires.remove(sourceid);
    }

    private BuffStatValueHolder fetchBestEffectFromItemEffectHolder(BuffStat mbs) {
        Pair<Integer, Integer> max = new Pair<>(Integer.MIN_VALUE, 0);
        BuffStatValueHolder mbsvh = null;
        for (Entry<Integer, Map<BuffStat, BuffStatValueHolder>> bpl : buffEffects.entrySet()) {
            BuffStatValueHolder mbsvhi = bpl.getValue().get(mbs);
            if (mbsvhi != null) {
                if (!mbsvhi.effect.isActive(this)) {
                    continue;
                }

                if (mbsvhi.value > max.left) {
                    max = new Pair<>(mbsvhi.value, mbsvhi.effect.getStatups().size());
                    mbsvh = mbsvhi;
                } else if (mbsvhi.value == max.left && mbsvhi.effect.getStatups().size() > max.right) {
                    max = new Pair<>(mbsvhi.value, mbsvhi.effect.getStatups().size());
                    mbsvh = mbsvhi;
                }
            }
        }

        if (mbsvh != null) {
            effects.put(mbs, mbsvh);
        }
        return mbsvh;
    }

    private void extractBuffValue(int sourceid, BuffStat stat) {
        chrLock.lock();
        try {
            removeEffectFromItemEffectHolder(sourceid, stat);
        } finally {
            chrLock.unlock();
        }
    }

    public void debugListAllBuffs() {
        effLock.lock();
        chrLock.lock();
        try {
            log.debug("-------------------");
            log.debug("CACHED BUFF COUNT: {}", buffEffectsCount.entrySet().stream()
                    .map(entry -> entry.getKey() + ": " + entry.getValue())
                    .collect(Collectors.joining(", "))
            );

            log.debug("-------------------");
            log.debug("CACHED BUFFS: {}", buffEffects.entrySet().stream()
                    .map(entry -> entry.getKey() + ": (" + entry.getValue().entrySet().stream()
                            .map(innerEntry -> innerEntry.getKey().name() + innerEntry.getValue().value)
                            .collect(Collectors.joining(", ")) + ")")
                    .collect(Collectors.joining(", "))
            );

            log.debug("-------------------");
            log.debug("IN ACTION: {}", effects.entrySet().stream()
                    .map(entry -> entry.getKey().name() + " -> " + ItemInformationProvider.getInstance().getName(entry.getValue().effect.getSourceId()))
                    .collect(Collectors.joining(", "))
            );
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public void cancelAllBuffs(boolean softcancel) {
        if (softcancel) {
            effLock.lock();
            chrLock.lock();
            try {
                cancelEffectFromBuffStat(BuffStat.SUMMON);
                cancelEffectFromBuffStat(BuffStat.PUPPET);
                cancelEffectFromBuffStat(BuffStat.COMBO);

                effects.clear();

                for (Integer srcid : new ArrayList<>(buffEffects.keySet())) {
                    removeItemEffectHolder(srcid);
                }
            } finally {
                chrLock.unlock();
                effLock.unlock();
            }
        } else {
            Map<StatEffect, Long> mseBuffs = new LinkedHashMap<>();

            effLock.lock();
            chrLock.lock();
            try {
                for (Entry<Integer, Map<BuffStat, BuffStatValueHolder>> bpl : buffEffects.entrySet()) {
                    for (Entry<BuffStat, BuffStatValueHolder> mbse : bpl.getValue().entrySet()) {
                        mseBuffs.put(mbse.getValue().effect, mbse.getValue().startTime);
                    }
                }
            } finally {
                chrLock.unlock();
                effLock.unlock();
            }

            for (Entry<StatEffect, Long> mse : mseBuffs.entrySet()) {
                cancelEffect(mse.getKey(), false, mse.getValue());
            }
        }
    }

    private void dropBuffStats(List<Pair<BuffStat, BuffStatValueHolder>> effectsToCancel) {
        for (Pair<BuffStat, BuffStatValueHolder> cancelEffectCancelTasks : effectsToCancel) {
            //boolean nestedCancel = false;

            chrLock.lock();
            try {
                /*
                if (buffExpires.get(cancelEffectCancelTasks.getRight().effect.getBuffSourceId()) != null) {
                    nestedCancel = true;
                }*/

                if (cancelEffectCancelTasks.getRight().bestApplied) {
                    fetchBestEffectFromItemEffectHolder(cancelEffectCancelTasks.getLeft());
                }
            } finally {
                chrLock.unlock();
            }

            /*
            if (nestedCancel) {
                this.cancelEffect(cancelEffectCancelTasks.getRight().effect, false, -1, false);
            }*/
        }
    }

    private List<Pair<BuffStat, BuffStatValueHolder>> deregisterBuffStats(Map<BuffStat, BuffStatValueHolder> stats) {
        chrLock.lock();
        try {
            List<Pair<BuffStat, BuffStatValueHolder>> effectsToCancel = new ArrayList<>(stats.size());
            for (Entry<BuffStat, BuffStatValueHolder> stat : stats.entrySet()) {
                int sourceid = stat.getValue().effect.getBuffSourceId();

                if (!buffEffects.containsKey(sourceid)) {
                    buffExpires.remove(sourceid);
                }

                BuffStat mbs = stat.getKey();
                effectsToCancel.add(new Pair<>(mbs, stat.getValue()));

                BuffStatValueHolder mbsvh = effects.get(mbs);
                if (mbsvh != null && mbsvh.effect.getBuffSourceId() == sourceid) {
                    mbsvh.bestApplied = true;
                    effects.remove(mbs);

                    if (mbs == BuffStat.RECOVERY) {
                        if (recoveryTask != null) {
                            recoveryTask.cancel(false);
                            recoveryTask = null;
                        }
                    } else if (mbs == BuffStat.SUMMON || mbs == BuffStat.PUPPET) {
                        int summonId = mbsvh.effect.getSourceId();

                        Summon summon = summons.get(summonId);
                        if (summon != null) {
                            getMap().broadcastMessage(PacketCreator.removeSummon(summon, true), summon.getPosition());
                            getMap().removeMapObject(summon);
                            removeVisibleMapObject(summon);

                            summons.remove(summonId);
                            if (summon.isPuppet()) {
                                map.removePlayerPuppet(this);
                            } else if (summon.getSkill() == DarkKnight.BEHOLDER) {
                                if (beholderHealingSchedule != null) {
                                    beholderHealingSchedule.cancel(false);
                                    beholderHealingSchedule = null;
                                }
                                if (beholderBuffSchedule != null) {
                                    beholderBuffSchedule.cancel(false);
                                    beholderBuffSchedule = null;
                                }
                            }
                        }
                    } else if (mbs == BuffStat.DRAGONBLOOD) {
                        dragonBloodSchedule.cancel(false);
                        dragonBloodSchedule = null;
                    } else if (mbs == BuffStat.HPREC || mbs == BuffStat.MPREC) {
                        if (mbs == BuffStat.HPREC) {
                            extraHpRec = 0;
                        } else {
                            extraMpRec = 0;
                        }

                        if (extraRecoveryTask != null) {
                            extraRecoveryTask.cancel(false);
                            extraRecoveryTask = null;
                        }

                        if (extraHpRec != 0 || extraMpRec != 0) {
                            startExtraTaskInternal(extraHpRec, extraMpRec, extraRecInterval);
                        }
                    }
                }
            }

            return effectsToCancel;
        } finally {
            chrLock.unlock();
        }
    }

    public void cancelEffect(int itemId) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        cancelEffect(ii.getItemEffect(itemId), false, -1);
    }

    public boolean cancelEffect(StatEffect effect, boolean overwrite, long startTime) {
        // 空 effect 防御：客户端 CancelItemEffectHandler 曾发 -skillid（7位技能id被误当道具），
        // getItemEffect(-skillid) 返回 null，原样下沉到 extractCurrentBuffStats 触发
        // NPE: getBuffSourceId() because "effect" is null（out1.log 37 次）。
        // 找不到效果时无可取消，直接返回失败，避免整个 handler 崩溃。
        if (effect == null) {
            return false;
        }
        boolean ret;

        prtLock.lock();
        effLock.lock();
        try {
            ret = cancelEffect(effect, overwrite, startTime, true);
        } finally {
            effLock.unlock();
            prtLock.unlock();
        }

        if (effect.isMagicDoor() && ret) {
            prtLock.lock();
            effLock.lock();
            try {
                if (!hasBuffFromSourceid(Priest.MYSTIC_DOOR)) {
                    Door.attemptRemoveDoor(this);
                }
            } finally {
                effLock.unlock();
                prtLock.unlock();
            }
        }

        return ret;
    }

    private static StatEffect getEffectFromBuffSource(Map<BuffStat, BuffStatValueHolder> buffSource) {
        try {
            return buffSource.entrySet().iterator().next().getValue().effect;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isUpdatingEffect(Set<StatEffect> activeEffects, StatEffect mse) {
        if (mse == null) {
            return false;
        }

        // thanks xinyifly for noticing "Speed Infusion" crashing game when updating buffs during map transition
        boolean active = mse.isActive(this);
        if (active) {
            return !activeEffects.contains(mse);
        } else {
            return activeEffects.contains(mse);
        }
    }

    public void updateActiveEffects() {
        effLock.lock();     // thanks davidlafriniere, maple006, RedHat for pointing a deadlock occurring here
        try {
            Set<BuffStat> updatedBuffs = new LinkedHashSet<>();
            Set<StatEffect> activeEffects = new LinkedHashSet<>();

            for (BuffStatValueHolder mse : effects.values()) {
                activeEffects.add(mse.effect);
            }

            for (Map<BuffStat, BuffStatValueHolder> buff : buffEffects.values()) {
                StatEffect mse = getEffectFromBuffSource(buff);
                if (isUpdatingEffect(activeEffects, mse)) {
                    for (Pair<BuffStat, Integer> p : mse.getStatups()) {
                        updatedBuffs.add(p.getLeft());
                    }
                }
            }

            for (BuffStat mbs : updatedBuffs) {
                effects.remove(mbs);
            }

            updateEffects(updatedBuffs);
        } finally {
            effLock.unlock();
        }
    }

    private void updateEffects(Set<BuffStat> removedStats) {
        effLock.lock();
        chrLock.lock();
        try {
            Set<BuffStat> retrievedStats = new LinkedHashSet<>();

            for (BuffStat mbs : removedStats) {
                fetchBestEffectFromItemEffectHolder(mbs);

                BuffStatValueHolder mbsvh = effects.get(mbs);
                if (mbsvh != null) {
                    for (Pair<BuffStat, Integer> statup : mbsvh.effect.getStatups()) {
                        retrievedStats.add(statup.getLeft());
                    }
                }
            }

            propagateBuffEffectUpdates(new LinkedHashMap<Integer, Pair<StatEffect, Long>>(), retrievedStats, removedStats);
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    private boolean cancelEffect(StatEffect effect, boolean overwrite, long startTime, boolean firstCancel) {
        Set<BuffStat> removedStats = new LinkedHashSet<>();
        dropBuffStats(cancelEffectInternal(effect, overwrite, startTime, removedStats));
        updateLocalStats();
        updateEffects(removedStats);

        return !removedStats.isEmpty();
    }

    private List<Pair<BuffStat, BuffStatValueHolder>> cancelEffectInternal(StatEffect effect, boolean overwrite, long startTime, Set<BuffStat> removedStats) {
        Map<BuffStat, BuffStatValueHolder> buffstats = null;
        BuffStat ombs;
        if (!overwrite) {   // is removing the source effect, meaning every effect from this srcid is being purged
            buffstats = extractCurrentBuffStats(effect);
        } else if ((ombs = getSingletonStatupFromEffect(effect)) != null) {   // removing all effects of a buff having non-shareable buff stat.
            BuffStatValueHolder mbsvh = effects.get(ombs);
            if (mbsvh != null) {
                buffstats = extractCurrentBuffStats(mbsvh.effect);
            }
        }

        if (buffstats == null) {            // all else, is dropping ALL current statups that uses same stats as the given effect
            buffstats = extractLeastRelevantStatEffectsIfFull(effect);
        }

        if (effect.isMapChair()) {
            stopChairTask();
        }

        List<Pair<BuffStat, BuffStatValueHolder>> toCancel = deregisterBuffStats(buffstats);
        if (effect.isMonsterRiding()) {
            this.getClient().getWorldServer().unregisterMountHunger(this);
            this.getMapleMount().setActive(false);
        }

        if (!overwrite) {
            removedStats.addAll(buffstats.keySet());
        }

        return toCancel;
    }

    public void cancelEffectFromBuffStat(BuffStat stat) {
        BuffStatValueHolder effect;

        effLock.lock();
        chrLock.lock();
        try {
            effect = effects.get(stat);
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
        if (effect != null) {
            cancelEffect(effect.effect, false, -1);
        }
    }

    public void cancelBuffStats(BuffStat stat) {
        effLock.lock();
        try {
            List<Pair<Integer, BuffStatValueHolder>> cancelList = new LinkedList<>();

            chrLock.lock();
            try {
                for (Entry<Integer, Map<BuffStat, BuffStatValueHolder>> bel : this.buffEffects.entrySet()) {
                    BuffStatValueHolder beli = bel.getValue().get(stat);
                    if (beli != null) {
                        cancelList.add(new Pair<>(bel.getKey(), beli));
                    }
                }
            } finally {
                chrLock.unlock();
            }

            Map<BuffStat, BuffStatValueHolder> buffStatList = new LinkedHashMap<>();
            for (Pair<Integer, BuffStatValueHolder> p : cancelList) {
                buffStatList.put(stat, p.getRight());
                extractBuffValue(p.getLeft(), stat);
                dropBuffStats(deregisterBuffStats(buffStatList));
            }
        } finally {
            effLock.unlock();
        }

        cancelPlayerBuffs(Collections.singletonList(stat));
    }

    private Map<BuffStat, BuffStatValueHolder> extractCurrentBuffStats(StatEffect effect) {
        chrLock.lock();
        try {
            Map<BuffStat, BuffStatValueHolder> stats = new LinkedHashMap<>();
            Map<BuffStat, BuffStatValueHolder> buffList = buffEffects.remove(effect.getBuffSourceId());

            if (buffList != null) {
                for (Entry<BuffStat, BuffStatValueHolder> stateffect : buffList.entrySet()) {
                    stats.put(stateffect.getKey(), stateffect.getValue());
                    buffEffectsCount.put(stateffect.getKey(), (byte) (buffEffectsCount.get(stateffect.getKey()) - 1));
                }
            }

            return stats;
        } finally {
            chrLock.unlock();
        }
    }

    private Map<BuffStat, BuffStatValueHolder> extractLeastRelevantStatEffectsIfFull(StatEffect effect) {
        Map<BuffStat, BuffStatValueHolder> extractedStatBuffs = new LinkedHashMap<>();

        chrLock.lock();
        try {
            Map<BuffStat, Byte> stats = new LinkedHashMap<>();
            Map<BuffStat, BuffStatValueHolder> minStatBuffs = new LinkedHashMap<>();

            for (Entry<Integer, Map<BuffStat, BuffStatValueHolder>> mbsvhi : buffEffects.entrySet()) {
                for (Entry<BuffStat, BuffStatValueHolder> mbsvhe : mbsvhi.getValue().entrySet()) {
                    BuffStat mbs = mbsvhe.getKey();
                    Byte b = stats.get(mbs);

                    if (b != null) {
                        stats.put(mbs, (byte) (b + 1));
                        if (mbsvhe.getValue().value < minStatBuffs.get(mbs).value) {
                            minStatBuffs.put(mbs, mbsvhe.getValue());
                        }
                    } else {
                        stats.put(mbs, (byte) 1);
                        minStatBuffs.put(mbs, mbsvhe.getValue());
                    }
                }
            }

            Set<BuffStat> effectStatups = new LinkedHashSet<>();
            for (Pair<BuffStat, Integer> efstat : effect.getStatups()) {
                effectStatups.add(efstat.getLeft());
            }

            for (Entry<BuffStat, Byte> it : stats.entrySet()) {
                boolean uniqueBuff = isSingletonStatup(it.getKey());

                if (it.getValue() >= (!uniqueBuff ? GameConfig.getServerByte("max_monitored_buff_stats") : 1) && effectStatups.contains(it.getKey())) {
                    BuffStatValueHolder mbsvh = minStatBuffs.get(it.getKey());

                    Map<BuffStat, BuffStatValueHolder> lpbe = buffEffects.get(mbsvh.effect.getBuffSourceId());
                    lpbe.remove(it.getKey());
                    buffEffectsCount.put(it.getKey(), (byte) (buffEffectsCount.get(it.getKey()) - 1));

                    if (lpbe.isEmpty()) {
                        buffEffects.remove(mbsvh.effect.getBuffSourceId());
                    }
                    extractedStatBuffs.put(it.getKey(), mbsvh);
                }
            }
        } finally {
            chrLock.unlock();
        }

        return extractedStatBuffs;
    }

    private void cancelInactiveBuffStats(Set<BuffStat> retrievedStats, Set<BuffStat> removedStats) {
        List<BuffStat> inactiveStats = new LinkedList<>();
        for (BuffStat mbs : removedStats) {
            if (!retrievedStats.contains(mbs)) {
                inactiveStats.add(mbs);
            }
        }

        if (!inactiveStats.isEmpty()) {
            sendPacket(PacketCreator.cancelBuff(inactiveStats));
            getMap().broadcastMessage(this, PacketCreator.cancelForeignBuff(getId(), inactiveStats), false);
        }
    }

    private static Map<StatEffect, Integer> topologicalSortLeafStatCount(Map<BuffStat, Stack<StatEffect>> buffStack) {
        Map<StatEffect, Integer> leafBuffCount = new LinkedHashMap<>();

        for (Entry<BuffStat, Stack<StatEffect>> e : buffStack.entrySet()) {
            Stack<StatEffect> mseStack = e.getValue();
            if (mseStack.isEmpty()) {
                continue;
            }

            StatEffect mse = mseStack.peek();
            leafBuffCount.merge(mse, 1, Integer::sum);
        }

        return leafBuffCount;
    }

    private static List<StatEffect> topologicalSortRemoveLeafStats(Map<StatEffect, Set<BuffStat>> stackedBuffStats, Map<BuffStat, Stack<StatEffect>> buffStack, Map<StatEffect, Integer> leafStatCount) {
        List<StatEffect> clearedStatEffects = new LinkedList<>();
        Set<BuffStat> clearedStats = new LinkedHashSet<>();

        for (Entry<StatEffect, Integer> e : leafStatCount.entrySet()) {
            StatEffect mse = e.getKey();

            if (stackedBuffStats.get(mse).size() <= e.getValue()) {
                clearedStatEffects.add(mse);
                clearedStats.addAll(stackedBuffStats.get(mse));
            }
        }

        for (BuffStat mbs : clearedStats) {
            StatEffect mse = buffStack.get(mbs).pop();
            stackedBuffStats.get(mse).remove(mbs);
        }

        return clearedStatEffects;
    }

    private static void topologicalSortRebaseLeafStats(Map<StatEffect, Set<BuffStat>> stackedBuffStats, Map<BuffStat, Stack<StatEffect>> buffStack) {
        for (Entry<BuffStat, Stack<StatEffect>> e : buffStack.entrySet()) {
            Stack<StatEffect> mseStack = e.getValue();

            if (!mseStack.isEmpty()) {
                StatEffect mse = mseStack.pop();
                stackedBuffStats.get(mse).remove(e.getKey());
            }
        }
    }

    private static List<StatEffect> topologicalSortEffects(Map<BuffStat, List<Pair<StatEffect, Integer>>> buffEffects) {
        Map<StatEffect, Set<BuffStat>> stackedBuffStats = new LinkedHashMap<>();
        Map<BuffStat, Stack<StatEffect>> buffStack = new LinkedHashMap<>();

        for (Entry<BuffStat, List<Pair<StatEffect, Integer>>> e : buffEffects.entrySet()) {
            BuffStat mbs = e.getKey();

            Stack<StatEffect> mbsStack = new Stack<>();
            buffStack.put(mbs, mbsStack);

            for (Pair<StatEffect, Integer> emse : e.getValue()) {
                StatEffect mse = emse.getLeft();
                mbsStack.push(mse);
                Set<BuffStat> mbsStats = stackedBuffStats.computeIfAbsent(mse, k -> new LinkedHashSet<>());
                mbsStats.add(mbs);
            }
        }

        List<StatEffect> buffList = new LinkedList<>();
        while (true) {
            Map<StatEffect, Integer> leafStatCount = topologicalSortLeafStatCount(buffStack);
            if (leafStatCount.isEmpty()) {
                break;
            }

            List<StatEffect> clearedNodes = topologicalSortRemoveLeafStats(stackedBuffStats, buffStack, leafStatCount);
            if (clearedNodes.isEmpty()) {
                topologicalSortRebaseLeafStats(stackedBuffStats, buffStack);
            } else {
                buffList.addAll(clearedNodes);
            }
        }

        return buffList;
    }

    private static List<StatEffect> sortEffectsList(Map<StatEffect, Integer> updateEffectsList) {
        Map<BuffStat, List<Pair<StatEffect, Integer>>> buffEffects = new LinkedHashMap<>();

        for (Entry<StatEffect, Integer> p : updateEffectsList.entrySet()) {
            StatEffect mse = p.getKey();

            for (Pair<BuffStat, Integer> statup : mse.getStatups()) {
                BuffStat stat = statup.getLeft();
                List<Pair<StatEffect, Integer>> statBuffs = buffEffects.computeIfAbsent(stat, k -> new ArrayList<>());
                statBuffs.add(new Pair<>(mse, statup.getRight()));
            }
        }

        for (Entry<BuffStat, List<Pair<StatEffect, Integer>>> statBuffs : buffEffects.entrySet()) {
            statBuffs.getValue().sort((o1, o2) -> o2.getRight().compareTo(o1.getRight()));
        }

        return topologicalSortEffects(buffEffects);
    }

    private List<Pair<Integer, Pair<StatEffect, Long>>> propagatePriorityBuffEffectUpdates(Set<BuffStat> retrievedStats) {
        List<Pair<Integer, Pair<StatEffect, Long>>> priorityUpdateEffects = new LinkedList<>();
        Map<BuffStatValueHolder, StatEffect> yokeStats = new LinkedHashMap<>();

        // priority buffsources: override buffstats for the client to perceive those as "currently buffed"
        Set<BuffStatValueHolder> mbsvhList = new LinkedHashSet<>(getAllStatups());

        for (BuffStatValueHolder mbsvh : mbsvhList) {
            StatEffect mse = mbsvh.effect;
            int buffSourceId = mse.getBuffSourceId();
            if (isPriorityBuffSourceId(buffSourceId) && !hasActiveBuff(buffSourceId)) {
                for (Pair<BuffStat, Integer> ps : mse.getStatups()) {
                    BuffStat mbs = ps.getLeft();
                    if (retrievedStats.contains(mbs)) {
                        BuffStatValueHolder mbsvhe = effects.get(mbs);

                        // this shouldn't even be null...
                        //if (mbsvh != null) {
                        yokeStats.put(mbsvh, mbsvhe.effect);
                        //}
                    }
                }
            }
        }

        for (Entry<BuffStatValueHolder, StatEffect> e : yokeStats.entrySet()) {
            BuffStatValueHolder mbsvhPriority = e.getKey();
            StatEffect mseActive = e.getValue();

            priorityUpdateEffects.add(new Pair<>(mseActive.getBuffSourceId(), new Pair<>(mbsvhPriority.effect, mbsvhPriority.startTime)));
        }

        return priorityUpdateEffects;
    }

    private void propagateBuffEffectUpdates(Map<Integer, Pair<StatEffect, Long>> retrievedEffects, Set<BuffStat> retrievedStats, Set<BuffStat> removedStats) {
        cancelInactiveBuffStats(retrievedStats, removedStats);
        if (retrievedStats.isEmpty()) {
            return;
        }

        Map<BuffStat, Pair<Integer, StatEffect>> maxBuffValue = new LinkedHashMap<>();
        for (BuffStat mbs : retrievedStats) {
            BuffStatValueHolder mbsvh = effects.get(mbs);
            if (mbsvh != null) {
                retrievedEffects.put(mbsvh.effect.getBuffSourceId(), new Pair<>(mbsvh.effect, mbsvh.startTime));
            }

            maxBuffValue.put(mbs, new Pair<>(Integer.MIN_VALUE, null));
        }

        Map<StatEffect, Integer> updateEffects = new LinkedHashMap<>();

        List<StatEffect> recalcMseList = new LinkedList<>();
        for (Entry<Integer, Pair<StatEffect, Long>> re : retrievedEffects.entrySet()) {
            recalcMseList.add(re.getValue().getLeft());
        }

        boolean mageJob = this.getJobStyle() == Job.MAGICIAN;
        do {
            List<StatEffect> mseList = recalcMseList;
            recalcMseList = new LinkedList<>();

            for (StatEffect mse : mseList) {
                int maxEffectiveStatup = Integer.MIN_VALUE;
                for (Pair<BuffStat, Integer> st : mse.getStatups()) {
                    BuffStat mbs = st.getLeft();

                    boolean relevantStatup = true;
                    if (mbs == BuffStat.WATK) {  // not relevant for mages
                        if (mageJob) {
                            relevantStatup = false;
                        }
                    } else if (mbs == BuffStat.MATK) { // not relevant for non-mages
                        if (!mageJob) {
                            relevantStatup = false;
                        }
                    }

                    Pair<Integer, StatEffect> mbv = maxBuffValue.get(mbs);
                    if (mbv == null) {
                        continue;
                    }

                    if (mbv.getLeft() < st.getRight()) {
                        StatEffect msbe = mbv.getRight();
                        if (msbe != null) {
                            recalcMseList.add(msbe);
                        }

                        maxBuffValue.put(mbs, new Pair<>(st.getRight(), mse));

                        if (relevantStatup) {
                            if (maxEffectiveStatup < st.getRight()) {
                                maxEffectiveStatup = st.getRight();
                            }
                        }
                    }
                }

                updateEffects.put(mse, maxEffectiveStatup);
            }
        } while (!recalcMseList.isEmpty());

        List<StatEffect> updateEffectsList = sortEffectsList(updateEffects);

        List<Pair<Integer, Pair<StatEffect, Long>>> toUpdateEffects = new LinkedList<>();
        for (StatEffect mse : updateEffectsList) {
            toUpdateEffects.add(new Pair<>(mse.getBuffSourceId(), retrievedEffects.get(mse.getBuffSourceId())));
        }

        List<Pair<BuffStat, Integer>> activeStatups = new LinkedList<>();
        for (Pair<Integer, Pair<StatEffect, Long>> lmse : toUpdateEffects) {
            Pair<StatEffect, Long> msel = lmse.getRight();
            activeStatups.addAll(getActiveStatupsFromSourceid(lmse.getLeft()));
            msel.getLeft().updateBuffEffect(this, activeStatups, msel.getRight());
            activeStatups.clear();
        }

        List<Pair<Integer, Pair<StatEffect, Long>>> priorityEffects = propagatePriorityBuffEffectUpdates(retrievedStats);
        for (Pair<Integer, Pair<StatEffect, Long>> lmse : priorityEffects) {
            Pair<StatEffect, Long> msel = lmse.getRight();
            activeStatups.addAll(getActiveStatupsFromSourceid(lmse.getLeft()));
            msel.getLeft().updateBuffEffect(this, activeStatups, msel.getRight());
            activeStatups.clear();
        }

        if (this.isRidingBattleship()) {
            List<Pair<BuffStat, Integer>> statups = new ArrayList<>(1);
            statups.add(new Pair<>(BuffStat.MONSTER_RIDING, 0));
            this.sendPacket(PacketCreator.giveBuff(ItemId.BATTLESHIP, 5221006, statups));
            this.announceBattleshipHp();
        }
    }

    private static BuffStat getSingletonStatupFromEffect(StatEffect mse) {
        for (Pair<BuffStat, Integer> mbs : mse.getStatups()) {
            if (isSingletonStatup(mbs.getLeft())) {
                return mbs.getLeft();
            }
        }

        return null;
    }

    private static boolean isSingletonStatup(BuffStat mbs) {
        return switch (mbs) {           //HPREC and MPREC are supposed to be singleton
            case COUPON_EXP1, COUPON_EXP2, COUPON_EXP3, COUPON_EXP4, COUPON_DRP1, COUPON_DRP2, COUPON_DRP3,
                 MESO_UP_BY_ITEM,
                 ITEM_UP_BY_ITEM, RESPECT_PIMMUNE, RESPECT_MIMMUNE, DEFENSE_ATT, DEFENSE_STATE, WATK, WDEF, MATK, MDEF,
                 ACC, AVOID, SPEED, JUMP -> false;
            default -> true;
        };
    }

    private static boolean isPriorityBuffSourceId(int sourceId) {
        return -ItemId.ROSE_SCENT == sourceId || -ItemId.FREESIA_SCENT == sourceId || -ItemId.LAVENDER_SCENT == sourceId;
    }

    private void addItemEffectHolderCount(BuffStat stat) {
        Byte val = buffEffectsCount.get(stat);
        if (val != null) {
            val = (byte) (val + 1);
        } else {
            val = (byte) 1;
        }

        buffEffectsCount.put(stat, val);
    }

    public void registerEffect(StatEffect effect, long starttime, long expirationtime, boolean isSilent) {
        if (effect.isDragonBlood()) {
            prepareDragonBlood(effect);
        } else if (effect.isBerserk()) {
            checkBerserk(isHidden());
        } else if (effect.isBeholder()) {
            final int beholder = DarkKnight.BEHOLDER;
            if (beholderHealingSchedule != null) {
                beholderHealingSchedule.cancel(false);
            }
            if (beholderBuffSchedule != null) {
                beholderBuffSchedule.cancel(false);
            }
            Skill bHealing = SkillFactory.getSkill(DarkKnight.AURA_OF_BEHOLDER);
            int bHealingLvl = getSkillLevel(bHealing);
            if (bHealingLvl > 0) {
                final StatEffect healEffect = bHealing.getEffect(bHealingLvl);
                int healInterval = (int) SECONDS.toMillis(healEffect.getX());
                beholderHealingSchedule = TimerManager.getInstance().register(() -> {
                    if (awayFromWorld.get()) {
                        return;
                    }

                    addHP(healEffect.getHp());
                    sendPacket(PacketCreator.showOwnBuffEffect(beholder, 2));
                    getMap().broadcastMessage(Character.this, PacketCreator.summonSkill(getId(), beholder, 5), true);
                    getMap().broadcastMessage(Character.this, PacketCreator.showOwnBuffEffect(beholder, 2), false);
                }, healInterval, healInterval);
            }
            Skill bBuff = SkillFactory.getSkill(DarkKnight.HEX_OF_BEHOLDER);
            if (getSkillLevel(bBuff) > 0) {
                final StatEffect buffEffect = bBuff.getEffect(getSkillLevel(bBuff));
                int buffInterval = (int) SECONDS.toMillis(buffEffect.getX());
                beholderBuffSchedule = TimerManager.getInstance().register(() -> {
                    if (awayFromWorld.get()) {
                        return;
                    }

                    buffEffect.applyTo(Character.this);
                    sendPacket(PacketCreator.showOwnBuffEffect(beholder, 2));
                    getMap().broadcastMessage(Character.this, PacketCreator.summonSkill(getId(), beholder, (int) (Math.random() * 3) + 6), true);
                    getMap().broadcastMessage(Character.this, PacketCreator.showBuffEffect(getId(), beholder, 2), false);
                }, buffInterval, buffInterval);
            }
        } else if (effect.isRecovery()) {
            int healInterval = (GameConfig.getServerBoolean("use_ultra_recovery")) ? 2000 : 5000;
            final byte heal = (byte) effect.getX();

            chrLock.lock();
            try {
                if (recoveryTask != null) {
                    recoveryTask.cancel(false);
                }

                recoveryTask = TimerManager.getInstance().register(() -> {
                    if (getBuffSource(BuffStat.RECOVERY) == -1) {
                        chrLock.lock();
                        try {
                            if (recoveryTask != null) {
                                recoveryTask.cancel(false);
                                recoveryTask = null;
                            }
                        } finally {
                            chrLock.unlock();
                        }

                        return;
                    }

                    addHP(heal);
                    sendPacket(PacketCreator.showOwnRecovery(heal));
                    getMap().broadcastMessage(Character.this, PacketCreator.showRecovery(id, heal), false);
                }, healInterval, healInterval);
            } finally {
                chrLock.unlock();
            }
        } else if (effect.getHpRRate() > 0 || effect.getMpRRate() > 0) {
            if (effect.getHpRRate() > 0) {
                extraHpRec = effect.getHpR();
                extraRecInterval = effect.getHpRRate();
            }

            if (effect.getMpRRate() > 0) {
                extraMpRec = effect.getMpR();
                extraRecInterval = effect.getMpRRate();
            }

            chrLock.lock();
            try {
                stopExtraTask();
                startExtraTask(extraHpRec, extraMpRec, extraRecInterval);   // HP & MP sharing the same task holder
            } finally {
                chrLock.unlock();
            }

        } else if (effect.isMapChair()) {
            startChairTask();
        }

        prtLock.lock();
        effLock.lock();
        chrLock.lock();
        try {
            Integer sourceid = effect.getBuffSourceId();
            Map<BuffStat, BuffStatValueHolder> toDeploy;
            Map<BuffStat, BuffStatValueHolder> appliedStatups = new LinkedHashMap<>();

            for (Pair<BuffStat, Integer> ps : effect.getStatups()) {
                appliedStatups.put(ps.getLeft(), new BuffStatValueHolder(effect, starttime, ps.getRight()));
            }

            boolean active = effect.isActive(this);
            if (GameConfig.getServerBoolean("use_buff_most_significant")) {
                toDeploy = new LinkedHashMap<>();
                Map<Integer, Pair<StatEffect, Long>> retrievedEffects = new LinkedHashMap<>();
                Set<BuffStat> retrievedStats = new LinkedHashSet<>();
                for (Entry<BuffStat, BuffStatValueHolder> statup : appliedStatups.entrySet()) {
                    BuffStatValueHolder mbsvh = effects.get(statup.getKey());
                    BuffStatValueHolder statMbsvh = statup.getValue();

                    if (active) {
                        if (mbsvh == null || mbsvh.value < statMbsvh.value || (mbsvh.value == statMbsvh.value && mbsvh.effect.getStatups().size() <= statMbsvh.effect.getStatups().size())) {
                            toDeploy.put(statup.getKey(), statMbsvh);
                        } else {
                            if (!isSingletonStatup(statup.getKey())) {
                                for (Pair<BuffStat, Integer> mbs : mbsvh.effect.getStatups()) {
                                    retrievedStats.add(mbs.getLeft());
                                }
                            }
                        }
                    }

                    addItemEffectHolderCount(statup.getKey());
                }

                // should also propagate update from buffs shared with priority sourceids
                Set<BuffStat> updated = appliedStatups.keySet();
                for (BuffStatValueHolder mbsvh : this.getAllStatups()) {
                    if (isPriorityBuffSourceId(mbsvh.effect.getBuffSourceId())) {
                        for (Pair<BuffStat, Integer> p : mbsvh.effect.getStatups()) {
                            if (updated.contains(p.getLeft())) {
                                retrievedStats.add(p.getLeft());
                            }
                        }
                    }
                }

                if (!isSilent) {
                    addItemEffectHolder(sourceid, expirationtime, appliedStatups);
                    effects.putAll(toDeploy);

                    if (active) {
                        retrievedEffects.put(sourceid, new Pair<>(effect, starttime));
                    }

                    propagateBuffEffectUpdates(retrievedEffects, retrievedStats, new LinkedHashSet<>());
                }
            } else {
                for (Entry<BuffStat, BuffStatValueHolder> statup : appliedStatups.entrySet()) {
                    addItemEffectHolderCount(statup.getKey());
                }

                toDeploy = (active ? appliedStatups : new LinkedHashMap<>());
            }

            addItemEffectHolder(sourceid, expirationtime, appliedStatups);
            effects.putAll(toDeploy);
        } finally {
            chrLock.unlock();
            effLock.unlock();
            prtLock.unlock();
        }

        updateLocalStats();
    }

    private static int getJobMapChair(Job job) {
        return switch (job.getId() / 1000) {
            case 0 -> Beginner.MAP_CHAIR;
            case 1 -> Noblesse.MAP_CHAIR;
            default -> Legend.MAP_CHAIR;
        };
    }

    public boolean unregisterChairBuff() {
        if (!GameConfig.getServerBoolean("use_chair_extra_heal")) {
            return false;
        }

        int skillId = getJobMapChair(job);
        int skillLv = getSkillLevel(skillId);
        if (skillLv > 0) {
            StatEffect mapChairSkill = SkillFactory.getSkill(skillId).getEffect(skillLv);
            return cancelEffect(mapChairSkill, false, -1);
        }

        return false;
    }

    public boolean registerChairBuff() {
        if (!GameConfig.getServerBoolean("use_chair_extra_heal")) {
            return false;
        }

        int skillId = getJobMapChair(job);
        int skillLv = getSkillLevel(skillId);
        if (skillLv > 0) {
            StatEffect mapChairSkill = SkillFactory.getSkill(skillId).getEffect(skillLv);
            mapChairSkill.applyTo(this);
            return true;
        }

        return false;
    }

    public int getChair() {
        return chair.get();
    }

    public String getChalkboard() {
        return this.chalktext;
    }

    public AbstractPlayerInteraction getAbstractPlayerInteraction() {
        return client.getAbstractPlayerInteraction();
    }

    private List<QuestStatus> getQuestValues() {
        synchronized (quests) {
            return new ArrayList<>(quests.values());
        }
    }

    public final List<QuestStatus> getCompletedQuests() {
        List<QuestStatus> ret = new LinkedList<>();
        for (QuestStatus qs : getQuestValues()) {
            if (qs.getStatus().equals(QuestStatus.Status.COMPLETED)) {
                ret.add(qs);
            }
        }

        return Collections.unmodifiableList(ret);
    }

    public List<Ring> getCrushRings() {
        synchronized (crushRings) {
            Collections.sort(crushRings);
            return new ArrayList<>(crushRings);
        }
    }

    public Collection<Door> getDoors() {
        prtLock.lock();
        try {
            return (party != null ? Collections.unmodifiableCollection(party.getDoors().values()) : (pdoor != null ? Collections.singleton(pdoor) : new LinkedHashSet<>()));
        } finally {
            prtLock.unlock();
        }
    }

    public Door getPlayerDoor() {
        prtLock.lock();
        try {
            return pdoor;
        } finally {
            prtLock.unlock();
        }
    }

    public Door getMainTownDoor() {
        for (Door door : getDoors()) {
            if (door.getTownPortal().getId() == 0x80) {
                return door;
            }
        }

        return null;
    }

    public void applyPartyDoor(Door door, boolean partyUpdate) {
        Party chrParty;
        prtLock.lock();
        try {
            if (!partyUpdate) {
                pdoor = door;
            }

            chrParty = getParty();
            if (chrParty != null) {
                chrParty.addDoor(id, door);
            }
        } finally {
            prtLock.unlock();
        }

        silentPartyUpdateInternal(chrParty);
    }

    public Door removePartyDoor(boolean partyUpdate) {
        Door ret = null;
        Party chrParty;

        prtLock.lock();
        try {
            chrParty = getParty();
            if (chrParty != null) {
                chrParty.removeDoor(id);
            }

            if (!partyUpdate) {
                ret = pdoor;
                pdoor = null;
            }
        } finally {
            prtLock.unlock();
        }

        silentPartyUpdateInternal(chrParty);
        return ret;
    }

    private void removePartyDoor(Party formerParty) {    // player is no longer registered at this party
        formerParty.removeDoor(id);
    }

    public EventInstanceManager getEventInstance() {
        evtLock.lock();
        try {
            return eventInstance;
        } finally {
            evtLock.unlock();
        }
    }

    public Marriage getMarriageInstance() {
        return (Marriage) getEventInstance();
    }

    public void resetExcluded(int petId) {
        chrLock.lock();
        try {
            Set<Integer> petExclude = excluded.get(petId);

            if (petExclude != null) {
                petExclude.clear();
            } else {
                excluded.put(petId, new LinkedHashSet<Integer>());
            }
        } finally {
            chrLock.unlock();
        }
    }

    public void addExcluded(int petId, int x) {
        chrLock.lock();
        try {
            excluded.get(petId).add(x);
        } finally {
            chrLock.unlock();
        }
    }

    /**
     * 统一从数据库加载单只宠物的过滤配置，确保召唤时内存状态与数据库保持一致。
     */
    public void loadPetExcludedItems(int petId) {
        List<Integer> excludedItemIds = inventoryService.getPetIgnoreByPetId(petId).stream()
                .map(PetignoresDO::getItemid)
                .filter(Objects::nonNull)
                .toList();
        replacePetExcludedItemsInMemory(petId, excludedItemIds);
    }

    /**
     * 客户端提交过滤设置时，直接按差异增量更新数据库，避免角色保存时再做危险的全量删写。
     */
    public void updatePetExcludedItems(int petId, Set<Integer> newExcludedItems) {
        Set<Integer> currentExcludedItems = getExcludedForPet(petId);
        Set<Integer> normalizedExcludedItems = new LinkedHashSet<>(newExcludedItems);

        Set<Integer> toAdd = new LinkedHashSet<>(normalizedExcludedItems);
        toAdd.removeAll(currentExcludedItems);

        Set<Integer> toRemove = new LinkedHashSet<>(currentExcludedItems);
        toRemove.removeAll(normalizedExcludedItems);

        inventoryService.addPetIgnoreItems(petId, toAdd);
        inventoryService.removePetIgnoreItems(petId, toRemove);
        replacePetExcludedItemsInMemory(petId, normalizedExcludedItems);
    }

    /**
     * 宠物被永久删除时同步清理数据库和角色内存中的过滤配置，避免残留脏数据。
     */
    public void deletePetExcludedData(int petId) {
        inventoryService.deletePetData(petId);
        removeExcluded(petId);
    }

    public Set<Integer> getExcludedForPet(int petId) {
        chrLock.lock();
        try {
            Set<Integer> petExcludedItems = excluded.get(petId);
            if (petExcludedItems == null) {
                return Collections.emptySet();
            }
            return Collections.unmodifiableSet(new LinkedHashSet<>(petExcludedItems));
        } finally {
            chrLock.unlock();
        }
    }

    private void replacePetExcludedItemsInMemory(int petId, Collection<Integer> itemIds) {
        chrLock.lock();
        try {
            excluded.remove(petId);
            if (itemIds != null && !itemIds.isEmpty()) {
                LinkedHashSet<Integer> normalizedItems = itemIds.stream()
                        .filter(Objects::nonNull)
                        .collect(Collectors.toCollection(LinkedHashSet::new));
                if (!normalizedItems.isEmpty()) {
                    excluded.put(petId, normalizedItems);
                }
            }
        } finally {
            chrLock.unlock();
        }
    }

    private void removeExcluded(int petId) {
        chrLock.lock();
        try {
            excluded.remove(petId);
        } finally {
            chrLock.unlock();
        }
    }

    public void commitExcludedItems() {
        exportExcludedItems(client);
    }

    /** 名单跟随宠物唯一编号；即使清空也应覆盖客户端缓存。装备仅控制拾取时是否生效。 */
    public void exportExcludedItems(Client c) {
        if (c == null) return;
        Pet[] active = getPets();
        for (byte slot = 0; slot < active.length; slot++) {
            Pet pet = active[slot];
            if (pet == null || !pet.isSummoned()) continue;
            int petId = pet.getUniqueId();
            c.sendPacket(PacketCreator.loadExceptionList(getId(), petId, slot, new ArrayList<>(getExcludedForPet(petId))));
        }
    }

    public long getExp() {
    	return exp.get();
    }

    public long getGachaExp() {
        return gachaExp.get();
    }

    public boolean hasNoviceExpRate() {
        return GameConfig.getServerBoolean("use_enforce_novice_exp_rate") && isBeginnerJob() && level < 11;
    }

    public float getExpRate() {
        if (hasNoviceExpRate()) {   // base exp rate 1x for early levels idea thanks to Vcoc
            return 1;
        }

        return expRate;
    }

    public float getLevelExpRate() {
        if (hasNoviceExpRate()) return 1; // 新手经验保护

        return 1f + GameConfig.getWorldFloat(getWorld(), "level_exp_rate") * level;
    }

    public float getQuickLevelExpRate() {
        if (hasNoviceExpRate()) return 1; // 新手经验保护

        int quickLv = GameConfig.getWorldInt(getWorld(), "quick_level");
        if (level >= quickLv) return 1;

        return 1f + (quickLv - level) * GameConfig.getWorldFloat(getWorld(), "quick_level_exp_rate");
    }

    public void updateMobExpRate() {
        mobExpRate = getLevelExpRate() * getQuickLevelExpRate();
    }

    public float getMobExpRate() {
        if (mobExpRate <= 0) updateMobExpRate();
        return mobExpRate;
    }

    public int getCouponExpRate() {
        return expCoupon;
    }

    public float getRawExpRate() {
        return expRate / (expCoupon * getWorldServer().getExpRate());
    }

    public int getCouponDropRate() {
        return dropCoupon;
    }

    public float getRawDropRate() {
        return dropRate / (dropCoupon * getWorldServer().getDropRate());
    }

    public float getBossDropRate() {
        World w = getWorldServer();
        return (dropRate / w.getDropRate()) * w.getBossDropRate();
    }

    public int getCouponMesoRate() {
        return mesoCoupon;
    }

    public float getRawMesoRate() {
        return mesoRate / (mesoCoupon * getWorldServer().getMesoRate());
    }

    public float getQuestExpRate() {
        if (hasNoviceExpRate()) {
            return 1;
        }

        World w = getWorldServer();
        return w.getExpRate() * w.getQuestRate();
    }

    public float getQuestMesoRate() {
        World w = getWorldServer();
        return w.getMesoRate() * w.getQuestRate();
    }

    public float getCardRate(int itemid) {
        float rate = 100.0f;

        if (itemid == 0) {
            StatEffect mseMeso = getBuffEffect(BuffStat.MESO_UP_BY_ITEM);
            if (mseMeso != null) {
                rate += mseMeso.getCardRate(mapId, itemid);
            }
        } else {
            StatEffect mseItem = getBuffEffect(BuffStat.ITEM_UP_BY_ITEM);
            if (mseItem != null) {
                rate += mseItem.getCardRate(mapId, itemid);
            }
        }

        return rate / 100;
    }

    public Family getFamily() {
        if (familyEntry != null) {
            return familyEntry.getFamily();
        } else {
            return null;
        }
    }

    public void setFamilyEntry(FamilyEntry entry) {
        if (entry != null) {
            setFamilyId(entry.getFamily().getID());
        }
        this.familyEntry = entry;
    }

    public void setUsedStorage() {
        storageVersion.incrementAndGet();
    }

    public List<Ring> getFriendshipRings() {
        synchronized (friendshipRings) {
            Collections.sort(friendshipRings);
            return new ArrayList<>(friendshipRings);
        }
    }

    public boolean isMale() {
        return getGender() == 0;
    }

    public Guild getGuild() {
        try {
            return Server.getInstance().getGuild(getGuildId(), getWorld(), this);
        } catch (Exception ex) {
            ex.printStackTrace();
            return null;
        }
    }

    public Alliance getAlliance() {
        if (mgc != null) {
            try {
                return Server.getInstance().getAlliance(getGuild().getAllianceId());
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        }

        return null;
    }


    public static int getAccountIdByName(String name) {
        try (Connection con = DatabaseConnection.getConnection()) {
            Integer id = BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> mapper.accountId(name));
            return id == null ? -1 : id;
        } catch (Exception e) {
            e.printStackTrace();
        }
        return -1;
    }

    public static int getIdByName(String name) {
        try (Connection con = DatabaseConnection.getConnection()) {
            Integer id = BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> mapper.characterId(name));
            return id == null ? -1 : id;
        } catch (Exception e) {
            e.printStackTrace();
        }
        return -1;
    }

    public static String getNameById(int id) {
        try (Connection con = DatabaseConnection.getConnection()) {
            return BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> mapper.characterName(id));
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    public Inventory getInventory(InventoryType type) {
        return inventory[type.ordinal()];
    }

    public boolean haveItemWithId(int itemid, boolean checkEquipped) {
        return (inventory[ItemConstants.getInventoryType(itemid).ordinal()].findById(itemid) != null)
                || (checkEquipped && inventory[InventoryType.EQUIPPED.ordinal()].findById(itemid) != null);
    }

    public boolean haveItemEquipped(int itemid) {
        return (inventory[InventoryType.EQUIPPED.ordinal()].findById(itemid) != null);
    }

    public boolean haveWeddingRing() {
        int[] rings = {ItemId.WEDDING_RING_STAR, ItemId.WEDDING_RING_MOONSTONE, ItemId.WEDDING_RING_GOLDEN, ItemId.WEDDING_RING_SILVER};

        for (int ringid : rings) {
            if (haveItemWithId(ringid, true)) {
                return true;
            }
        }

        return false;
    }

    public int getItemQuantity(int itemid, boolean checkEquipped) {
        int count = inventory[ItemConstants.getInventoryType(itemid).ordinal()].countById(itemid);
        if (checkEquipped) {
            count += inventory[InventoryType.EQUIPPED.ordinal()].countById(itemid);
        }
        return count;
    }

    public int getCleanItemQuantity(int itemid, boolean checkEquipped) {
        int count = inventory[ItemConstants.getInventoryType(itemid).ordinal()].countNotOwnedById(itemid);
        if (checkEquipped) {
            count += inventory[InventoryType.EQUIPPED.ordinal()].countNotOwnedById(itemid);
        }
        return count;
    }

    public int getJobType() {
        return job.getId() / 1000;
    }

    public int getFh() {
        Point pos = this.getPosition();
        pos.y -= 6;

        if (map.getFootholds().findBelow(pos) == null) {
            return 0;
        } else {
            return map.getFootholds().findBelow(pos).getY1();
        }
    }

    public int getMapId() {
        if (map != null) {
            return map.getId();
        }
        return mapId;
    }

    public Ring getMarriageRing() {
        return partnerId > 0 ? marriageRing : null;
    }

    public int getMasterLevel(int skill) {
        SkillEntry ret = skills.get(SkillFactory.getSkill(skill));
        if (ret == null) {
            return 0;
        }
        return ret.masterLevel;
    }

    public int getMasterLevel(Skill skill) {
        var entry = skills.get(skill);
        return entry == null ? 0 : entry.masterLevel;
    }

    public int getTotalStr() {
        return localstr;
    }

    public int getTotalDex() {
        return localdex;
    }

    public int getTotalInt() {
        return localint_;
    }

    public int getTotalLuk() {
        return localluk;
    }

    public int getTotalMagic() {
        return localmagic;
    }

    public int getTotalWatk() {
        return localwatk;
    }

    // 等级上限硬性上限：即使 game_config.max_level 误配更大值，也以代码钳制兜底，
    // 防止按现有 1.06 递增曲线时累计经验在 ~3135 级溢出 int64（9.2e18）。
    private static final int MAX_LEVEL_CAP = 3000;

    public int getMaxClassLevel() {
        // 骑士团四转技能已按 192 对齐导入；等级上限与冒险家四转一致取配置/255，
        // 不再硬编码 120（否则四转技能点与等级门槛无法闭环）。
        if (isCygnus()) {
            int maxLevel = GameConfig.getServerInt("max_level");
            int capped = maxLevel > 0 ? maxLevel : 255;
            return Math.min(capped, MAX_LEVEL_CAP);
        }
        // 等级上限支持配置化（如 3000）。未配置 max_level 时回退 255，保持原行为；
        // 配置值无论多大都被钳制到 MAX_LEVEL_CAP，防止运行异常。
        int maxLevel = GameConfig.getServerInt("max_level");
        int capped = maxLevel > 0 ? maxLevel : 255;
        return Math.min(capped, MAX_LEVEL_CAP);
    }

    public int getMaxLevel() {
        if (!GameConfig.getServerBoolean("use_enforce_job_level_range") || isGmJob()) {
            return getMaxClassLevel();
        }

        return GameConstants.getJobMaxLevel(job);
    }

    public long getMeso() {
        return meso.get();
    }

    public void setMeso(long meso) {
        petLock.lock();
        try {
            this.meso.set(meso);
        } finally {
            petLock.unlock();
        }
    }

    public long getMerchantMeso() {
        return merchantmeso;
    }

    public long getMerchantNetMeso() {
        try (Connection con = DatabaseConnection.getConnection()) {
            return FredrickProcessor.netMeso(con, id, merchantmeso, false);
        } catch (SQLException ex) {
            // 查询寄存时间失败时既不能展示原价，也不能按原价结算。
            throw new IllegalStateException(ex);
        }
    }

    public GuildCharacter getMGC() {
        return mgc;
    }

    public void setMGC(GuildCharacter mgc) {
        this.mgc = mgc;
    }

    public PartyCharacter getMPC() {
        if (mpc == null) {
            mpc = new PartyCharacter(this);
        }
        return mpc;
    }

    public void setMPC(PartyCharacter mpc) {
        this.mpc = mpc;
    }

    public void setPlayerAggro(int mobHash) {
        setTargetHpBarHash(mobHash);
        setTargetHpBarTime(System.currentTimeMillis());
    }

    public void resetPlayerAggro() {
        if (getWorldServer().unregisterDisabledServerMessage(id)) {
            client.announceServerMessage();
        }

        setTargetHpBarHash(0);
        setTargetHpBarTime(0);
    }

    public int getMiniGamePoints(MiniGameResult type, boolean omok) {
        if (omok) {
            return switch (type) {
                case WIN -> omokwins;
                case LOSS -> omoklosses;
                default -> omokties;
            };
        } else {
            return switch (type) {
                case WIN -> matchcardwins;
                case LOSS -> matchcardlosses;
                default -> matchcardties;
            };
        }
    }

    public int getMonsterBookCover() {
        return bookCover;
    }

    public int getNoPets() {
        petLock.lock();
        try {
            int ret = 0;
            for (int i = 0; i < 3; i++) {
                if (pets[i] != null) {
                    ret++;
                }
            }
            return ret;
        } finally {
            petLock.unlock();
        }
    }

    public Party getParty() {
        prtLock.lock();
        try {
            return party;
        } finally {
            prtLock.unlock();
        }
    }

    public int getPartyId() {
        prtLock.lock();
        try {
            return (party != null ? party.getId() : -1);
        } finally {
            prtLock.unlock();
        }
    }

    public List<Character> getPartyMembersOnline() {
        List<Character> list = new LinkedList<>();

        prtLock.lock();
        try {
            if (party != null) {
                for (PartyCharacter mpc : party.getMembers()) {
                    Character mc = mpc.getPlayer();
                    if (mc != null) {
                        list.add(mc);
                    }
                }
            }
        } finally {
            prtLock.unlock();
        }

        return list;
    }

    public List<Character> getPartyMembersOnSameMap() {
        List<Character> list = new LinkedList<>();
        int thisMapHash = this.getMap().hashCode();

        prtLock.lock();
        try {
            if (party != null) {
                for (PartyCharacter mpc : party.getMembers()) {
                    Character chr = mpc.getPlayer();
                    if (chr != null) {
                        MapleMap chrMap = chr.getMap();
                        if (chrMap != null && chrMap.hashCode() == thisMapHash && chr.isLoggedInWorld()) {
                            list.add(chr);
                        }
                    }
                }
            }
        } finally {
            prtLock.unlock();
        }

        return list;
    }

    public boolean isPartyMember(Character chr) {
        return isPartyMember(chr.getId());
    }

    public boolean isPartyMember(int cid) {
        prtLock.lock();
        try {
            if (party != null) {
                return party.getMemberById(cid) != null;
            }
        } finally {
            prtLock.unlock();
        }

        return false;
    }

    public void setGMLevel(int level) {
        this.gmLevel = Math.max(Math.min(level, 6), 0);
        whiteChat = gmLevel >= 4;   // thanks ozanrijen for suggesting default white chat
    }

    public void closePartySearchInteractions() {
        this.getWorldServer().getPartySearchCoordinator().unregisterPartyLeader(this);
        if (canRecvPartySearchInvite) {
            this.getWorldServer().getPartySearchCoordinator().detachPlayer(this);
        }
    }

    public void closePlayerInteractions() {
        closeNpcShop();
        closeTrade();
        closePlayerShop();
        closeMiniGame(true);
        closeRPS();
        closeHiredMerchant(false);
        closePlayerMessenger();

        client.closePlayerScriptInteractions();
        resetPlayerAggro();
    }

    public void closeNpcShop() {
        setShop(null);
        // 原生回购 session-only：关店/切图/登出（closePlayerInteractions 链路）时清空回购列表
        clearRepurchaseItems();
    }

    /**
     * 清空 NPC 商店回购列表（session-only 语义，282 Char.java:292）。
     * 供 login / logoff / 关店统一调用；若列表为 null 则一并归一为空列表。
     */
    public void clearRepurchaseItems() {
        if (this.repurchaseItems == null) {
            this.repurchaseItems = new ArrayList<>();
        } else {
            this.repurchaseItems.clear();
        }
    }

    public void closeTrade() {
        Trade.cancelTrade(this, Trade.TradeResult.PARTNER_CANCEL);
    }

    public void closePlayerShop() {
        PlayerShop mps = this.getPlayerShop();
        if (mps == null) {
            return;
        }

        if (mps.isOwner(this)) {
            mps.setOpen(false);
            getWorldServer().unregisterPlayerShop(mps);

            for (PlayerShopItem mpsi : mps.getItems()) {
                if (mpsi.getBundles() >= 2) {
                    Item iItem = mpsi.getItem().copy();
                    iItem.setQuantity((short) (mpsi.getBundles() * iItem.getQuantity()));
                    InventoryManipulator.addFromDrop(this.getClient(), iItem, false);
                } else if (mpsi.isExist()) {
                    InventoryManipulator.addFromDrop(this.getClient(), mpsi.getItem(), true);
                }
            }
            mps.closeShop();
        } else {
            mps.removeVisitor(this);
        }
        this.setPlayerShop(null);
    }

    public void closeMiniGame(boolean forceClose) {
        MiniGame game = this.getMiniGame();
        if (game == null) {
            return;
        }

        if (game.isOwner(this)) {
            game.closeRoom(forceClose);
        } else {
            game.removeVisitor(forceClose, this);
        }
    }

    public void closeHiredMerchant(boolean closeMerchant) {
        HiredMerchant merchant = this.getHiredMerchant();
        if (merchant == null) {
            return;
        }

        if (merchant.isOwner(this) && !merchant.isPublished()) {
            merchant.closeOwnerMerchant(this);
            return;
        }

        if (closeMerchant) {
            if (merchant.isOwner(this) && merchant.getItems().isEmpty()) {
                merchant.forceClose();
            } else {
                merchant.removeVisitor(this);
                this.setHiredMerchant(null);
            }
        } else {
            if (merchant.isOwner(this)) {
                merchant.setOpen(true);
            } else {
                merchant.removeVisitor(this);
            }
            try {
                merchant.saveItems(false);
            } catch (SQLException e) {
                log.error(I18nUtil.getLogMessage("Character.closeHiredMerchant.error1") + "{}", name, e);
            }
        }
    }

    public void closePlayerMessenger() {
        Messenger m = this.getMessenger();
        if (m == null) {
            return;
        }

        World w = getWorldServer();
        w.leaveMessenger(m.getId(), new MessengerCharacter(this, this.getMessengerPosition()));
        this.setMessenger(null);
        this.setMessengerPosition(4);
    }

    public Pet[] getPets() {
        petLock.lock();
        try {
            return Arrays.copyOf(pets, pets.length);
        } finally {
            petLock.unlock();
        }
    }

    public Pet getPet(int index) {
        if (index < 0) {
            return null;
        }

        petLock.lock();
        try {
            return pets[index];
        } finally {
            petLock.unlock();
        }
    }

    public byte getPetIndex(int petId) {
        petLock.lock();
        try {
            for (byte i = 0; i < 3; i++) {
                if (pets[i] != null) {
                    if (pets[i].getUniqueId() == petId) {
                        return i;
                    }
                }
            }
            return -1;
        } finally {
            petLock.unlock();
        }
    }

    public byte getPetIndex(Pet pet) {
        petLock.lock();
        try {
            for (byte i = 0; i < 3; i++) {
                if (pets[i] != null) {
                    if (pets[i].getUniqueId() == pet.getUniqueId()) {
                        return i;
                    }
                }
            }
            return -1;
        } finally {
            petLock.unlock();
        }
    }

    public int getPetEquipItemId(byte petIndex) {
        if (!ItemConstants.isValidPetIndex(petIndex)) {
            return 0;
        }

        Item petEqp = getInventory(InventoryType.EQUIPPED).getItem(ItemConstants.PET_EQUIP_SLOTS.get(petIndex).equip());
        // 换宠或收回后槽内旧装仍保留，个人情报只展示当前宠物可穿的外观。
        if (petEqp == null) return 0;
        Pet pet = getPet(petIndex);
        return pet != null && pet.isSummoned() && !PetTemplateRules.forItem(pet.getItemId()).noPetEquip()
                && EquipCompatibility.isPetEquipCompatible(petEqp.getItemId(), pet.getItemId())
                ? petEqp.getItemId() : 0;
    }

    private boolean acceptsPetGear(byte petIndex) {
        if (!ItemConstants.isValidPetIndex(petIndex)) return false;
        Pet pet = getPet(petIndex);
        return pet == null || !PetTemplateRules.forItem(pet.getItemId()).noPetEquip();
    }

    public boolean hasPetNameTag(byte petIndex) {
        if (!acceptsPetGear(petIndex)) {
            return false;
        }

        return getInventory(InventoryType.EQUIPPED).getItem(ItemConstants.PET_EQUIP_SLOTS.get(petIndex).nameTag()) != null;
    }

    public boolean hasPetChatballoon(byte petIndex) {
        if (!acceptsPetGear(petIndex)) {
            return false;
        }

        return getInventory(InventoryType.EQUIPPED).getItem(ItemConstants.PET_EQUIP_SLOTS.get(petIndex).chatBalloon()) != null;
    }

    public boolean isEquippedMesoMagnet(byte petIndex) {
        if (!acceptsPetGear(petIndex)) {
            return false;
        }

        return getInventory(InventoryType.EQUIPPED).getItem(ItemConstants.PET_EQUIP_SLOTS.get(petIndex).mesoMagnet()) != null;
    }

    public boolean isEquippedItemPouch(byte petIndex) {
        if (!acceptsPetGear(petIndex)) {
            return false;
        }

        return getInventory(InventoryType.EQUIPPED).getItem(ItemConstants.PET_EQUIP_SLOTS.get(petIndex).itemPouch()) != null;
    }

    public boolean isEquippedPetItemIgnore(byte petIndex) {
        if (!acceptsPetGear(petIndex)) {
            return false;
        }

        return getInventory(InventoryType.EQUIPPED).getItem(ItemConstants.PET_EQUIP_SLOTS.get(petIndex).itemIgnore()) != null;
    }

    public final byte getQuestStatus(final int quest) {
        synchronized (quests) {
            QuestStatus mqs = quests.get((short) quest);
            if (mqs != null) {
                return (byte) mqs.getStatus().getId();
            } else {
                return 0;
            }
        }
    }

    public QuestStatus getQuest(final int quest) {
        return getQuest(Quest.getInstance(quest));
    }

    public QuestStatus getQuest(Quest quest) {
        synchronized (quests) {
            short questid = quest.getId();
            QuestStatus qs = quests.get(questid);
            if (qs == null) {
                qs = new QuestStatus(quest, QuestStatus.Status.NOT_STARTED);
                quests.put(questid, qs);
            }
            return qs;
        }
    }

    private void dptClearRuntimeState(boolean sendResetPacket) {
        this.dptTotalDmg = 0L;
        this.dptPlayerView.clear();
        this.dptSkillStats.clear();

        if (sendResetPacket) {
            this.sendPacket(PacketCreator.dptReset());
        }
    }

    private void dptSendFullSnapshot() {
        this.sendPacket(PacketCreator.dptReset());

        for (DptPlayerStat stat : this.dptPlayerView.values()) {
            this.sendPacket(PacketCreator.dptPlayerUpdate(
                    stat.charId,
                    stat.name,
                    stat.jobId,
                    stat.totalDamage
            ));
        }

        for (DptSkillStat stat : this.dptSkillStats.values()) {
            this.sendPacket(PacketCreator.dptSkillUpdate(
                    stat.skillId,
                    dptResolveSkillName(stat.skillId),
                    0L,
                    stat.totalDamage,
                    stat.maxDamage,
                    stat.minDamage == Long.MAX_VALUE ? 0L : stat.minDamage,
                    stat.count
            ));
        }
    }

    // ------------------------------------------------------------------------------------------------
    // 192 原生战斗统计（B2）：开关/清理/归因/组队聚合。独立于 dpt* 伤害榜，禁止改动 dpt 字段与发包。
    // ------------------------------------------------------------------------------------------------

    /**
     * 处理 956 上行 bClear：清空本角色统计运行时（不动 dpt）。
     */
    public void battleStatsClear(String reason) {
        this.battleStatsActive = false;
        this.battleStatsStartMs = 0L;
        this.battleStatsEndMs = 0L;
        this.battleStatsStartField = 0;
        this.battleStatsEndField = 0;
        this.battleStatsExp = 0L;
        this.battleStatsMeso = 0L;
        this.battleStatsKill = 0L;
        this.battleStatsDamage = 0L;
        this.battleStatsSummonDamage = 0L;
        this.battleStatsCritCount = 0L;
        this.battleStatsMissCount = 0L;
        this.battleStatsHitTaken = 0L;
        this.battleStatsAggroDamage = 0L;
        sendPacket(PacketCreator.battleStatsReset());
        log.info(I18nUtil.getLogMessage("BattleStats.clear"), getName(), reason);
    }

    /**
     * 处理 956 上行 bOn：isNew 时从当前时间起新统计，否则若尚未开始则沿用 0 起点。
     * durationSec 来自客户端（原生 Encode2 时长秒），服务端只记录起点，不采信客户端数值口径。
     */
    public void battleStatsOpen(boolean isNew, int durationSec) {
        if (isNew || this.battleStatsStartMs <= 0L) {
            this.battleStatsStartMs = System.currentTimeMillis();
            this.battleStatsExp = 0L;
            this.battleStatsMeso = 0L;
            this.battleStatsKill = 0L;
            this.battleStatsDamage = 0L;
            this.battleStatsSummonDamage = 0L;
            this.battleStatsCritCount = 0L;
            this.battleStatsMissCount = 0L;
            this.battleStatsHitTaken = 0L;
            this.battleStatsAggroDamage = 0L;
        }
        if (this.battleStatsStartField == 0) {
            this.battleStatsStartField = getMapId();
        }
        this.battleStatsActive = true;
        // 开启时立刻下发一次全量队员快照（含自己），便于面板 Start 后拿到 0 值基线。
        battleStatsBroadcastParty();
        log.info(I18nUtil.getLogMessage("BattleStats.open"), getName(), getMapId(), isNew, durationSec);
    }

    /**
     * 处理 956 上行 bOn=0：结束统计并记录结束地图与结束时间。
     */
    public void battleStatsClose(int durationSec) {
        if (!this.battleStatsActive && this.battleStatsStartMs <= 0L) {
            return;
        }
        this.battleStatsActive = false;
        this.battleStatsEndMs = System.currentTimeMillis();
        this.battleStatsEndField = getMapId();
        // 结束态最后再同步一次，确保 End 按钮关闭前面板字段为最终值。
        battleStatsBroadcastParty();
        log.info(I18nUtil.getLogMessage("BattleStats.close"), getName(), durationSec);
    }

    /** 记录怪物击杀分配的「实得经验」（personal+party，已含 MVP/等级差/家族加成），仅怪物击杀路径调用。 */
    public void battleStatsRecordExp(long personalExp, long partyExp) {
        if (!this.battleStatsActive) {
            return;
        }
        long total = personalExp + partyExp;
        if (total <= 0L) {
            return;
        }
        this.battleStatsExp += total;
        log.info(I18nUtil.getLogMessage("BattleStats.exp"), getName(), total, personalExp, partyExp, this.battleStatsExp);
    }

    /** 记录拾取金币增量（仅 mapitem 掉落拾取路径调用，交易/任务/商店不调用）。 */
    public void battleStatsRecordMeso(long amount) {
        if (!this.battleStatsActive || amount <= 0L) {
            return;
        }
        this.battleStatsMeso += amount;
        log.info(I18nUtil.getLogMessage("BattleStats.meso"), getName(), amount, this.battleStatsMeso);
    }

    /** 记录服务端怪物死亡结算的击杀数（不依赖客户端包带 cid）。 */
    // ── 192 全维度统计：采点/读取（供 AbstractDealDamageHandler / SummonDamageHandler / TakeDamageHandler 调用）──
    public boolean isBattleStatsActive() {
        return this.battleStatsActive;
    }

    public void addBattleStatsCritCount() {
        if (this.battleStatsActive) {
            this.battleStatsCritCount += 1L;
        }
    }

    public void addBattleStatsMissCount() {
        if (this.battleStatsActive) {
            this.battleStatsMissCount += 1L;
        }
    }

    public void addBattleStatsSummonDamage(long amount) {
        if (this.battleStatsActive && amount > 0L) {
            this.battleStatsSummonDamage += amount;
        }
    }

    public void addBattleStatsHitTaken() {
        if (this.battleStatsActive) {
            this.battleStatsHitTaken += 1L;
        }
    }

    public void addBattleStatsAggroDamage(long amount) {
        if (this.battleStatsActive && amount > 0L) {
            this.battleStatsAggroDamage += amount;
        }
    }

    public void battleStatsRecordKill(int mobId) {
        if (!this.battleStatsActive) {
            return;
        }
        this.battleStatsKill += 1L;
        log.info(I18nUtil.getLogMessage("BattleStats.kill"), getName(), mobId, this.battleStatsKill);
    }

    /** 时长（秒）：进行中取 now-start，已结束取 end-start；未开启为 0。 */
    private int battleStatsDurationSec() {
        if (this.battleStatsStartMs <= 0L) {
            return 0;
        }
        long end = this.battleStatsActive ? System.currentTimeMillis() : this.battleStatsEndMs;
        if (end <= 0L) {
            end = System.currentTimeMillis();
        }
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, (end - this.battleStatsStartMs) / 1000L));
    }

    /** 切图/换频道/下线统一清理（对齐原生切图重置语义）；保留字段定义，重置为未开启。 */
    private void battleStatsOnLeave(String reason) {
        if (this.battleStatsStartMs > 0L || this.battleStatsActive) {
            battleStatsClear(reason);
        }
    }

    /**
     * B2 组队聚合：按 map.getAllPlayers() 范式取同图队员，逐队员下发个人累计（exp/meso/kill/damage）。
     * 只有开启统计的队员才计入；队伍为空时至少下发自己。下行用独立 0x3BD，不改 DPT_TRACKER。
     */
    public void battleStatsBroadcastParty() {
        if (!this.battleStatsActive) {
            return;
        }

        final MapleMap map = getMap();
        if (map == null) {
            return;
        }

        final int partyId = this.party != null ? this.party.getId() : 0;
        final Collection<Character> mapPlayers = new ArrayList<>(map.getAllPlayers());

        // 先收集本次快照的队员（含自己），再对每个 viewer 下发「全量队员行」。
        // 这样客户端可用 charId 整表覆盖（收到第 1 行前 clear，之后 upsert）。
        final List<Character> rows = new ArrayList<>();
        for (Character member : mapPlayers) {
            if (member == null || !member.battleStatsActive) {
                continue;
            }
            if (partyId != 0) {
                if (member.getParty() == null || member.getParty().getId() != partyId) {
                    continue;
                }
            } else if (member.getId() != getId()) {
                continue;
            }
            rows.add(member);
        }
        if (rows.isEmpty()) {
            return;
        }

        int sent = 0;
        for (Character viewer : rows) {
            if (!viewer.isLoggedInWorld()) {
                continue;
            }
            // 每个 viewer 的时长用 viewer 自己的计时（个人维度），队员行其余字段为各自累计。
            final int durationSec = viewer.battleStatsDurationSec();
            // 192 全维度：先给 viewer 下发其自身的 6 维计数（subtype=2），再下发队员行（subtype=1）。
            viewer.sendPacket(PacketCreator.battleStatsDetailUpdate(
                    viewer.battleStatsSummonDamage,
                    viewer.battleStatsCritCount,
                    viewer.battleStatsMissCount,
                    viewer.battleStatsHitTaken,
                    viewer.battleStatsAggroDamage
            ));
            for (Character member : rows) {
                viewer.sendPacket(PacketCreator.battleStatsPlayerUpdate(
                        member.getId(),
                        member.getName(),
                        member.getJob() != null ? member.getJob().getId() : 0,
                        partyId,
                        member.battleStatsExp,
                        member.battleStatsMeso,
                        member.battleStatsKill,
                        member.battleStatsDamage,
                        durationSec
                ));
            }
            sent += 1;
        }

        log.info(I18nUtil.getLogMessage("BattleStats.broadcast"), getName(), sent);
    }

    public void damageRankOpen() {
        if (this.dptStartMs > 0L && !this.dptActive) {
            this.dptActive = true;
            dptSendFullSnapshot();
            return;
        }

        if (this.dptStartMs == 0L) {
            this.dptStartMs = System.currentTimeMillis();
            this.dptActive = true;
            dptClearRuntimeState(true);
            return;
        }

        dptSendFullSnapshot();
    }

    public void damageRankClose() {
        if (!this.dptActive) {
            return;
        }
        this.dptActive = false;
    }

    public void damageRankReset() {
        this.dptActive = false;
        this.dptStartMs = 0L;
        dptClearRuntimeState(true);
    }

    private void dptRecordObservedPlayerDamage(Character attacker, long dmg) {
        if (!this.dptActive) {
            return;
        }
        if (dmg <= 0L) {
            return;
        }

        DptPlayerStat stat = dptPlayerView.computeIfAbsent(
                attacker.getId(),
                id -> new DptPlayerStat(attacker.getId(), attacker.getName(), attacker.getJob().getId())
        );

        stat.name = attacker.getName();
        stat.jobId = attacker.getJob().getId();
        stat.totalDamage += dmg;
        this.sendPacket(PacketCreator.dptPlayerUpdate(
                stat.charId,
                stat.name,
                stat.jobId,
                stat.totalDamage
        ));
    }

    public void dptOnDamage(int skillId, long dmg) {
        if (dmg <= 0L) {
            return;
        }

        final MapleMap map = this.getMap();
        if (map == null) {
            return;
        }

        final int normalizedSkillId = skillId < 0 ? skillId : Math.max(0, skillId);

        // 192 战斗统计全维度：战斗统计面板打开时也要拿到逐技能明细与 6 维计数，
        // 因此技能明细的采集与下发条件从「仅 dptActive」放宽为「dptActive || battleStatsActive」。
        // dpt 伤害榜开关语义保持原样；战斗统计关闭时行为与改动前逐字节一致。
        final boolean detailActive = this.dptActive || this.battleStatsActive;
        if (this.dptActive) {
            this.dptTotalDmg += dmg;
        }
        if (this.battleStatsActive) {
            this.battleStatsDamage += dmg;
        }

        // dmg 到达此处恒为非负（AbstractDealDamageHandler:388-389 已 Math.abs），
        // 暴击/MISS 在其上游循环用原始 eachd 符号采点（见 applyAttack 的 battleStats 计数）。
        if (detailActive) {
            DptSkillStat stat = dptSkillStats.computeIfAbsent(
                    normalizedSkillId,
                    DptSkillStat::new
            );
            stat.totalDamage += dmg;
            stat.count += 1;
            if (dmg > stat.maxDamage) {
                stat.maxDamage = dmg;
            }
            if (dmg < stat.minDamage) {
                stat.minDamage = dmg;
            }
            this.sendPacket(PacketCreator.dptSkillUpdate(
                    normalizedSkillId,
                    dptResolveSkillName(normalizedSkillId),
                    dmg,
                    stat.totalDamage,
                    stat.maxDamage,
                    stat.minDamage == Long.MAX_VALUE ? 0L : stat.minDamage,
                    stat.count
            ));
            if (this.battleStatsActive) {
                battleStatsBroadcastParty();
            }
        }

        for (Character viewer : map.getAllPlayers()) {
            if (viewer == null) {
                continue;
            }
            viewer.dptRecordObservedPlayerDamage(this, dmg);
        }
    }

    private static String dptResolveSkillName(int skillId) {
        if (skillId == 0) {
            return "Attack";
        }
        return SkillFactory.getSkillName(skillId);
    }

    public final QuestStatus getQuestNAdd(final Quest quest) {
        synchronized (quests) {
            if (!quests.containsKey(quest.getId())) {
                final QuestStatus status = new QuestStatus(quest, QuestStatus.Status.NOT_STARTED);
                quests.put(quest.getId(), status);
                return status;
            }
            return quests.get(quest.getId());
        }
    }

    // Reading an NPC condition must never create or start a quest.
    public String peekQuestFlag(int quest, int key) {
        synchronized (quests) {
            QuestStatus status = quests.get((short) quest);
            return status == null ? "" : status.getProgress(key);
        }
    }

    public final QuestStatus getQuestNoAdd(final Quest quest) {
        synchronized (quests) {
            return quests.get(quest.getId());
        }
    }

    public boolean needQuestItem(int questid, int itemid) {
        if (questid <= 0) { //For non quest items :3
            return true;
        }

        int amountNeeded, questStatus = this.getQuestStatus(questid);
        if (questStatus == 0) {
            amountNeeded = Quest.getInstance(questid).getStartItemAmountNeeded(itemid);
            if (amountNeeded == Integer.MIN_VALUE) {
                return false;
            }
        } else if (questStatus != 1) {
            return false;
        } else {
            amountNeeded = Quest.getInstance(questid).getCompleteItemAmountNeeded(itemid);
            if (amountNeeded == Integer.MAX_VALUE) {
                return true;
            }
        }

        return getInventory(ItemConstants.getInventoryType(itemid)).countById(itemid) < amountNeeded;
    }

    public void clearSavedLocation(SavedLocationType type) {
        savedLocations[type.ordinal()] = null;
    }

    public int peekSavedLocation(String type) {
        SavedLocation sl = savedLocations[SavedLocationType.fromString(type).ordinal()];
        if (sl == null) {
            return -1;
        }
        return sl.getMapId();
    }

    public int getSavedLocation(String type) {
        int m = peekSavedLocation(type);
        clearSavedLocation(SavedLocationType.fromString(type));

        return m;
    }

    public Map<Skill, SkillEntry> getSkills() {
        synchronized (skills) {
            return Collections.unmodifiableMap(new LinkedHashMap<>(skills));
        }
    }

    /** 灵魂充能为角色内存态。武器最多增加 20 点攻魔，技能消耗由对应规则决定。 */
    private final SoulActive soulActive = new SoulActive(VCoreSpecial::skill);
    public SoulActive soulActive() { return soulActive; }

    private final Object soulLock = new Object();
    /** Same lock order as local-stat recalculation. No map or network operations under the locks. */
    public SoulActive.Payment payForSoul(MapleMap field, Equip expected, SoulActive.Rule rule, long epoch) {
        var inventory = getInventory(InventoryType.EQUIPPED);
        effLock.lock();
        chrLock.lock();
        inventory.lockInventory();
        try {
            if (expected == null || rule == null || getMap() != field || !isAlive()
                    || inventory.getItem((short)-11) != expected
                    || SoulActive.equipped(expected, System.currentTimeMillis()) != rule) {
                return SoulActive.Payment.INVALID;
            }
            // Serialize the charge + cooldown commit with field exit and weapon invalidation.
            synchronized (soulActive) {
                if (isChangingMaps() || !soulActive.current(epoch)) return SoulActive.Payment.INVALID;
                if (coolDowns.containsKey(rule.id())) return SoulActive.Payment.COOLING;
                if (!tryConsumeSoul(rule.cost())) return SoulActive.Payment.INSUFFICIENT;
                coolDowns.put(rule.id(), new CooldownValueHolder(rule.id(),
                        Server.getInstance().getCurrentTime(), rule.cooldown() * 1000L));
                return SoulActive.Payment.OK;
            }
        } finally {
            inventory.unlockInventory();
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public boolean tryConsumeSoul(int cost) {
        synchronized (soulLock) {
            if (cost <= 0 || soulCharge < cost) return false;
            soulCharge -= cost;
            return true;
        }
    }

    public void gainSoulCharge(int delta) {
        synchronized (soulLock) {
            if (delta > 0) soulCharge = Math.min(SoulWeaponService.SOUL_CHARGE_MAX, soulCharge + delta);
        }
    }

    private volatile int soulCharge;
    private Equip soulWeapon;
    private SoulWeaponService.SoulOption soulBonus;

    public int getSoulCharge() {
        return soulCharge;
    }

    public void setSoulCharge(int charge) {
        synchronized (soulLock) {
            this.soulCharge = Math.max(0, Math.min(SoulWeaponService.SOUL_CHARGE_MAX, charge));
        }
    }

    /** 2026-11-29 天赋系统：天赋等级缓存（登录加载、学习/升级时更新）。 */
    public Map<Integer, Integer> getTalentLevels() {
        return talentLevels;
    }

    /**
     * 2026-11-29 天赋系统：学习/升级天赋。
     * 写内存缓存 + 落库 + 刷新 CombatStatProfile + 下发 0x175，
     * 使天赋属性经 TalentStatProvider 真实生效（面板与伤害乘区）。
     */
    public void learnTalent(int talentId, int level) {
        talentLevels.put(talentId, level);
        characterService.saveTalent(getId(), talentId, level);
        refreshCombatProfile();
        sendCombatPanelStats();
    }

    public Map<Skill, SkillEntry> getEditableSkills() {
        return skills;
    }

    /** 原始学习等级，避免把 V 核心加成固化为普通 SP。 */
    public int learnedSkillRank(int id) {
        synchronized (skills) {
            for (var entry : skills.entrySet()) {
                if (entry.getKey().getId() == id) return entry.getValue().skillLevel;
            }
            return 0;
        }
    }

    public int getSkillLevel(int skill) {
        int base = 0;
        SkillEntry ret = skills.get(SkillFactory.getSkill(skill));
        if (ret != null) {
            base = ret.skillLevel;
        } else if (HexaMatrixConstants.isSixthJobSkill(skill)) {
            // [TMS282 2026-12-06] 6转 HEXA 技能等级不写入 skills map，存在 HexaMatrixService 静态缓存。
            for (org.gms.client.inventory.HexaSkill hs
                    : org.gms.service.HexaMatrixService.getSkills(getId())) {
                if (hs.getSkillId() == skill) {
                    base = hs.getSkillLevel();
                    break;
                }
            }
        }
        // 2026-12-23 V 矩阵全链路 P0：接入已装备核心的 level + slotExtend 加成（上限 60）。
        return VCoreService.effectiveSkillLevel(getId(), skill, base);
    }

    public byte getSkillLevel(Skill skill) {
        if (skill == null) {
            return 0;
        }
        return (byte) getSkillLevel(skill.getId());
    }

    public long getSkillExpiration(int skill) {
        SkillEntry ret = skills.get(SkillFactory.getSkill(skill));
        if (ret == null) {
            return -1;
        }
        return ret.expiration;
    }

    public long getSkillExpiration(Skill skill) {
        var entry = skills.get(skill);
        return entry == null ? -1 : entry.expiration;
    }

    public int getSlot() {
        return slots;
    }

    public final List<QuestStatus> getStartedQuests() {
        List<QuestStatus> ret = new LinkedList<>();
        for (QuestStatus qs : getQuestValues()) {
            if (QuestStatus.Status.STARTED.equals(qs.getStatus())) {
                ret.add(qs);
            }
        }
        return Collections.unmodifiableList(ret);
    }

    public StatEffect getStatForBuff(BuffStat effect) {
        effLock.lock();
        chrLock.lock();
        try {
            BuffStatValueHolder mbsvh = effects.get(effect);
            if (mbsvh == null) {
                return null;
            }
            return mbsvh.effect;
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public Collection<Summon> getSummonsValues() {
        return summons.values();
    }

    public void clearSummons() {
        summons.clear();
    }

    public Summon getSummonByKey(int id) {
        return summons.get(id);
    }

    public boolean isSummonsEmpty() {
        return summons.isEmpty();
    }

    public boolean containsSummon(Summon summon) {
        return summons.containsValue(summon);
    }

    public MapObject[] getVisibleMapObjects() {
        return visibleMapObjects.toArray(new MapObject[visibleMapObjects.size()]);
    }

    public World getWorldServer() {
        return Server.getInstance().getWorld(world);
    }

    public void giveCoolDowns(final int skillid, long starttime, long length) {
        if (skillid == 5221999) {
            this.battleshipHp = (int) length;
            addCooldown(skillid, 0, length);
        } else {
            long timeNow = Server.getInstance().getCurrentTime();
            int time = (int) ((length + starttime) - timeNow);
            addCooldown(skillid, timeNow, time);
        }
    }

    public int gmLevel() {
        return gmLevel;
    }

    private void guildUpdate() {
        mgc.setLevel(level);
        mgc.setJobId(job.getId());

        if (this.guildId < 1) {
            return;
        }

        try {
            Server.getInstance().memberLevelJobUpdate(this.mgc);
            //Server.getInstance().getGuild(guildid, world, mgc).gainGP(40);
            int allianceId = getGuild().getAllianceId();
            if (allianceId > 0) {
                Server.getInstance().allianceMessage(allianceId, GuildPackets.updateAllianceJobLevel(this), getId(), -1);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void handleEnergyChargeGain() { // to get here energychargelevel has to be > 0
        Skill energycharge = isCygnus() ? SkillFactory.getSkill(ThunderBreaker.ENERGY_CHARGE) : SkillFactory.getSkill(Marauder.ENERGY_CHARGE);
        StatEffect ceffect;
        ceffect = energycharge.getEffect(getSkillLevel(energycharge));
        TimerManager tMan = TimerManager.getInstance();
        if (energyBar < 10000) {
            energyBar += 102;
            if (energyBar > 10000) {
                energyBar = 10000;
            }
            List<Pair<BuffStat, Integer>> stat = Collections.singletonList(new Pair<>(BuffStat.ENERGY_CHARGE, energyBar));
            setBuffedValue(BuffStat.ENERGY_CHARGE, energyBar);
            sendPacket(PacketCreator.giveBuff(energyBar, 0, stat));
            sendPacket(PacketCreator.showOwnBuffEffect(energycharge.getId(), 2));
            getMap().broadcastPacket(this, PacketCreator.showBuffEffect(id, energycharge.getId(), 2));
            getMap().broadcastPacket(this, PacketCreator.giveForeignPirateBuff(id, energycharge.getId(),
                    ceffect.getDuration(), stat));
        }
        if (energyBar >= 10000 && energyBar < 11000) {
            energyBar = 15000;
            final Character chr = this;
            tMan.schedule(() -> {
                energyBar = 0;
                List<Pair<BuffStat, Integer>> stat = Collections.singletonList(new Pair<>(BuffStat.ENERGY_CHARGE, energyBar));
                setBuffedValue(BuffStat.ENERGY_CHARGE, energyBar);
                sendPacket(PacketCreator.giveBuff(energyBar, 0, stat));
                getMap().broadcastPacket(chr, PacketCreator.cancelForeignFirstDebuff(id, ((long) 1) << 50));
            }, ceffect.getDuration());
        }
    }

    public void handleOrbconsume() {
        int skillid = isCygnus() ? DawnWarrior.COMBO : Crusader.COMBO;
        Skill combo = SkillFactory.getSkill(skillid);
        List<Pair<BuffStat, Integer>> stat = Collections.singletonList(new Pair<>(BuffStat.COMBO, 1));
        setBuffedValue(BuffStat.COMBO, 1);
        sendPacket(PacketCreator.giveBuff(skillid, combo.getEffect(getSkillLevel(combo)).getDuration() + (int) ((getBuffedStarttime(BuffStat.COMBO) - System.currentTimeMillis())), stat));
        getMap().broadcastMessage(this, PacketCreator.giveForeignBuff(getId(), stat), false);
    }

    public boolean hasEntered(String script) {
        for (int mapId : entered.keySet()) {
            if (entered.get(mapId).equals(script)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasEntered(String script, int mapId) {
        String e = entered.get(mapId);
        return script.equals(e);
    }

    public void hasGivenFame(Character to) {
        lastfametime = System.currentTimeMillis();
        lastmonthfameids.add(to.getId());
        try (Connection con = DatabaseConnection.getConnection()) {
            BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> mapper.insertFame(getId(), to.getId()));
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public boolean hasMerchant() {
        return hasMerchant;
    }

    public boolean haveItem(int itemid) {
        return getItemQuantity(itemid, ItemConstants.isEquipment(itemid)) > 0;
    }

    public boolean haveCleanItem(int itemid) {
        return getCleanItemQuantity(itemid, ItemConstants.isEquipment(itemid)) > 0;
    }

    public boolean hasEmptySlot(int itemId) {
        return getInventory(ItemConstants.getInventoryType(itemId)).getNextFreeSlot() > -1;
    }

    public boolean hasEmptySlot(byte invType) {
        return getInventory(InventoryType.getByType(invType)).getNextFreeSlot() > -1;
    }

    public void increaseGuildCapacity() {
        int cost = Guild.getIncreaseGuildCost(getGuild().getCapacity());

        if (getMeso() < cost) {
            dropMessage(1, I18nUtil.getMessage("Character.increaseGuildCapacity.message1"));
            return;
        }

        if (Server.getInstance().increaseGuildCapacity(guildId)) {
            gainMeso(-cost, true, false, true);
        } else {
            dropMessage(1, I18nUtil.getMessage("Character.increaseGuildCapacity.message2"));
        }
    }

    private static String getTimeRemaining(long timeLeft) {
        int seconds = (int) Math.floor((double) timeLeft / SECONDS.toMillis(1)) % 60;
        int minutes = (int) Math.floor((double) timeLeft / MINUTES.toMillis(1)) % 60;

        return (minutes > 0 ? (String.format("%02d", minutes) + " minutes, ") : "") + String.format("%02d", seconds) + " seconds";
    }

    public boolean isBuffFrom(BuffStat stat, Skill skill) {
        effLock.lock();
        chrLock.lock();
        try {
            BuffStatValueHolder mbsvh = effects.get(stat);
            if (mbsvh == null) {
                return false;
            }
            return mbsvh.effect.isSkill() && mbsvh.effect.getSourceId() == skill.getId();
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public boolean isGmJob() {
        int jn = job.getJobNiche();
        return jn >= 8 && jn <= 9;
    }

    public boolean isCygnus() {
        return getJobType() == 1;
    }

    public boolean isAran() {
        return job != Job.WIND_ARCHER_BEGINNER && job.getId() >= 2000 && job.getId() <= 2112;
    }

    // 与灵魂收藏、药剂罐一样借用独立负号，不依赖可能被出生脚本改写的地图或活动任务。
    private static final short PATHFINDER_AREA = -28212;
    private static final String PATHFINDER_ORIGIN = "pathfinder";

    public boolean isPathfinderBeginner() {
        return job == Job.BEGINNER && PATHFINDER_ORIGIN.equals(area_info.get(PATHFINDER_AREA));
    }

    private static final short CANNONEER_AREA = -28211;
    private static final String CANNONEER_ORIGIN = "cannoneer";

    public boolean isCannoneerBeginner() {
        return job == Job.BEGINNER && CANNONEER_ORIGIN.equals(area_info.get(CANNONEER_AREA));
    }

    public boolean isBeginnerJob() {
        return (job.getId() == 0 || job.getId() == 1000 || job.getId() == 2000 || job.getId() == 2001 || job == Job.WIND_ARCHER_BEGINNER);
    }

    public boolean isGM() {
        return gmLevel > 1;
    }

    public boolean isMapObjectVisible(MapObject mo) {
        return visibleMapObjects.contains(mo);
    }

    public boolean isPartyLeader() {
        prtLock.lock();
        try {
            Party party = getParty();
            return party != null && party.getLeaderId() == getId();
        } finally {
            prtLock.unlock();
        }
    }

    public boolean isGuildLeader() {    // true on guild master or jr. master
        return guildId > 0 && guildRank < 3;
    }

    public boolean attemptCatchFish(int baitLevel) {
        return GameConfig.getServerBoolean("use_fishing_system") && MapId.isFishingArea(mapId) &&
                this.getPosition().getY() > 0 &&
                ItemConstants.isFishingChair(chair.get()) &&
                this.getWorldServer().registerFisherPlayer(this, baitLevel);
    }

    public void leaveMap() {
        releaseControlledMonsters();
        visibleMapObjects.clear();
        setChair(-1);
        if (hpDecreaseTask != null) {
            hpDecreaseTask.cancel(false);
        }

        AriantColiseum arena = this.getAriantColiseum();
        if (arena != null) {
            arena.leaveArena(this);
        }
    }

    private int getChangedJobSp(Job newJob) {
        int curSp = getUsedSp(newJob) + getJobRemainingSp(newJob);
        int spGain = 0;
        int expectedSp = getJobLevelSp(level - 10, newJob, GameConstants.getJobBranch(newJob));
        if (curSp < expectedSp) {
            spGain += (expectedSp - curSp);
        }

        return getSpGain(spGain, curSp, newJob);
    }

    private int getUsedSp(Job job) {
        int jobId = job.getId();
        int spUsed = 0;

        for (Entry<Skill, SkillEntry> s : this.getSkills().entrySet()) {
            Skill skill = s.getKey();
            if (Job.isMercedes(jobId) && !MercedesTraining.ordinary(skill.getId())) continue;
            if (Job.isPathfinder(jobId) && !PathfinderTraining.ordinary(skill.getId())) continue;
            if (skill.getId() == CannoneerTraining.COMPANION
                    || CannoneerTraining.unlockLevel(skill.getId()) != 0) continue;
            if (GameConstants.isInJobTree(skill.getId(), jobId) && !skill.isBeginnerSkill()) {
                spUsed += s.getValue().skillLevel;
            }
        }

        return spUsed;
    }

    private int getJobLevelSp(int level, Job job, int jobBranch) {
        if (Job.getJobStyleInternal(job.getId(), (byte) 0x40) == Job.MAGICIAN) {
            level += 2;  // starts earlier, level 8
        }

        return 3 * level + GameConstants.getChangeJobSpUpgrade(jobBranch);
    }

    private int getJobMaxSp(Job job) {
        int jobBranch = GameConstants.getJobBranch(job);
        int jobRange = GameConstants.getJobUpgradeLevelRange(jobBranch);
        return getJobLevelSp(jobRange, job, jobBranch);
    }

    private int getJobRemainingSp(Job job) {
        int skillBook = GameConstants.getSkillBook(job.getId());

        int ret = 0;
        for (int i = 0; i <= skillBook; i++) {
            ret += this.getRemainingSp(i);
        }

        return ret;
    }

    private int getSpGain(int spGain, Job job) {
        int curSp = getUsedSp(job) + getJobRemainingSp(job);
        return getSpGain(spGain, curSp, job);
    }

    private int getSpGain(int spGain, int curSp, Job job) {
        int maxSp = getJobMaxSp(job);
        return Math.min(spGain, maxSp - curSp);
    }

    private void levelUpGainSp() {
        if (GameConstants.getJobBranch(job) == 0) {
            return;
        }

        int spGain = GameConfig.getServerInt("level_up_sp_gain");
        if (GameConfig.getServerBoolean("use_enforce_job_sp_range") && !GameConstants.hasSPTable(job)) {
            spGain = getSpGain(spGain, job);
        }

        if (spGain > 0) {
            gainSp(spGain, GameConstants.getSkillBook(job.getId()), true);
        }
    }

    public synchronized void levelUp(boolean takeexp) {
        levelUp(takeexp, Runnable::run);
    }

    /** Only notifications to other players may wait for a receipt. Character changes must be saved first. */
    public synchronized void levelUp(boolean takeexp, java.util.function.Consumer<Runnable> afterCommit) {
        java.util.Objects.requireNonNull(afterCommit);
        Skill improvingMaxHP = null;
        Skill improvingMaxMP = null;
        int improvingMaxHPLevel = 0;
        int improvingMaxMPLevel = 0;

        boolean isBeginner = isBeginnerJob();
        if (GameConfig.getServerBoolean("use_auto_assign_starters_ap") && isBeginner && level < 11) {
            effLock.lock();
            statWlock.lock();
            try {
                gainAp(5, true);

                int str = 0, dex = 0;
                if (level < 6) {
                    str += 5;
                } else {
                    str += 4;
                    dex += 1;
                }

                assignStrDexIntLuk(str, dex, 0, 0);
            } finally {
                statWlock.unlock();
                effLock.unlock();
            }
        } else {
            int remainingAp = GameConfig.getServerInt("level_up_ap_gain");

            if (isCygnus()) {
                if (level > 10) {
                    if (level <= 17) {
                        remainingAp += 2;
                    } else if (level < 77) {
                        remainingAp++;
                    }
                }
            }

            gainAp(remainingAp, true);
        }

        int addhp = 0, addmp = 0;
        if (isBeginner) {
            addhp += Randomizer.rand(12, 16);
            addmp += Randomizer.rand(10, 12);
        } else if (job.isA(Job.WARRIOR) || job.isA(Job.DAWNWARRIOR1)) {
            improvingMaxHP = isCygnus() ? SkillFactory.getSkill(DawnWarrior.MAX_HP_INCREASE) : SkillFactory.getSkill(Warrior.IMPROVED_MAXHP);
            if (job.isA(Job.CRUSADER)) {
                improvingMaxMP = SkillFactory.getSkill(1210000);
            } else if (job.isA(Job.DAWNWARRIOR2)) {
                improvingMaxMP = SkillFactory.getSkill(11110000);
            }
            improvingMaxHPLevel = getSkillLevel(improvingMaxHP);
            addhp += Randomizer.rand(24, 28);
            addmp += Randomizer.rand(4, 6);
        } else if (job.isA(Job.MAGICIAN) || job.isA(Job.BLAZEWIZARD1)) {
            improvingMaxMP = isCygnus() ? SkillFactory.getSkill(BlazeWizard.INCREASING_MAX_MP) : SkillFactory.getSkill(Magician.IMPROVED_MAX_MP_INCREASE);
            improvingMaxMPLevel = getSkillLevel(improvingMaxMP);
            addhp += Randomizer.rand(10, 14);
            addmp += Randomizer.rand(22, 24);
        } else if (job.isA(Job.BOWMAN) || job.isA(Job.THIEF) || (job.getId() > 1299 && job.getId() < 1500)) {
            addhp += Randomizer.rand(20, 24);
            addmp += Randomizer.rand(14, 16);
        } else if (job.isA(Job.GM)) {
            addhp += 30000;
            addmp += 30000;
        } else if (job.isA(Job.PIRATE) || job.isA(Job.THUNDERBREAKER1)) {
            improvingMaxHP = isCygnus() ? SkillFactory.getSkill(ThunderBreaker.IMPROVE_MAX_HP) : SkillFactory.getSkill(Brawler.IMPROVE_MAX_HP);
            improvingMaxHPLevel = getSkillLevel(improvingMaxHP);
            addhp += Randomizer.rand(22, 28);
            addmp += Randomizer.rand(18, 23);
        } else if (job.isA(Job.ARAN1)) {
            addhp += Randomizer.rand(44, 48);
            int aids = Randomizer.rand(4, 8);
            addmp += aids + (int) Math.floor(aids * 0.1);
        }
        if (improvingMaxHPLevel > 0 && (job.isA(Job.WARRIOR) || job.isA(Job.PIRATE) || job.isA(Job.DAWNWARRIOR1) || job.isA(Job.THUNDERBREAKER1))) {
            addhp += improvingMaxHP.getEffect(improvingMaxHPLevel).getX();
        }
        if (improvingMaxMPLevel > 0 && (job.isA(Job.MAGICIAN) || job.isA(Job.CRUSADER) || job.isA(Job.BLAZEWIZARD1))) {
            addmp += improvingMaxMP.getEffect(improvingMaxMPLevel).getX();
        }

        if (GameConfig.getServerBoolean("use_randomize_hpmp_gain")) {
            if (getJobStyle() == Job.MAGICIAN) {
                addmp += localint_ / 20;
            } else {
                addmp += localint_ / 10;
            }
        }

        addMaxMPMaxHP(addhp, addmp, true);

        if (takeexp) {
            exp.addAndGet(-ExpTable.getExpNeededForLevel(level));
            if (exp.get() < 0) {
                exp.set(0);
            }
        }

        level++;
        if (job == Job.MERCEDES4 && (level == 140 || level == 160 || level == 190)) {
            refreshMercedesSkills(true);
        }
        if (job == Job.PATHFINDER4 && (level == 140 || level == 160 || level == 190)) {
            refreshPathfinderSkills(true);
        }
        if (job == Job.CANNONEER4 && (level == 140 || level == 160 || level == 190)) {
            refreshCannoneerSkills(true);
        }
        if (level >= getMaxClassLevel()) {
            exp.set(0);

            int maxClassLevel = getMaxClassLevel();
            if (level == maxClassLevel) {
                if (!this.isGM()) {
                    afterCommit.accept(() -> {
                        if (GameConfig.getServerBoolean("playernpc_auto_deploy")) {
                            ThreadManager.getInstance().newTask(() -> PlayerNPC.spawnPlayerNPC(GameConstants.getHallOfFameMapid(job), Character.this));
                        }

                        final String names = (getMedalText() + name);
                        getWorldServer().broadcastPacket(PacketCreator.serverNotice(6, String.format(ServerConstants.LEVEL_200, names, maxClassLevel, names)));
                    });
                }
            }

            level = maxClassLevel; //To prevent levels past the maximum
        }

        levelUpGainSp();

        effLock.lock();
        statWlock.lock();
        try {
            recalcLocalStats();
            changeHpMp(localMaxHp, localMaxMp, true);

            List<Pair<Stat, Number>> statup = new ArrayList<>(10);
            statup.add(new Pair<Stat, Number>(Stat.AVAILABLEAP, remainingAp));
            statup.add(new Pair<Stat, Number>(Stat.AVAILABLESP, remainingSp[GameConstants.getSkillBook(job.getId())]));
            statup.add(new Pair<Stat, Number>(Stat.HP, hp));
            statup.add(new Pair<Stat, Number>(Stat.MP, mp));
            statup.add(new Pair<Stat, Number>(Stat.EXP, exp.get()));
            statup.add(new Pair<Stat, Number>(Stat.LEVEL, level));
            statup.add(new Pair<Stat, Number>(Stat.MAXHP, clientMaxHp));
            statup.add(new Pair<Stat, Number>(Stat.MAXMP, clientMaxMp));
            statup.add(new Pair<Stat, Number>(Stat.STR, attrStr));
            statup.add(new Pair<Stat, Number>(Stat.DEX, attrDex));

            sendPacket(PacketCreator.updatePlayerStats(statup, true, this));
        } finally {
            statWlock.unlock();
            effLock.unlock();
        }

        afterCommit.accept(() -> {
            getMap().broadcastMessage(this, PacketCreator.showForeignEffect(getId(), 0), false);
            setMPC(new PartyCharacter(this));
            silentPartyUpdate();

            if (this.guildId > 0) {
                getGuild().broadcast(PacketCreator.levelUpMessage(2, level, name), this.getId());
            }
        });

        if (level % 20 == 0) {
            if (GameConfig.getServerBoolean("use_add_slots_by_level")) {
                if (!isGM()) {
                    for (byte i = 1; i < 5; i++) {
                        gainSlots(i, 4, true);
                    }

                    this.yellowMessage(I18nUtil.getMessage("Character.levelUp.USE_ADD_SLOTS_BY_LEVEL", level));
                }
            }
            if (GameConfig.getServerBoolean("use_add_rates_by_level")) { //For the rate upgrade
                revertLastPlayerRates();
                setPlayerRates();
                this.yellowMessage(I18nUtil.getMessage("Character.levelUp.USE_ADD_RATES_BY_LEVEL", level));
            }
        }

        if (GameConfig.getServerBoolean("use_perfect_pitch") && level >= 30) {
            //milestones?
            if (InventoryManipulator.checkSpace(client, ItemId.PERFECT_PITCH, (short) 1, "")) {
                InventoryManipulator.addById(client, ItemId.PERFECT_PITCH, (short) 1, "", -1);
            }
        } else if (level == 10) {
            ThreadManager.getInstance().newTask(() -> {
                if (leaveParty()) {
                    showHint(I18nUtil.getMessage("Character.levelUp.LeaveStarterParty"));
                }
            });
        }

        afterCommit.accept(() -> {
            guildUpdate();

            FamilyEntry familyEntry = getFamilyEntry();
            if (familyEntry != null) {
                familyEntry.giveReputationToSenior(GameConfig.getServerInt("family_rep_per_level_up"), true);
                FamilyEntry senior = familyEntry.getSenior();
                if (senior != null) { //only send the message to direct senior
                    Character seniorChr = senior.getChr();
                    if (seniorChr != null) {
                        seniorChr.sendPacket(PacketCreator.levelUpMessage(1, level, getName()));
                    }
                }
            }
        });

        updateMobExpRate();
    }

    public boolean leaveParty() {
        Party party;
        boolean partyLeader;

        prtLock.lock();
        try {
            party = getParty();
            partyLeader = isPartyLeader();
        } finally {
            prtLock.unlock();
        }

        if (party != null) {
            if (partyLeader) {
                party.assignNewLeader(client);
            }
            Party.leaveParty(party, client);

            return true;
        } else {
            return false;
        }
    }

    public void setPlayerRates() {
        applySavedRateOrElse("expRate", () -> this.expRate *= GameConstants.getPlayerBonusExpRate(this.level / 20));
        applySavedRateOrElse("mesoRate", () -> this.mesoRate *= GameConstants.getPlayerBonusMesoRate(this.level / 20));
        applySavedRateOrElse("dropRate", () -> this.dropRate *= GameConstants.getPlayerBonusDropRate(this.level / 20));
    }

    public void revertLastPlayerRates() {
        this.expRate /= GameConstants.getPlayerBonusExpRate((this.level - 1) / 20);
        this.mesoRate /= GameConstants.getPlayerBonusMesoRate((this.level - 1) / 20);
        this.dropRate /= GameConstants.getPlayerBonusDropRate((this.level - 1) / 20);
    }

    public void revertPlayerRates() {
        this.expRate /= GameConstants.getPlayerBonusExpRate(this.level / 20);
        this.mesoRate /= GameConstants.getPlayerBonusMesoRate(this.level / 20);
        this.dropRate /= GameConstants.getPlayerBonusDropRate(this.level / 20);
    }

    public void setWorldRates() {
        World worldz = getWorldServer();
        applySavedRateOrElse("expRate", () -> this.expRate *= worldz.getExpRate());
        applySavedRateOrElse("mesoRate", () -> this.mesoRate *= worldz.getMesoRate());
        applySavedRateOrElse("dropRate", () -> this.dropRate *= worldz.getDropRate());
    }

    public void revertWorldRates() {
        World worldz = getWorldServer();
        this.expRate /= worldz.getExpRate();
        this.mesoRate /= worldz.getMesoRate();
        this.dropRate /= worldz.getDropRate();
    }

    private void applySavedRateOrElse(String type, Runnable runnable) {
        ExtendValueDO extendValueDO = ExtendUtil.getExtendValue(String.valueOf(id), ExtendType.CHARACTER_EXTEND.getType(), type);

        if (extendValueDO == null) {
            runnable.run();
            return;
        }
        float savedRateValue = Float.parseFloat(extendValueDO.getExtendValue());
        switch (type) {
            case "expRate" -> this.expRate = savedRateValue;
            case "mesoRate" -> this.mesoRate = savedRateValue;
            case "dropRate" -> this.dropRate = savedRateValue;
        }
    }

    public void setCouponRates() {
        List<Integer> couponEffects;

        Collection<Item> cashItems = this.getInventory(InventoryType.CASH).list();
        chrLock.lock();
        try {
            setActiveCoupons(cashItems);
            couponEffects = activateCouponsEffects();
        } finally {
            chrLock.unlock();
        }

        for (Integer couponId : couponEffects) {
            commitBuffCoupon(couponId);
        }
    }

    private void revertCouponRates() {
        revertCouponsEffects();
    }

    public void updateCouponRates() {
        Inventory cashInv = this.getInventory(InventoryType.CASH);
        if (cashInv == null) {
            return;
        }

        effLock.lock();
        chrLock.lock();
        cashInv.lockInventory();
        try {
            revertCouponRates();
            setCouponRates();
        } finally {
            cashInv.unlockInventory();
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public void resetPlayerRates() {
        expRate = 1;
        mesoRate = 1;
        dropRate = 1;

        expCoupon = 1;
        mesoCoupon = 1;
        dropCoupon = 1;
    }

    private int getCouponMultiplier(int couponId) {
        return activeCouponRates.get(couponId);
    }

    private void setExpCouponRate(int couponId, int couponQty) {
        this.expCoupon *= (getCouponMultiplier(couponId) * couponQty);
    }

    private void setDropCouponRate(int couponId, int couponQty) {
        this.dropCoupon *= (getCouponMultiplier(couponId) * couponQty);
        this.mesoCoupon *= (getCouponMultiplier(couponId) * couponQty);
    }

    private void revertCouponsEffects() {
        dispelBuffCoupons();

        this.expRate /= this.expCoupon;
        this.dropRate /= this.dropCoupon;
        this.mesoRate /= this.mesoCoupon;

        this.expCoupon = 1;
        this.dropCoupon = 1;
        this.mesoCoupon = 1;
    }

    private List<Integer> activateCouponsEffects() {
        List<Integer> toCommitEffect = new LinkedList<>();

        if (GameConfig.getServerBoolean("use_stack_coupon_rates")) {
            for (Entry<Integer, Integer> coupon : activeCoupons.entrySet()) {
                int couponId = coupon.getKey();
                int couponQty = coupon.getValue();

                toCommitEffect.add(couponId);

                if (ItemConstants.isExpCoupon(couponId)) {
                    setExpCouponRate(couponId, couponQty);
                } else {
                    setDropCouponRate(couponId, couponQty);
                }
            }
        } else {
            int maxExpRate = 1, maxDropRate = 1, maxExpCouponId = -1, maxDropCouponId = -1;

            for (Entry<Integer, Integer> coupon : activeCoupons.entrySet()) {
                int couponId = coupon.getKey();

                if (ItemConstants.isExpCoupon(couponId)) {
                    if (maxExpRate < getCouponMultiplier(couponId)) {
                        maxExpCouponId = couponId;
                        maxExpRate = getCouponMultiplier(couponId);
                    }
                } else {
                    if (maxDropRate < getCouponMultiplier(couponId)) {
                        maxDropCouponId = couponId;
                        maxDropRate = getCouponMultiplier(couponId);
                    }
                }
            }

            if (maxExpCouponId > -1) {
                toCommitEffect.add(maxExpCouponId);
            }
            if (maxDropCouponId > -1) {
                toCommitEffect.add(maxDropCouponId);
            }

            this.expCoupon = maxExpRate;
            this.dropCoupon = maxDropRate;
            this.mesoCoupon = maxDropRate;
        }

        this.expRate *= this.expCoupon;
        this.dropRate *= this.dropCoupon;
        this.mesoRate *= this.mesoCoupon;

        return toCommitEffect;
    }

    private void setActiveCoupons(Collection<Item> cashItems) {
        activeCoupons.clear();
        activeCouponRates.clear();

        Map<Integer, Integer> coupons = Server.getInstance().getCouponRates();
        List<Integer> active = Server.getInstance().getActiveCoupons();

        for (Item it : cashItems) {
            if (ItemConstants.isRateCoupon(it.getItemId()) && active.contains(it.getItemId())) {
                Integer count = activeCoupons.get(it.getItemId());

                if (count != null) {
                    activeCoupons.put(it.getItemId(), count + 1);
                } else {
                    activeCoupons.put(it.getItemId(), 1);
                    activeCouponRates.put(it.getItemId(), coupons.get(it.getItemId()));
                }
            }
        }
    }

    private void commitBuffCoupon(int couponid) {
        if (!GameConfig.getServerBoolean("show_coupon_buff")) {
            return;
        }
        if (!isLoggedIn() || getCashShop().isOpened()) {
            return;
        }

        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        StatEffect mse = ii.getItemEffect(couponid);
        mse.applyTo(this);
    }

    public void dispelBuffCoupons() {
        List<BuffStatValueHolder> allBuffs = getAllStatups();

        for (BuffStatValueHolder mbsvh : allBuffs) {
            if (ItemConstants.isRateCoupon(mbsvh.effect.getSourceId())) {
                cancelEffect(mbsvh.effect, false, mbsvh.startTime);
            }
        }
    }

    public Set<Integer> getActiveCoupons() {
        chrLock.lock();
        try {
            return Collections.unmodifiableSet(activeCoupons.keySet());
        } finally {
            chrLock.unlock();
        }
    }

    public void addPlayerRing(Ring ring) {
        int ringItemId = ring.getItemId();
        if (ItemId.isWeddingRing(ringItemId)) {
            this.marriageRing = ring;
        } else if (ring.getItemId() > 1112012) {
            synchronized (friendshipRings) {
                this.friendshipRings.add(ring);
            }
        } else {
            synchronized (crushRings) {
                this.crushRings.add(ring);
            }
        }
    }

    public static Character loadCharacterEntryFromDB(org.gms.dao.model.StoreRow rs, List<Item> equipped) {
        Character ret = new Character();

        try {
            ret.accountId = rs.getInt("accountid");
            ret.id = rs.getInt("id");
            ret.name = rs.getString("name");
            ret.gender = rs.getInt("gender");
            ret.skinColor = SkinColor.getById(rs.getInt("skincolor"));
            ret.face = rs.getInt("face");
            ret.hair = rs.getInt("hair");

            // skipping pets, probably unneeded here

            ret.level = rs.getInt("level");
            ret.job = Job.getById(rs.getInt("job"));
            ret.attrStr = rs.getInt("str");
            ret.attrDex = rs.getInt("dex");
            ret.attrInt = rs.getInt("int");
            ret.attrLuk = rs.getInt("luk");
            ret.hp = rs.getInt("hp");
            ret.setMaxHp(rs.getInt("maxhp"));
            ret.mp = rs.getInt("mp");
            ret.setMaxMp(rs.getInt("maxmp"));
            ret.remainingAp = rs.getInt("ap");
            ret.loadCharSkillPoints(rs.getString("sp").split(","));
            ret.exp.set(rs.getLong("exp"));
            ret.fame = rs.getInt("fame");
            ret.gachaExp.set(rs.getLong("gachaexp"));
            ret.mapId = rs.getInt("map");
            ret.initialSpawnPoint = rs.getInt("spawnpoint");
            ret.setGMLevel(rs.getInt("gm"));
            ret.world = rs.getByte("world");
            ret.rank = rs.getInt("rank");
            ret.rankMove = rs.getInt("rankMove");
            ret.jobRank = rs.getInt("jobRank");
            ret.jobRankMove = rs.getInt("jobRankMove");

            if (equipped != null) {  // players can have no equipped items at all, ofc
                Inventory inv = ret.inventory[InventoryType.EQUIPPED.ordinal()];
                for (Item item : equipped) {
                    inv.addItemFromDB(item);
                }
            }
        } catch (SQLException sqle) {
            sqle.printStackTrace();
        }

        return ret;
    }

    public Character generateCharacterEntry() {
        Character ret = new Character();

        ret.accountId = this.getAccountId();
        ret.id = this.getId();
        ret.name = this.getName();
        ret.gender = this.getGender();
        ret.skinColor = this.getSkinColor();
        ret.face = this.getFace();
        ret.hair = this.getHair();

        // skipping pets, probably unneeded here

        ret.level = this.getLevel();
        ret.job = this.getJob();
        ret.attrStr = this.getStr();
        ret.attrDex = this.getDex();
        ret.attrInt = this.getInt();
        ret.attrLuk = this.getLuk();
        ret.hp = this.getHp();
        ret.setMaxHp(this.getMaxHp());
        ret.mp = this.getMp();
        ret.setMaxMp(this.getMaxMp());
        ret.remainingAp = this.getRemainingAp();
        ret.setRemainingSp(this.getRemainingSps());
        ret.exp.set(this.getExp());
        ret.fame = this.getFame();
        ret.gachaExp.set(this.getGachaExp());
        ret.mapId = this.getMapId();
        ret.initialSpawnPoint = this.getInitialSpawnPoint();

        ret.inventory[InventoryType.EQUIPPED.ordinal()] = this.getInventory(InventoryType.EQUIPPED);

        ret.setGMLevel(this.gmLevel());
        ret.world = this.getWorld();
        ret.rank = this.getRank();
        ret.rankMove = this.getRankMove();
        ret.jobRank = this.getJobRank();
        ret.jobRankMove = this.getJobRankMove();

        return ret;
    }

    private void loadCharSkillPoints(String[] skillPoints) {
        int[] sps = new int[skillPoints.length];
        for (int i = 0; i < skillPoints.length; i++) {
            sps[i] = Integer.parseInt(skillPoints[i]);
        }

        setRemainingSp(sps);
    }

    public int getRemainingSp() {
        return getRemainingSp(job.getId()); //default
    }

    public void updateRemainingSp(int remainingSp) {
        updateRemainingSp(remainingSp, GameConstants.getSkillBook(job.getId()));
    }

    public static Character fromCharactersDO(CharactersDO charactersDO, Client client) {
        Character chr = new Character();
        chr.setClient(client);
        chr.setId(charactersDO.getId());

        chr.setName(charactersDO.getName());
        chr.setLevel(charactersDO.getLevel());
        chr.setFame(charactersDO.getFame());
        chr.setDamageSkin(charactersDO.getDamageSkin() != null ? charactersDO.getDamageSkin() : 0);
        try { chr.getDamageSkinInventory().loadSkins(charactersDO.getId()); }
        catch (Exception e) { log.warn("load damage skins failed for {}", charactersDO.getId(), e); }
        chr.setQuestFame(charactersDO.getFquest());
        chr.setStr(charactersDO.getAttrStr());
        chr.setDex(charactersDO.getAttrDex());
        chr.setInt(charactersDO.getAttrInt());
        chr.setLuk(charactersDO.getAttrLuk());
        chr.setExp(charactersDO.getExp());
        chr.setGachaExp(charactersDO.getGachaexp());
        // 必须先按 DB 的 maxhp/maxmp 初始化上限再写当前 hp/mp：setHp/setMp 会把
        // 当前值 clamp 到默认 localMaxHp=50 / localMaxMp=5，导致 CHARLIST 下发 50/5
        // 而进游戏 SET_FIELD 下发 3622/2820（后者有 reapplyLocalStats 修正）。
        chr.loadHpMpPoolsFromDb(charactersDO.getHp(), charactersDO.getMp(),
                charactersDO.getMaxhp(), charactersDO.getMaxmp());
        chr.setHpMpApUsed(charactersDO.getHpMpUsed());
        chr.setHasMerchant(charactersDO.getHasmerchant());
        chr.setRemainingAp(charactersDO.getAp());
        int[] remainingSps = new int[10];
        Arrays.fill(remainingSps, 0);
        if (!RequireUtil.isEmpty(charactersDO.getSp())) {
            String[] splits = charactersDO.getSp().split(",");
            int len = Math.min(splits.length, remainingSps.length);
            for (int i = 0; i < len; i++) {
                remainingSps[i] = Integer.parseInt(splits[i]);
            }
        }
        chr.setRemainingSp(remainingSps);
        chr.setMeso(charactersDO.getMeso());
        chr.setMerchantMeso(charactersDO.getMerchantmesos());
        chr.setGMLevel(charactersDO.getGm());
        chr.setSkinColor(SkinColor.getById(charactersDO.getSkincolor()));
        chr.setGender(charactersDO.getGender());
        chr.setJob(Job.getById(charactersDO.getJob()));
        chr.setFinishedDojoTutorial(charactersDO.getFinishedDojoTutorial() == 1);
        chr.setVanquisherKills(charactersDO.getVanquisherKills());
        chr.setOmokwins(charactersDO.getOmokwins());
        chr.setOmoklosses(charactersDO.getOmoklosses());
        chr.setOmokties(charactersDO.getOmokties());
        chr.setMatchcardwins(charactersDO.getMatchcardwins());
        chr.setMatchcardlosses(charactersDO.getMatchcardlosses());
        chr.setMatchcardties(charactersDO.getMatchcardties());
        chr.setHair(charactersDO.getHair());
        chr.setFace(charactersDO.getFace());
        chr.setAccountId(charactersDO.getAccountid());
        chr.setMapId(charactersDO.getMap());
        chr.setJailExpiration(charactersDO.getJailexpire());
        // 破功值：DB 空值（历史角色/新列未回填）回退创角默认；越界夹到 [0, MAX]。
        {
            long lb = charactersDO.getLimitBreak() != null ? charactersDO.getLimitBreak() : DEFAULT_LIMIT_BREAK;
            chr.limitBreak = Math.max(0L, Math.min(lb, MAX_LIMIT_BREAK));
        }
        chr.setInitialSpawnPoint(charactersDO.getSpawnpoint());
        chr.setWorld(charactersDO.getWorld());
        chr.setRank(charactersDO.getRank());
        chr.setRankMove(charactersDO.getRankMove());
        chr.setJobRank(charactersDO.getJobRank());
        chr.setJobRankMove(charactersDO.getJobRankMove());
        chr.setGuildId(charactersDO.getGuildid());
        chr.setGuildRank(charactersDO.getGuildrank());
        chr.setAllianceRank(charactersDO.getAllianceRank());
        chr.setFamilyId(charactersDO.getFamilyId());
        chr.setBookCover(charactersDO.getMonsterbookcover());
        chr.setMonsterBook(new MonsterBook(charactersDO.getId()));
        chr.setVanquisherStage(charactersDO.getVanquisherStage());
        chr.setAriantPoints(charactersDO.getAriantPoints());
        chr.setDojoPoints(charactersDO.getDojoPoints());
        chr.setDojoStage(charactersDO.getLastDojoStage());
        chr.setDataString(charactersDO.getDataString());
        chr.setMGC(new GuildCharacter(chr));
        chr.setBuddylist(new BuddyList(charactersDO.getBuddyCapacity()));
        chr.setLastExpGainTime(charactersDO.getLastExpGainTime().getTime());
        chr.setCanRecvPartySearchInvite(charactersDO.getPartySearch());
        chr.getInventory(InventoryType.EQUIP).setSlotLimit(charactersDO.getEquipslots());
        chr.getInventory(InventoryType.USE).setSlotLimit(charactersDO.getUseslots());
        chr.getInventory(InventoryType.SETUP).setSlotLimit(charactersDO.getSetupslots());
        chr.getInventory(InventoryType.ETC).setSlotLimit(charactersDO.getEtcslots());
        short sandboxCheck = 0x0;
        try {
            // 同一份完整库存和容器版本。不能用管理员分页/在线投影加载角色存档。
            for (var entry : ItemFactory.INVENTORY.loadItems(charactersDO.getId(), false,
                    chr.getInventory(InventoryType.EQUIP).storeVersion())) {
                InventoryType inventoryType = entry.getRight();
                Item item = entry.getLeft();
                sandboxCheck |= item.getFlag();
                chr.getInventory(inventoryType).addItemFromDB(item);
                if (item.getPetId() > -1) {
                    Pet pet = item.getPet();
                    if (pet != null && pet.isSummoned()) {
                        chr.addPet(pet);
                        // 登录时对已召唤宠物统一走同一套过滤配置加载逻辑，避免后续入口行为不一致。
                        chr.loadPetExcludedItems(item.getPetId());
                    }
                    continue;
                }
                if (item instanceof Equip equip && equip.getRingId() > -1) {
                    Ring ring = Ring.loadFromDb(equip.getRingId());
                    if (ring == null) {
                        continue;
                    }
                    if (InventoryType.EQUIPPED.equals(inventoryType)) {
                        ring.equip();
                    }
                    chr.addPlayerRing(ring);
                }
            }
        } catch (SQLException invalidInventory) {
            throw new IllegalStateException(invalidInventory);
        }
        chr.commitExcludedItems();
        if ((sandboxCheck & ItemConstants.SANDBOX) == ItemConstants.SANDBOX) {
            chr.setHasSandboxItem();
        }
        chr.setPartnerId(charactersDO.getPartnerId());
        chr.setMarriageItemId(charactersDO.getMarriageItemId());
        World world = Server.getInstance().getWorld(charactersDO.getWorld());
        if (charactersDO.getMarriageItemId() > 0 && charactersDO.getPartnerId() <= 0) {
            chr.setMarriageItemId(-1);
        } else if (charactersDO.getPartnerId() > 0 && world.getRelationshipId(charactersDO.getId()) <= 0) {
            chr.setMarriageItemId(-1);
            chr.setPartnerId(-1);
        }
        NewYearCardRecord.loadPlayerNewYearCards(chr);

        List<TrocklocationsDO> trocklocationsDOList = characterService.getTrockLocationByCharacter(charactersDO.getId());
        int vip = 0;
        int reg = 0;
        for (int i = 0; i < 15; i++) {
            if (i < trocklocationsDOList.size()) {
                TrocklocationsDO trocklocationsDO = trocklocationsDOList.get(i);
                if (trocklocationsDO.getVip() == 1) {
                    vip++;
                    chr.getVipTrockMaps().add(trocklocationsDO.getMapid());
                } else {
                    reg++;
                    chr.getTrockMaps().add(trocklocationsDO.getMapid());
                }
                continue;
            }
            if (vip < 10) {
                chr.getVipTrockMaps().add(MapId.NONE);
            }
            if (reg < 5) {
                chr.getTrockMaps().add(MapId.NONE);
            }
        }

        AccountsDO accountsDO = accountService.findById(charactersDO.getAccountid());
        chr.getClient().setAccountName(accountsDO.getName());
        Integer slotCap = Optional.ofNullable(accountsDO.getCharacterslots())
                .map(v -> Math.max(0, Math.min(GameConstants.MAX_CHARACTER_SLOTS, v))).orElse(0);
        chr.getClient().setCharacterSlots(slotCap.byteValue());
        chr.getClient().setLanguage(accountsDO.getLanguage());

        List<AreaInfoDO> areaInfoDOList = characterService.getAreaInfoByCharacter(charactersDO.getId());
        areaInfoDOList.forEach(areaInfoDO -> chr.getAreaInfos().put(Optional.ofNullable(areaInfoDO.getArea()).map(Integer::shortValue).orElse((short) 0),
                areaInfoDO.getInfo()));
        chr.potionJar.load(chr.area_info);

        List<EventstatsDO> eventstatsDOList = characterService.getEventStatsByCharacter(charactersDO.getId());
        eventstatsDOList.forEach(eventstatsDO -> chr.getEvents().put(eventstatsDO.getName(), new RescueGaga(Optional.ofNullable(eventstatsDO.getInfo()).orElse(0))));

        chr.setCashShop(new CashShop(charactersDO.getAccountid(), charactersDO.getId(), chr.getJobType()));
        chr.setAutoBanManager(new AutobanManager(chr));

        List<CharactersDO> charactersDOList = characterService.getCharacterByAccountId(charactersDO.getAccountid());
        charactersDOList.stream()
                .filter(chrDO -> !Objects.equals(chrDO.getId(), charactersDO.getId()))
                .max(Comparator.comparing(CharactersDO::getLevel))
                .ifPresent(chrDO -> {
                    chr.setLinkedName(chrDO.getName());
                    chr.setLinkedLevel(chrDO.getLevel());
                });

        int mountId = chr.getJobType() * 10000000 + 1004;
        if (chr.getInventory(InventoryType.EQUIPPED).getItem((short) -18) != null) {
            chr.setMapleMount(new Mount(chr, chr.getInventory(InventoryType.EQUIPPED).getItem((short) -18).getItemId(), mountId));
        } else {
            chr.setMapleMount(new Mount(chr, 0, mountId));
        }
        chr.getMapleMount().setExp(charactersDO.getMountexp());
        chr.getMapleMount().setLevel(charactersDO.getMountlevel());
        chr.getMapleMount().setTiredness(charactersDO.getMounttiredness());
        chr.getMapleMount().setActive(false);
        QuickslotkeymappedDO quickSlotKeyMap = accountService.getQuickSlotKeyMap(charactersDO.getAccountid());
        if (quickSlotKeyMap != null) {
            chr.setQuickSlotLoaded(NumberTool.LongToBytes(quickSlotKeyMap.getKeymap()));
            chr.setQuickSlotKeyMapped(new QuickslotBinding(chr.getQuickSlotLoaded()));
        }
        return chr;
    }

    public static CharactersDO toCharactersDO(Character chr) {
        CharactersDO cdo = new CharactersDO();
        cdo.setLevel(chr.getLevel());
        cdo.setFame(chr.getFame());
        cdo.setDamageSkin(chr.getDamageSkin());

        chr.effLock.lock();
        chr.statWlock.lock();
        try {
            // 此处虽然是可重入锁，但仍不建议锁2次，所以不使用get方法
            cdo.setAttrStr(chr.attrStr);
            cdo.setAttrDex(chr.attrDex);
            cdo.setAttrInt(chr.attrInt);
            cdo.setAttrLuk(chr.attrLuk);
            cdo.setExp(Math.abs(chr.exp.get()));
            cdo.setGachaexp(Math.abs(chr.gachaExp.get()));
            cdo.setHp(chr.hp);
            cdo.setMp(chr.mp);
            cdo.setMaxhp(chr.maxHp);
            cdo.setMaxmp(chr.maxMp);
            StringBuilder sps = new StringBuilder();
            for (int sp : chr.remainingSp) {
                sps.append(sp);
                sps.append(",");
            }
            sps.deleteCharAt(sps.length() - 1);
            cdo.setSp(sps.toString());
            cdo.setAp(chr.remainingAp);
        } finally {
            chr.statWlock.unlock();
            chr.effLock.unlock();
        }

        cdo.setGm(chr.gmLevel());
        cdo.setSkincolor(chr.getSkinColor().getId());
        cdo.setGender(chr.getGender());
        cdo.setJob(chr.getJob().getId());
        cdo.setHair(chr.getHair());
        cdo.setFace(chr.getFace());
        if (chr.getMap() == null || (chr.getCashShop() != null && chr.getCashShop().isOpened())) {
            cdo.setMap(chr.getMapId());
        } else {
            if (chr.getMap().getForcedReturnId() != MapId.NONE) {
                cdo.setMap(chr.getMap().getForcedReturnId());
            } else {
                cdo.setMap(chr.getHp() < 1 ? chr.getMap().getReturnMapId() : chr.getMap().getId());
            }
        }
        cdo.setMeso(chr.getMeso());
        cdo.setHpMpUsed(chr.getHpMpApUsed());
        if (chr.getMap() == null || chr.getMap().getId() == MapId.CRIMSONWOOD_VALLEY_1 || chr.getMap().getId() == MapId.CRIMSONWOOD_VALLEY_2) {
            cdo.setSpawnpoint(0);
        } else {
            Portal closest = chr.getMap().findClosestPlayerSpawnpoint(chr.getPosition());
            if (closest != null) {
                cdo.setSpawnpoint(closest.getId());
            } else {
                cdo.setSpawnpoint(0);
            }
        }
        cdo.setParty(chr.getPartyId());
        cdo.setBuddyCapacity(chr.getBuddylist().getCapacity());
        if (chr.getMessenger() == null) {
            cdo.setMessengerid(0);
            cdo.setMessengerposition(4);
        } else {
            cdo.setMessengerid(chr.getMessenger().getId());
            cdo.setMessengerposition(chr.getMessengerPosition());
        }
        if (chr.getMapleMount() == null) {
            cdo.setMountlevel(1);
            cdo.setMountexp(0);
            cdo.setMounttiredness(0);
        } else {
            cdo.setMountlevel(chr.getMapleMount().getLevel());
            cdo.setMountexp(chr.getMapleMount().getExp());
            cdo.setMounttiredness(chr.getMapleMount().getTiredness());
        }
        cdo.setEquipslots((int) chr.getSlots(InventoryType.EQUIP.getType()));
        cdo.setUseslots((int) chr.getSlots(InventoryType.USE.getType()));
        cdo.setSetupslots((int) chr.getSlots(InventoryType.SETUP.getType()));
        cdo.setEtcslots((int) chr.getSlots(InventoryType.ETC.getType()));
        // todo 未完成
        return cdo;
    }

    public static Character loadCharFromDB(final int cid, Client client, boolean channelServer) {
        try {
            return characterService.loadCharFromDB(cid, client, channelServer);
        } catch (Exception e) {
            log.error(I18nUtil.getLogMessage("Character.loadCharFromDB.error1"), cid, e);
        }
        return null;
    }

    public void reloadQuestExpirations() {
        syncQuestExpirations(true);
    }

    public void syncQuestExpirations(boolean restoreDeadlines) {
        for (QuestStatus mqs : getStartedQuests()) {
            long expires = mqs.getExpirationTime();
            if (expires <= 0) {
                continue;
            }

            Quest quest = mqs.getQuest();
            if (restoreDeadlines) {
                questTimeLimit2(quest, expires);
            }
            // Only timeLimit has a visible countdown on initial acceptance.
            // Keep the saved deadline and the server-only timeLimit2 behaviour.
            long remaining = expires - System.currentTimeMillis();
            if (remaining > 0 && quest.getTimeLimit() > 0) {
                sendPacket(PacketCreator.addQuestTimeLimit(quest.getId(), (int) Math.min(remaining, Integer.MAX_VALUE)));
            }
        }
    }

    public static String makeMapleReadable(String in) {
        return in.replace('I', 'i')
                .replace('l', 'L')
                .replace("rn", "Rn")
                .replace("vv", "Vv")
                .replace("VV", "Vv");
    }

    private static class BuffStatValueHolder {

        public StatEffect effect;
        public long startTime;
        public int value;
        public boolean bestApplied;

        public BuffStatValueHolder(StatEffect effect, long startTime, int value) {
            super();
            this.effect = effect;
            this.startTime = startTime;
            this.value = value;
            this.bestApplied = false;
        }
    }

    public static class CooldownValueHolder {

        public int skillId;
        public long startTime, length;

        public CooldownValueHolder(int skillId, long startTime, long length) {
            super();
            this.skillId = skillId;
            this.startTime = startTime;
            this.length = length;
        }
    }

    public void message(String m) {
        dropMessage(5, m);
    }

    public void yellowMessage(String m) {
        sendPacket(PacketCreator.sendYellowTip(m));
    }

    public void raiseQuestMobCount(int id) {
        // It seems nexon uses monsters that don't exist in the WZ (except string) to merge multiple mobs together for these 3 monsters.
        // We also want to run mobKilled for both since there are some quest that don't use the updated ID...
        if (id == MobId.GREEN_MUSHROOM || id == MobId.DEJECTED_GREEN_MUSHROOM) {
            raiseQuestMobCount(MobId.GREEN_MUSHROOM_QUEST);
        } else if (id == MobId.ZOMBIE_MUSHROOM || id == MobId.ANNOYED_ZOMBIE_MUSHROOM) {
            raiseQuestMobCount(MobId.ZOMBIE_MUSHROOM_QUEST);
        } else if (id == MobId.GHOST_STUMP || id == MobId.SMIRKING_GHOST_STUMP) {
            raiseQuestMobCount(MobId.GHOST_STUMP_QUEST);
        }

        int lastQuestProcessed = 0;
        try {
            synchronized (quests) {
                for (QuestStatus qs : getQuestValues()) {
                    lastQuestProcessed = qs.getQuest().getId();
                    if (qs.getStatus() == QuestStatus.Status.COMPLETED || qs.getQuest().canComplete(this, null)) {
                        continue;
                    }

                    if (qs.progress(id)) {
                        announceUpdateQuest(DelayedQuestUpdate.UPDATE, qs, false);
                        if (qs.getInfoNumber() > 0) {
                            announceUpdateQuest(DelayedQuestUpdate.UPDATE, qs, true);
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Character.mobKilled. chrId {}, last quest processed: {}", this.id, lastQuestProcessed, e);
        }
    }

    public Mount mount(int id, int skillid) {
        Mount mount = mapleMount;
        mount.setItemId(id);
        mount.setSkillId(skillid);
        return mount;
    }

    private void playerDead() {
        cannonSlumber.clear();
        VCoreRune.leave(this);
        MobVacManager.onPlayerDeath(this);
        soulActive.clear(this);
        VCoreSpecial.death(this);
        if (this.getMap().isCPQMap()) {
            int losing = getMap().getDeathCP();
            if (getCP() < losing) {
                losing = getCP();
            }
            getMap().broadcastMessage(PacketCreator.playerDiedMessage(getName(), losing, getTeam()));
            gainCP(-losing);
            return;
        }

        cancelAllBuffs(false);
        dispelDebuffs();

        EventInstanceManager eim = getEventInstance();
        if (eim != null) {
            eim.playerKilled(this);
        }
        int[] charmID = {ItemId.SAFETY_CHARM, ItemId.EASTER_BASKET, ItemId.EASTER_CHARM};
        int possesed = 0;
        int i;
        for (i = 0; i < charmID.length; i++) {
            int quantity = getItemQuantity(charmID[i], false);
            if (quantity > 0) {
                possesed = quantity;
                break;
            }
        }
        usedSafetyCharm = false;
        if (possesed > 0 && !MapId.isDojo(getMapId())) {
            message(I18nUtil.getMessage("Character.useItem.message1"));  //使用安全护符，不扣经验
            InventoryManipulator.removeById(client, ItemConstants.getInventoryType(charmID[i]), charmID[i], 1, true, false);
            usedSafetyCharm = true;
        } else if (getJob() != Job.BEGINNER) { //Hmm...
            if (!FieldLimit.NO_EXP_DECREASE.check(getMap().getFieldLimit())) {  // thanks Conrad for noticing missing FieldLimit check
                long XPdummy = ExpTable.getExpNeededForLevel(getLevel());

                if (getMap().isTown()) {    // thanks MindLove, SIayerMonkey, HaItsNotOver for noting players only lose 1% on town maps
                    XPdummy /= 100;
                } else {
                    if (getLuk() < 50) {    // thanks Taiketo, Quit, Fishanelli for noting player EXP loss are fixed, 50-LUK threshold
                        XPdummy /= 10;
                    } else {
                        XPdummy /= 20;
                    }
                }

                long curExp = getExp();
                if (curExp > XPdummy) {
                    loseExp(XPdummy, false, false);
                } else {
                    loseExp(curExp, false, false);
                }
            }
        }

        if (getBuffedValue(BuffStat.MORPH) != null) {
            cancelEffectFromBuffStat(BuffStat.MORPH);
        }

        if (getBuffedValue(BuffStat.MONSTER_RIDING) != null) {
            cancelEffectFromBuffStat(BuffStat.MONSTER_RIDING);
        }

        unsitChairInternal();
        enableActions();
    }

    private void unsitChairInternal() {
        int chairid = chair.get();
        if (chairid >= 0) {
            if (ItemConstants.isFishingChair(chairid)) {
                this.getWorldServer().unregisterFisherPlayer(this);
            }

            setChair(-1);
            if (unregisterChairBuff()) {
                getMap().broadcastMessage(this, PacketCreator.cancelForeignChairSkillEffect(this.getId()), false);
            }

            getMap().broadcastMessage(this, PacketCreator.showChair(this.getId(), 0), false);
        }

        sendPacket(PacketCreator.cancelChair(-1));
    }

    public void sitChair(int itemId) {
        if (this.isLoggedInWorld()) {
            if (itemId >= 1000000) {    // sit on item chair
                if (chair.get() < 0) {
                    setChair(itemId);
                    getMap().broadcastMessage(this, PacketCreator.showChair(this.getId(), itemId), false);
                }
                enableActions();
            } else if (itemId >= 0) {    // sit on map chair
                if (chair.get() < 0) {
                    setChair(itemId);
                    if (registerChairBuff()) {
                        getMap().broadcastMessage(this, PacketCreator.giveForeignChairSkillEffect(this.getId()), false);
                    }
                    sendPacket(PacketCreator.cancelChair(itemId));
                }
            } else {    // stand up
                unsitChairInternal();
            }
        }
    }

    private void setChair(int chair) {
        this.chair.set(chair);
    }

    public void respawn(int returnMap) {
        respawn(null, returnMap);    // unspecified EIM, don't force EIM unregister in this case
    }

    public void respawn(EventInstanceManager eim, int returnMap) {
        if (eim != null) {
            eim.unregisterPlayer(this);    // some event scripts uses this...
        }
        changeMap(returnMap);

        cancelAllBuffs(false);  // thanks Oblivium91 for finding out players still could revive in area and take damage before returning to town

        if (usedSafetyCharm) {  // thanks kvmba for noticing safety charm not providing 30% HP/MP
            addMPHP((int) Math.ceil(this.getClientMaxHp() * 0.3), (int) Math.ceil(this.getClientMaxMp() * 0.3));
        } else {
            updateHp(50);
        }

        setStance(0);
    }

    private void prepareDragonBlood(final StatEffect bloodEffect) {
        if (dragonBloodSchedule != null) {
            dragonBloodSchedule.cancel(false);
        }
        dragonBloodSchedule = TimerManager.getInstance().register(() -> {
            if (awayFromWorld.get()) {
                return;
            }

            addHP(-bloodEffect.getX());
            sendPacket(PacketCreator.showOwnBuffEffect(bloodEffect.getSourceId(), 5));
            getMap().broadcastMessage(Character.this, PacketCreator.showBuffEffect(getId(), bloodEffect.getSourceId(), 5), false);
        }, 4000, 4000);
    }

    private void recalcEquipStats() {
        if (equipchanged) {
            equipmaxhp = 0;
            equipmaxmp = 0;
            equipdex = 0;
            equipint_ = 0;
            equipstr = 0;
            equipluk = 0;
            equipmagic = 0;
            equipwatk = 0;
            flameAllStatPct = 0;
            wornOptions = new OptionBonuses();
            Equip lastSoulWeapon = soulWeapon;
            soulWeapon = null;
            soulBonus = null;
            ArtisanProgress.Bonus totalCrafted = ArtisanProgress.NONE;
            var artisanSlots = new ArtisanProgress.Worn();
            //equipspeed = 0;
            //equipjump = 0;

            var activeGear = SetItemManager.activePetGear(this);
            for (Item item : getInventory(InventoryType.EQUIPPED)) {
                if (!activeGear.test(item)) continue;
                Equip equip = (Equip) item;
                // 只加当前已穿部位的工坊值。换装重新计算，不写进可交易物品。
                var crafted = artisan.bonus(equip, artisanSlots);
                totalCrafted = totalCrafted.plus(crafted);
                equipstr += crafted.all();
                equipdex += crafted.all();
                equipint_ += crafted.all();
                equipluk += crafted.all();
                equipmagic += crafted.all() + crafted.magic();
                equipwatk += crafted.attack();
                equipmaxhp += crafted.life();
                equipmaxmp += crafted.life();
                equipmaxhp += equip.getHp();
                equipmaxmp += equip.getMp();
                equipdex += equip.getDex();
                equipint_ += equip.getInt();
                equipstr += equip.getStr();
                equipluk += equip.getLuk();
                equipmagic += equip.getMatk() + equip.getInt();
                equipwatk += equip.getWatk();
                // 火花固定值和百分比分开缓存。智力与装备、星力一样同时计入 083 魔力。
                NirvanaFlame flame = equip.getNirvanaFlame();
                wornOptions.add(equip);
                flameAllStatPct += flame.getNallStat();
                equipstr += flame.getNstr();
                equipdex += flame.getNdex();
                equipint_ += flame.getNint();
                equipluk += flame.getNluk();
                equipmaxhp += flame.getNhp();
                equipmaxmp += flame.getNmp();
                equipwatk += flame.getNwatk();
                equipmagic += flame.getNmatk() + flame.getNint();
                // 星之力每星固定属性（BWiki 高版本官方表）：按穿戴装备星数累加到基础属性层，
                // 与火花固定值属性同一乘区；武器/防具分段、16~25 星高星暴涨与极真成长由 StarForceStatTable 统一提供。
                int starForce = equip.getStarForce();
                if (starForce > 0) {
                    int reqLevel = ItemInformationProvider.getInstance().getReqLevel(equip.getItemId());
                    boolean superior = ItemInformationProvider.getInstance().isSuperiorEquip(equip.getItemId());
                    boolean weapon = ItemConstants.isWeapon(equip.getItemId());
                    StarForceStatTable.StarForceStats sfStats =
                            StarForceStatTable.forEquip(reqLevel, weapon, superior, starForce);
                    equipstr += sfStats.getStr();
                    equipdex += sfStats.getDex();
                    equipint_ += sfStats.getInt_();
                    equipluk += sfStats.getLuk();
                    equipmaxhp += sfStats.getMaxHp();
                    equipmaxmp += sfStats.getMaxMp();
                    equipwatk += sfStats.getWatk();
                    equipmagic += sfStats.getMagic();
                    equipmagic += sfStats.getInt_();
                }
                if (equip.getPosition() == -11 && SoulRules.usable(equip, System.currentTimeMillis())) {
                    soulWeapon = equip;
                    soulBonus = SoulRules.option(equip);
                }
                // 防御/命中/回避/手套/速度/跳跃：s9 本层无对应 local 字段
                // （Character.java:303-304 仅定义 localstr/dex/int_/luk/magic/watk + equip*），
                // 其基础属性同样未在此层累计。为避免引入新持久化字段/改 wire，本轮仅落库留数，
                // 不在此处伪造加成；待 s9 为这些属性建立 local 字段后再接（见报告“未做项”）。
            }

            if (lastSoulWeapon != null && lastSoulWeapon != soulWeapon) {
                setSoulCharge(0);
                soulActive.unequipped(this);
            }
            artisanBonus = totalCrafted;
            equipchanged = false;
        }

        localMaxHp += equipmaxhp;
        localMaxMp += equipmaxmp;
        localdex += equipdex;
        localint_ += equipint_;
        localstr += equipstr;
        localluk += equipluk;
        localmagic += equipmagic;
        localwatk += equipwatk;
        // 充能与裸值百分比每次重算，不能留在仅换装更新的 equipchanged 缓存内。
        if (soulWeapon != null) {
            var opt = soulBonus;
            if (opt != null) {
                int v = opt.value();
                switch (opt.key()) {
                    case "watk" -> localwatk += v;
                    case "matk" -> localmagic += v;
                    case "str" -> localstr += v;
                    case "dex" -> localdex += v;
                    case "luk" -> localluk += v;
                    case "int" -> { localint_ += v; localmagic += v; }
                    case "hp" -> localMaxHp += v;
                    case "mp" -> localMaxMp += v;
                    case "strRate" -> localstr += getStr() * v / 100;
                    case "dexRate" -> localdex += getDex() * v / 100;
                    case "lukRate" -> localluk += getLuk() * v / 100;
                    case "intRate" -> { int add = getInt() * v / 100; localint_ += add; localmagic += add; }
                    case "hpRate" -> localMaxHp += getMaxHp() * v / 100;
                    case "mpRate" -> localMaxMp += getMaxMp() * v / 100;
                    case "all", "allStatPercent" -> {
                        boolean flat = "all".equals(opt.key());
                        localstr += flat ? v : getStr() * v / 100;
                        localdex += flat ? v : getDex() * v / 100;
                        localluk += flat ? v : getLuk() * v / 100;
                        int add = flat ? v : getInt() * v / 100;
                        localint_ += add;
                        localmagic += add;
                    }
                }
            }
            int chargeAtk = SoulWeaponService.chargeAttackBonus(soulCharge);
            localwatk += chargeAtk;
            localmagic += chargeAtk;
            int mugong = soulActive.attackPercent();
            localwatk += localwatk * mugong / 100;
            localmagic += localmagic * mugong / 100;
        }
    }

    public void reapplyLocalStats() {
        effLock.lock();
        chrLock.lock();
        statWlock.lock();
        try {
            localMaxHp = getMaxHp();
            localMaxMp = getMaxMp();
            localdex = getDex();
            localint_ = getInt();
            localstr = getStr();
            localluk = getLuk();
            localmagic = localint_;
            localwatk = 0;
            localchairrate = -1;

            recalcEquipStats();
            // 装备缓存已含星力、火花和工坊，另计宝珠词条、充能、武公的实际增量。
            // 在套装、潜能百分比与技能加入前取差，避免在客户端重复乘算。
            soulPanel = SoulPanelStats.delta(localstr - getStr() - equipstr, localdex - getDex() - equipdex,
                    localint_ - getInt() - equipint_, localluk - getLuk() - equipluk,
                    localMaxHp - getMaxHp() - equipmaxhp, localMaxMp - getMaxMp() - equipmaxmp,
                    localwatk - equipwatk, localmagic - getInt() - equipmagic);

            // 固定属性与各套装裸属性百分比在此结算一次；战斗百分比只交给 CombatStatProfile。
            SetBonus sbForProfile = SetItemManager.getTotalSetBonus(this);
            int setInt = sbForProfile.int_ + SetBonus.percent(getInt(), sbForProfile.intR);
            localstr += sbForProfile.str + SetBonus.percent(getStr(), sbForProfile.strR);
            localdex += sbForProfile.dex + SetBonus.percent(getDex(), sbForProfile.dexR);
            localint_ += setInt;
            localluk += sbForProfile.luk + SetBonus.percent(getLuk(), sbForProfile.lukR);
            localmagic += sbForProfile.mad + setInt;
            localwatk += sbForProfile.pad;
            localMaxHp += sbForProfile.mhp + SetBonus.percent(getMaxHp(), sbForProfile.mhpR);
            localMaxMp += sbForProfile.mmp + SetBonus.percent(getMaxMp(), sbForProfile.mmpR);
            // 197 PlayerStats 的全属性按累计百分比乘角色四维，逐项向下取整。
            // 保留固定值缓存，每次用最新的基础属性、穿戴和套装合计重算，避免升级或加点后沿用旧增量。
            if (wornOptions != null) {
                localstr += wornOptions.extra(0, localstr, flameAllStatPct);
                localdex += wornOptions.extra(1, localdex, flameAllStatPct);
                int bonusInt = wornOptions.extra(2, localint_, flameAllStatPct);
                localint_ += bonusInt;
                localluk += wornOptions.extra(3, localluk, flameAllStatPct);
                localMaxHp += wornOptions.extra(4, localMaxHp, 0);
                localMaxMp += wornOptions.extra(5, localMaxMp, 0);
                localwatk += wornOptions.flat[6];
                localmagic += bonusInt + wornOptions.flat[7];
            }
            if (Job.isCannoneer(job.getId())) {
                Item main = getInventory(InventoryType.EQUIPPED).getItem((short) -11);
                var bonus = CannoneerTraining.passives(job.getId(),
                        main != null && ItemConstants.isHandCannon(main.getItemId()), this::getSkillLevel);
                localstr += bonus.str();
                localdex += bonus.dex();
                localwatk += bonus.attack();
                localMaxHp = bonus.withHp(localMaxHp);
            }
            // 2026-11-29 天赋系统：体力强化/体能锻炼(HP)、灵感之力/灵犀意志(MP) 上限加成。
            // 每级 +2%，在套装叠加之后、HB/clamp 之前；只读 talentLevels 不碰 prtLock（避开死锁窗口 7841）。
            // transientHp 比例回血逻辑（recalcLocalStats:7788）会在 localMax 变化时按原比例重算当前 HP，
            // 玩家血量等比上涨而非只涨上限。
            try {
                int hpUp = talentLevels.getOrDefault(org.gms.combat.provider.TalentConfig.T_HP_UP, 0);
                int mpUp = talentLevels.getOrDefault(org.gms.combat.provider.TalentConfig.T_MP_UP, 0);
                if (hpUp > 0) localMaxHp = (int) (localMaxHp * (1.0 + 0.02 * hpUp));
                if (mpUp > 0) localMaxMp = (int) (localMaxMp * (1.0 + 0.02 * mpUp));
            } catch (Throwable ignored) {
                // 天赋未就绪时跳过
            }
            // 复用本次已算出的 SetBonus，避免为聚合 Profile 再次扫描装备
            try {
                this.combatStatProfile = org.gms.combat.provider.CombatProfileService.resolve(this, sbForProfile);
            } catch (Throwable ignored) {
                this.combatStatProfile = org.gms.combat.stat.CombatStatProfile.EMPTY;
            }

            // 与客户端同取能精确表示等级的命中、回避位。覆盖、取消和到期均走现有属性重算。
            StatEffect cannonBlessing = null;
            for (var slot : CANNONEER_BLESSING_SLOTS) {
                var active = effects.get(slot);
                if (active != null) cannonBlessing = CannoneerTraining.strongerBlessing(cannonBlessing, active.effect);
            }
            if (cannonBlessing != null) {
                int amount = cannonBlessing.getPartyStat();
                localstr += amount;
                localdex += amount;
                localint_ += amount;
                localluk += amount;
                localmagic += amount;
                localMaxHp += cannonBlessing.getPartyHp();
                localMaxMp += cannonBlessing.getPartyMp();
            }

            localmagic = Math.min(localmagic, 2000);

            Integer hbhp = getBuffedValue(BuffStat.HYPERBODYHP);
            if (hbhp != null) {
                localMaxHp += (int) ((hbhp.doubleValue() / 100) * localMaxHp);
            }
            Integer hbmp = getBuffedValue(BuffStat.HYPERBODYMP);
            if (hbmp != null) {
                localMaxMp += (int) ((hbmp.doubleValue() / 100) * localMaxMp);
            }

            localMaxHp = Math.min(30000, localMaxHp);
            localMaxMp = Math.min(30000, localMaxMp);

            StatEffect combo = getBuffEffect(BuffStat.ARAN_COMBO);
            if (combo != null) {
                localwatk += combo.getX();
            }

            if (energyBar == 15000) {
                Skill energycharge = isCygnus() ? SkillFactory.getSkill(ThunderBreaker.ENERGY_CHARGE) : SkillFactory.getSkill(Marauder.ENERGY_CHARGE);
                StatEffect ceffect = energycharge.getEffect(getSkillLevel(energycharge));
                localwatk += ceffect.getWatk();
            }

            Integer mwarr = getBuffedValue(BuffStat.MAPLE_WARRIOR);
            if (job == Job.CANNONEER4) {
                mwarr = CannoneerTraining.warriorBonus(getSkillLevel(5321005), mwarr);
            }
            if (mwarr != null) {
                localstr += getStr() * mwarr / 100;
                localdex += getDex() * mwarr / 100;
                localint_ += getInt() * mwarr / 100;
                localluk += getLuk() * mwarr / 100;
            }
            if (job.isA(Job.BOWMAN)) {
                Skill expert = null;
                if (job.isA(Job.MARKSMAN)) {
                    expert = SkillFactory.getSkill(3220004);
                } else if (job.isA(Job.BOWMASTER)) {
                    expert = SkillFactory.getSkill(3120005);
                }
                if (expert != null) {
                    int boostLevel = getSkillLevel(expert);
                    if (boostLevel > 0) {
                        localwatk += expert.getEffect(boostLevel).getX();
                    }
                }
            }

            Integer watkbuff = getBuffedValue(BuffStat.WATK);
            if (watkbuff != null) {
                localwatk += watkbuff;
            }
            Integer matkbuff = getBuffedValue(BuffStat.MATK);
            if (matkbuff != null) {
                localmagic += matkbuff;
            }

            /*
            Integer speedbuff = getBuffedValue(BuffStat.SPEED);
            if (speedbuff != null) {
                localspeed += speedbuff.intValue();
            }
            Integer jumpbuff = getBuffedValue(BuffStat.JUMP);
            if (jumpbuff != null) {
                localjump += jumpbuff.intValue();
            }
            */

            int blessing = getSkillLevel(10000000 * getJobType() + 12);
            if (blessing > 0) {
                localwatk += blessing;
                localmagic += blessing * 2;
            }

            if (job.isA(Job.THIEF) || job.isA(Job.BOWMAN) || job.isA(Job.PIRATE) || job.isA(Job.NIGHTWALKER1) || job.isA(Job.WINDARCHER1)) {
                Item weapon_item = getInventory(InventoryType.EQUIPPED).getItem((short) -11);
                if (weapon_item != null) {
                    ItemInformationProvider ii = ItemInformationProvider.getInstance();
                    WeaponType weapon = ii.getWeaponType(weapon_item.getItemId());
                    boolean bow = weapon == WeaponType.BOW;
                    boolean crossbow = weapon == WeaponType.CROSSBOW;
                    boolean claw = weapon == WeaponType.CLAW;
                    boolean gun = weapon == WeaponType.GUN;
                    if (bow || crossbow || claw || gun) {
                        // Also calc stars into this.
                        Inventory inv = getInventory(InventoryType.USE);
                        for (short i = 1; i <= inv.getSlotLimit(); i++) {
                            Item item = inv.getItem(i);
                            if (item == null) {
                                continue;
                            }
                            if ((claw && ItemConstants.isThrowingStar(item.getItemId()))
                                    || (gun && ItemConstants.isBullet(item.getItemId()))
                                    || (bow && ItemConstants.isArrowForBow(item.getItemId()))
                                    || (crossbow && ItemConstants.isArrowForCrossBow(item.getItemId()))) {
                                if (item.getQuantity() > 0) {
                                    // Finally there!
                                    localwatk += ii.getWatkForProjectile(item.getItemId());
                                    break;
                                }
                            }
                        }
                    }
                }
                // Add throwing stars to dmg.
            }
        } finally {
            statWlock.unlock();
            chrLock.unlock();
            effLock.unlock();
        }
        // 不在本层属性锁内发包，变化时才补一帧；登录由首个套装快照开启。
        if (!soulPanel.equals(sentSoulPanel)) flushSoulPanel();
    }

    public List<Pair<Stat, Integer>> recalcLocalStats() {
        effLock.lock();
        chrLock.lock();
        statWlock.lock();
        try {
            List<Pair<Stat, Integer>> hpmpupdate = new ArrayList<>(2);
            int oldlocalmaxhp = localMaxHp;
            int oldlocalmaxmp = localMaxMp;

            reapplyLocalStats();

            if (GameConfig.getServerBoolean("use_fixed_ratio_hpmp_update")) {
                if (localMaxHp != oldlocalmaxhp) {
                    Pair<Stat, Integer> hpUpdate;

                    if (transientHp == Float.NEGATIVE_INFINITY) {
                        hpUpdate = calcHpRatioUpdate(localMaxHp, oldlocalmaxhp);
                    } else {
                        hpUpdate = calcHpRatioTransient();
                    }

                    hpmpupdate.add(hpUpdate);
                }

                if (localMaxMp != oldlocalmaxmp) {
                    Pair<Stat, Integer> mpUpdate;

                    if (transientMp == Float.NEGATIVE_INFINITY) {
                        mpUpdate = calcMpRatioUpdate(localMaxMp, oldlocalmaxmp);
                    } else {
                        mpUpdate = calcMpRatioTransient();
                    }

                    hpmpupdate.add(mpUpdate);
                }
            }

            return hpmpupdate;
        } finally {
            statWlock.unlock();
            chrLock.unlock();
            effLock.unlock();
        }
    }

    /** 加点或转点完成后统一重算，避免在洗点券的背包锁内更新队伍血条。 */
    public void refreshCannoneerPassives(int from, int to) {
        if (Job.isCannoneer(job.getId())
                && (CannoneerTraining.changesStats(from) || CannoneerTraining.changesStats(to))) {
            updateLocalStats();
            // 083 客户端战斗直接使用已同步的面板，光更新技能等级会保留旧暴击与终伤。
            sendCombatPanelStats();
        }
    }

    private void updateLocalStats() {
        prtLock.lock();
        effLock.lock();
        statWlock.lock();
        try {
            int oldmaxhp = localMaxHp;
            List<Pair<Stat, Integer>> hpmpupdate = recalcLocalStats();
            enforceMaxHpMp();

            if (!hpmpupdate.isEmpty()) {
                sendPacket(PacketCreator.updatePlayerStats(hpmpupdate, true, this));
            }

            if (oldmaxhp != localMaxHp) {   // thanks Wh1SK3Y (Suwaidy) for pointing out a deadlock occuring related to party members HP
                updatePartyMemberHP();
            }
        } finally {
            statWlock.unlock();
            effLock.unlock();
            prtLock.unlock();
        }
    }

    public void receivePartyMemberHP() {
        // 不在此处包一层 prtLock:getPartyMembersOnSameMap 内部已持 prtLock 保护 party 引用。
        // 若再包一层,会在持 prtLock 的同时对同图队友逐个取 getHp()(对方 statRlock),
        // 与 updateLocalStats(本角色 statWlock 后再 updatePartyMemberHP 取 prtLock)形成
        // 跨角色反向锁顺序,存在死锁窗口。
        for (Character partychar : this.getPartyMembersOnSameMap()) {
            sendPacket(PacketCreator.updatePartyMemberHP(partychar.getId(), partychar.getHp(), partychar.getCurrentMaxHp()));
        }
    }

    public void removeAllCooldownsExcept(int id, boolean packet) {
        effLock.lock();
        chrLock.lock();
        try {
            ArrayList<CooldownValueHolder> list = new ArrayList<>(coolDowns.values());
            for (CooldownValueHolder mcvh : list) {
                if (mcvh.skillId != id) {
                    coolDowns.remove(mcvh.skillId);
                    if (packet) {
                        sendPacket(PacketCreator.skillCooldown(mcvh.skillId, 0));
                    }
                }
            }
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public void removeCooldown(int skillId) {
        effLock.lock();
        chrLock.lock();
        try {
            this.coolDowns.remove(skillId);
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public void removePet(Pet pet, boolean shift_left) {
        petLock.lock();
        try {
            int slot = -1;
            for (int i = 0; i < 3; i++) {
                if (pets[i] != null) {
                    if (pets[i].getUniqueId() == pet.getUniqueId()) {
                        pets[i] = null;
                        slot = i;
                        break;
                    }
                }
            }
            if (shift_left) {
                if (slot > -1) {
                    for (int i = slot; i < 3; i++) {
                        if (i != 2) {
                            pets[i] = pets[i + 1];
                        } else {
                            pets[i] = null;
                        }
                    }
                }
            }
        } finally {
            petLock.unlock();
        }
    }

    public void removeVisibleMapObject(MapObject mo) {
        visibleMapObjects.remove(mo);
    }

    public synchronized void resetStats() {
        if (!GameConfig.getServerBoolean("use_auto_assign_starters_ap")) {
            return;
        }

        effLock.lock();
        statWlock.lock();
        try {
            int tap = remainingAp + attrStr + attrDex + attrInt + attrLuk, tsp = 1;
            int tstr = 4, tdex = 4, tint = 4, tluk = 4;

            switch (job.getId()) {
                case 100:
                case 1100:
                case 2100:
                    tstr = 35;
                    tsp += ((getLevel() - 10) * 3);
                    break;
                case 200:
                case 1200:
                    tint = 20;
                    tsp += ((getLevel() - 8) * 3);
                    break;
                case 300:
                case 1300:
                case 400:
                case 1400:
                    tdex = 25;
                    tsp += ((getLevel() - 10) * 3);
                    break;
                case 501:
                    tstr = 20;
                    tsp += ((getLevel() - 10) * 3);
                    break;
                case 500:
                case 1500:
                    tdex = 20;
                    tsp += ((getLevel() - 10) * 3);
                    break;
            }

            tap -= tstr;
            tap -= tdex;
            tap -= tint;
            tap -= tluk;

            if (tap >= 0) {
                updateStrDexIntLukSp(tstr, tdex, tint, tluk, tap, tsp, GameConstants.getSkillBook(job.getId()));
            } else {
                log.warn("Chr {} tried to have its stats reset without enough AP available", getName());
            }
        } finally {
            statWlock.unlock();
            effLock.unlock();
        }
    }

    public void resetBattleshipHp() {
        int bshipLevel = Math.max(getLevel() - 120, 0);  // thanks alex12 for noticing battleship HP issues for low-level players
        this.battleshipHp = 400 * getSkillLevel(SkillFactory.getSkill(Corsair.BATTLE_SHIP)) + (bshipLevel * 200);
    }

    public void resetEnteredScript() {
        entered.remove(map.getId());
    }

    public void resetEnteredScript(int mapId) {
        entered.remove(mapId);
    }

    public void resetEnteredScript(String script) {
        for (int mapId : entered.keySet()) {
            if (entered.get(mapId).equals(script)) {
                entered.remove(mapId);
            }
        }
    }

    public synchronized void saveCooldowns() {
        List<CharacterSaveRows.Cooldown> cooldowns = new ArrayList<>();
        for (var cooling : getAllCooldowns()) {
            cooldowns.add(new CharacterSaveRows.Cooldown(cooling.skillId, cooling.startTime, cooling.length));
        }
        List<CharacterSaveRows.Disease> diseases = new ArrayList<>();
        for (var entry : getAllDiseases().entrySet()) {
            MobSkillId skill = entry.getValue().getRight().getId();
            diseases.add(new CharacterSaveRows.Disease(entry.getKey().ordinal(), skill.type().getId(),
                    skill.level(), entry.getValue().getLeft().intValue()));
        }
        if (cooldowns.isEmpty() && diseases.isEmpty()) return;
        try (Connection con = DatabaseConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                CharacterDataStore.effects(con, id, cooldowns, diseases);
                con.commit();
            } catch (SQLException | RuntimeException | Error failure) {
                try {
                    con.rollback();
                } catch (SQLException rollback) {
                    failure.addSuppressed(rollback);
                }
                throw failure;
            }
        } catch (SQLException se) {
            se.printStackTrace();
        }
    }

    public void saveGuildStatus() {
        try (Connection con = DatabaseConnection.getConnection()) {
            BorrowedMapper.call(con, CharacterSaveMapper.class,
                    mapper -> mapper.updateGuild(id, guildId, guildRank, allianceRank));
        } catch (SQLException se) {
            se.printStackTrace();
        }
    }

    public void saveLocationOnWarp() {  // suggestion to remember the map before warp command thanks to Lei
        Portal closest = getMap().findClosestPortal(getPosition());
        int curMapid = getMapId();

        for (int i = 0; i < savedLocations.length; i++) {
            // Commands record fallback exits, but only a completed trip issues a return ticket.
            if (i != SavedLocationType.WORLDTOUR.ordinal() && savedLocations[i] == null) {
                savedLocations[i] = new SavedLocation(curMapid, closest != null ? closest.getId() : 0);
            }
        }
    }

    public int worldTourFare(int destination) {
        return (int) Math.min(50000, 5000 + Math.abs((long) destination - getMapId()) / 25000);
    }

    private final AtomicBoolean worldTourBusy = new AtomicBoolean();

    private boolean canTakeTour(int from) {
        return getMapId() == from && isLoggedInWorld() && isAlive() && !isChangingMaps()
                && getEventInstance() == null && channelActivity() == null && getTrade() == null;
    }

    private enum TourMode { BUY, RETURN, MALAYSIA, CLASSIC }

    /** The original English guide has two flat fares and uses the spawn portal. */
    public boolean travelClassicTour(int from, int destination, int fare) {
        return beginTour(from, destination, 0, fare, TourMode.CLASSIC);
    }

    public boolean travelMalaysia(int from, int destination, int portalId, int fare) {
        return beginTour(from, destination, portalId, fare, TourMode.MALAYSIA);
    }

    /** Reserve once, without holding a wallet lock during the map callbacks. */
    public boolean travelWorldTour(int from, int destination, int portalId, int fare, boolean returning) {
        return beginTour(from, destination, portalId, fare, returning ? TourMode.RETURN : TourMode.BUY);
    }

    private boolean beginTour(int from, int destination, int portalId, int fare, TourMode mode) {
        if (!worldTourBusy.compareAndSet(false, true)) return false;
        try {
            return performWorldTour(from, destination, portalId, fare, mode);
        } finally {
            worldTourBusy.set(false);
        }
    }

    private boolean performWorldTour(int from, int destination, int portalId, int fare, TourMode mode) {
        if (!canTakeTour(from) || destination == from || destination < 0 || destination >= 999999999
                || fare < 0 || fare > 50000) return false;
        var ticket = SavedLocationType.fromString("WORLDTOUR");
        var previous = savedLocations[ticket.ordinal()];
        boolean returning = mode == TourMode.RETURN;
        boolean issueTicket = mode == TourMode.BUY;
        if (mode == TourMode.CLASSIC) {
            if (from == 800000000 || from == 550000000 || !getMap().containsNPC(9000020)) return false;
            boolean singapore = from == 541000000;
            if (destination != (singapore ? 550000000 : 800000000)
                    || fare != (singapore ? 10000 : 3000)) return false;
            issueTicket = true;
        } else if (mode == TourMode.MALAYSIA) {
            boolean valid = switch (from) {
                case 540000000 -> destination == 550000000 && portalId == 0 && fare == 42000;
                case 550000000 -> (destination == 551000000 && portalId == 2 && fare == 10000)
                        || (destination == 541000000 && portalId == 4 && fare == 0 && previous == null);
                case 551000000 -> destination == 550000000 && portalId == 4 && fare == 10000;
                default -> false;
            };
            if (!valid) return false;
            issueTicket = from == 540000000;
        } else if (issueTicket) {
            int arrival = switch (destination) {
                case 701000000 -> 1;
                case 702000000 -> 8;
                case 541000000, 550000000 -> 4;
                case 800000000 -> 5;
                case 740000000 -> 0;
                default -> -1;
            };
            if (arrival < 0 || portalId != arrival || fare != worldTourFare(destination)) return false;
        } else if (portalId != 0) return false;
        if (returning && (fare != 0 || destination != (previous != null && previous.getMapId() > 0
                && previous.getMapId() < 999999999 ? previous.getMapId() : 100000000))) return false;

        MapleMap target;
        try {
            target = getWarpMap(destination);
        } catch (RuntimeException unavailable) {
            log.warn("World tour destination {} unavailable from {}", destination, from, unavailable);
            return false;
        }
        if (target == null || target.getId() != destination) return false;
        var landing = target.getPortal(portalId);
        if (landing == null || landing.getPosition() == null || !landing.getPortalStatus()
                || !canTakeTour(from) || savedLocations[ticket.ordinal()] != previous) return false;
        var origin = issueTicket ? getMap().findClosestPortal(getPosition()) : null;
        var nextTicket = issueTicket ? new SavedLocation(from, origin == null ? 0 : origin.getId())
                : returning ? null : previous;
        if (fare > 0) {
            synchronized (this) {
                if (!settleMeso(-fare, () -> true, false)) return false;
            }
        }
        try {
            changeMap(target, landing);
        } finally {
            if (getMap() == target) {
                savedLocations[ticket.ordinal()] = nextTicket;
                if (fare > 0) {
                    updateSingleStat(Stat.MESO, getMeso(), false);
                    sendPacket(PacketCreator.getShowMesoGain(-fare, true));
                }
            } else if (fare > 0) {
                gainMeso(fare, false);
            }
        }
        return getMap() == target;
    }

    /** Market records follow successful crossings only. Never overwrite a different return key. */
    public boolean crossNightMarket(Portal exit) {
        if (exit == null || !worldTourBusy.compareAndSet(false, true)) return false;
        try {
            int from = getMapId();
            int ticket = SavedLocationType.FREE_MARKET.ordinal();
            SavedLocation before = savedLocations[ticket];
            boolean returning = from == 910000000;
            if (returning) {
                if (before == null || before.getMapId() != 741000000
                        || !"market00".equals(exit.getScriptName()) || !"out00".equals(exit.getName())) return false;
            } else if (from != 741000000 || !"marketTW".equals(exit.getScriptName())
                    || !"market00".equals(exit.getName()) || getChalkboard() != null) return false;
            MapleMap origin = getMap();
            if (!canTakeTour(from) || origin == null || origin.getEventInstance() != null
                    || origin.getPortal(exit.getId()) != exit || !exit.getPortalStatus()) return false;
            int id = returning ? 741000000 : 910000000;
            MapleMap target;
            try {
                target = getWarpMap(id);
            } catch (RuntimeException unavailable) {
                return false;
            }
            if (target == null || target.getId() != id || target.getEventInstance() != null) return false;
            Portal arrival = target.getPortal(returning ? "market00" : "out00");
            if (arrival == null || !arrival.getPortalStatus() || arrival.getPosition() == null
                    || arrival.getId() < 0 || arrival.getId() >= 128
                    || !(returning ? "marketTW" : "market00").equals(arrival.getScriptName())
                    || !canTakeTour(from) || getMap() != origin || !exit.getPortalStatus()
                    || savedLocations[ticket] != before) return false;
            try {
                changeMap(target, arrival);
            } finally {
                if (getMap() == target && savedLocations[ticket] == before) {
                    savedLocations[ticket] = returning ? null : new SavedLocation(from, exit.getId());
                }
            }
            return getMap() == target;
        } finally {
            worldTourBusy.set(false);
        }
    }

    public void saveLocation(String type) {
        Portal closest = map.findClosestPortal(getPosition());
        savedLocations[SavedLocationType.fromString(type).ordinal()] = new SavedLocation(getMapId(), closest != null ? closest.getId() : 0);
    }

    private List<CharacterSaveRows.Skill> snapshotSkillsForSave() {
        synchronized (skills) {
            var rows = new ArrayList<CharacterSaveRows.Skill>(skills.size());
            for (Entry<Skill, SkillEntry> entry : skills.entrySet()) {
                SkillEntry skill = entry.getValue();
                rows.add(new CharacterSaveRows.Skill(entry.getKey().getId(), skill.skillLevel,
                        skill.masterLevel, skill.expiration));
            }
            return rows;
        }
    }

    private byte[] saveQuickSlots(Connection con) throws SQLException {
        // 同一份八键快照用于比较、写库和提交后更新内存，避免保存期间重映射导致不一致。
        final QuickslotBinding binding = quickSlotKeyMapped;
        final byte[] saved = binding == null ? null : binding.GetKeybindings().clone();
        if (saved != null && !Arrays.equals(saved, quickSlotLoaded)) {
            long packed = NumberTool.BytesToLong(saved);
            BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> mapper.saveQuickSlots(getAccountId(), packed));
        }
        return saved;
    }

    public final boolean insertNewChar(CharacterFactoryRecipe recipe) {
        attrStr = recipe.getStr();
        attrDex = recipe.getDex();
        attrInt = recipe.getInt();
        attrLuk = recipe.getLuk();
        setMaxHp(recipe.getMaxHp());
        setMaxMp(recipe.getMaxMp());
        hp = maxHp;
        mp = maxMp;
        level = recipe.getLevel();
        remainingAp = recipe.getRemainingAp();
        remainingSp[GameConstants.getSkillBook(job.getId())] = recipe.getRemainingSp();
        mapId = recipe.getMap();
        meso.set(recipe.getMeso());

        List<Pair<Skill, Integer>> startingSkills = recipe.getStartingSkillLevel();
        for (Pair<Skill, Integer> skEntry : startingSkills) {
            Skill skill = skEntry.getLeft();
            this.changeSkillLevel(skill, skEntry.getRight().byteValue(), skill.getMaxLevel(), -1);
        }

        List<Pair<Item, InventoryType>> itemsWithType = recipe.getStartingItems();
        for (Pair<Item, InventoryType> itEntry : itemsWithType) {
            this.getInventory(itEntry.getRight()).addItem(itEntry.getLeft());
        }

        this.events.put("rescueGaga", new RescueGaga(0));


        try (Connection con = DatabaseConnection.getConnection()) {
            try (var transaction = new CharacterDataStore.SaveTransaction(con)) {
                // Character info
                CharacterSaveData row = new CharacterSaveData();
                row.setStr(attrStr);
                row.setDex(attrDex);
                row.setLuk(attrLuk);
                row.setIntelligence(attrInt);
                row.setGm(gmLevel);
                row.setSkinColor(skinColor.getId());
                row.setGender(gender);
                row.setJob(getJob().getId());
                row.setHair(hair);
                row.setFace(face);
                row.setMap(mapId);
                row.setMeso(Math.abs(meso.get()));
                row.setSpawnPoint(0);
                row.setAccountId(accountId);
                row.setName(name);
                row.setWorld(world);
                row.setHp(hp);
                row.setMp(mp);
                row.setMaxHp(maxHp);
                row.setMaxMp(maxMp);
                row.setLevel(level);
                row.setAp(remainingAp);

                StringBuilder sps = new StringBuilder();
                for (int j : remainingSp) {
                    sps.append(j);
                    sps.append(",");
                }
                String sp = sps.toString();
                row.setSp(sp.substring(0, sp.length() - 1));

                int inserted = BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> mapper.insertCharacter(row));
                if (inserted != 1 || row.getId() <= 0) throw new SQLException();
                this.id = row.getId();

                // 与角色、装备同事务落库。首次登录、切换频道和常规存档都沿用 area_info。
                if (recipe.isCannoneerStart() || recipe.isPathfinderStart()) {
                    short area = recipe.isPathfinderStart() ? PATHFINDER_AREA : CANNONEER_AREA;
                    String route = recipe.isPathfinderStart() ? PATHFINDER_ORIGIN : CANNONEER_ORIGIN;
                    var origin = new CharacterSaveRows.Area(area, route);
                    int saved = BorrowedMapper.call(con, CharacterSaveMapper.class,
                            mapper -> mapper.insertAreas(id, List.of(origin)));
                    if (saved != 1) throw new SQLException();
                    area_info.put(area, route);
                }

                // Select a keybinding method
                int[] selectedKey;
                int[] selectedType;
                int[] selectedAction;

                if (GameConfig.getServerBoolean("use_custom_keyset")) {
                    selectedKey = GameConstants.getCustomKey(true);
                    selectedType = GameConstants.getCustomType(true);
                    selectedAction = GameConstants.getCustomAction(true);
                } else {
                    selectedKey = GameConstants.getCustomKey(false);
                    selectedType = GameConstants.getCustomType(false);
                    selectedAction = GameConstants.getCustomAction(false);
                }

                var keys = new ArrayList<CharacterSaveRows.Key>(selectedKey.length);
                for (int i = 0; i < selectedKey.length; i++) {
                    keys.add(new CharacterSaveRows.Key(selectedKey[i], selectedType[i], selectedAction[i]));
                }
                CharacterDataStore.initialKeys(con, id, keys);
                final byte[] savedKeys = saveQuickSlots(con);

                itemsWithType = new ArrayList<>();
                for (Inventory iv : inventory) {
                    for (Item item : iv.list()) {
                        itemsWithType.add(new Pair<>(item, iv.getType()));
                    }
                }

                ItemFactory.INVENTORY.saveItems(itemsWithType, id, con,
                        getInventory(InventoryType.EQUIP).storeVersion(), transaction.versions());

                transaction.skills(skillWrites, id, this::snapshotSkillsForSave, true);

                SlotPurchaseService.writeCharacterCard(con, this);
                transaction.commit();
                SlotPurchaseService.completeCharacterCard(this);
                if (savedKeys != null) {
                    this.quickSlotLoaded = savedKeys;
                }
                return true;
            }
        } catch (Throwable t) {
            log.error("Error creating chr {}, level: {}, job: {}", name, level, job.getId(), t);
        }

        return false;
    }

    public void saveCharToDB() {
        if (GameConfig.getServerBoolean("use_autosave")) {
            Runnable r = () -> saveCharToDB(true);

            CharacterSaveService service = getCharacterSaveService();
            service.registerSaveCharacter(this.getId(), r);
        } else {
            saveCharToDB(true);
        }
    }

    private CharacterSaveService getCharacterSaveService() {
        return (CharacterSaveService) getWorldServer().getServiceAccess(WorldServices.SAVE_CHARACTER);
    }

    /** 商店先核对完整差额，只有实际交付成功才结算。调用方持有角色同步锁。 */
    public boolean settleShop(long delta, BooleanSupplier delivery) {
        return settleMeso(delta, delivery, true);
    }

    /** 交易拿到两名角色的存档锁后，排除已被替换的连接和等待重载的角色。 */
    public boolean ownsTradeSession(Client session) {
        return Thread.holdsLock(this) && !merchantReloadRequired && pendingWalletCheck == null
                && session != null && session == getClient() && session.getPlayer() == this
                && session.getAccID() == accountId && session.isSessionActive()
                && SessionCoordinator.getInstance().ownsOnlineClient(session);
    }

    /** 仓库刚取出的物品或金币也可能在本次面交中转手。只连带保存未落库的仓库。 */
    public record TradeStorage(Storage storage, long version) {}

    public TradeStorage pendingTradeStorage() {
        if (!Thread.holdsLock(this)) throw new IllegalStateException();
        long version = storageVersion.get();
        return storage != null && savedStorageVersion != version ? new TradeStorage(storage, version) : null;
    }

    public void tradeStorageCommitted(TradeStorage saved) {
        if (!Thread.holdsLock(this)) throw new IllegalStateException();
        if (saved != null && saved.storage() == storage) savedStorageVersion = saved.version();
    }

    /** 面交两侧均落账后由 Trade 发余额通知；嵌套校验期间不发包。 */
    public boolean settleTrade(long debit, long credit, BooleanSupplier delivery) {
        // 两个非负 long 的差不会溢出。锁内仍须全额支付，不能用对方的钱补足自己的报价。
        return debit >= 0 && credit >= 0 && settleMeso(credit - debit,
                () -> meso.get() >= debit && delivery.getAsBoolean(), false);
    }

    private boolean settleMeso(long delta, BooleanSupplier delivery, boolean notify) {
        if (!Thread.holdsLock(this) || merchantReloadRequired || pendingWalletCheck != null
                || !petLock.tryLock()) return false;
        long next;
        try {
            long current = meso.get();
            if (current < 0 || delta == Long.MIN_VALUE || (delta < 0 && current < -delta)
                    || (delta > 0 && current > Long.MAX_VALUE - delta)) return false;
            if (!delivery.getAsBoolean()) return false;
            next = meso.addAndGet(delta);
        } finally {
            petLock.unlock();
        }
        if (notify && delta != 0) updateSingleStat(Stat.MESO, next);
        return true;
    }

    /** 与 saveCharToDB 同步。回调只可做内存搬移，不能在钱袋锁内读库、发包或等待背包锁。 */
    public synchronized boolean transferStorage(long delta, BooleanSupplier move) {
        if (merchantReloadRequired || pendingWalletCheck != null || !petLock.tryLock()) return false;
        try {
            long balance = meso.get();
            if (delta == Long.MIN_VALUE || balance < 0 || (delta < 0 && balance < -delta)
                    || (delta > 0 && balance > Long.MAX_VALUE - delta)) return false;
            if (!move.getAsBoolean()) return false;
            meso.set(balance + delta);
            setUsedStorage();
            return true;
        } finally {
            petLock.unlock();
        }
    }

    private transient volatile boolean merchantReloadRequired;

    /** 扩栏与角色存档共用角色监视器。上次钱包状态未核实时不可继续结算。 */
    public boolean readyForSlotPurchase() {
        return Thread.holdsLock(this) && !merchantReloadRequired && pendingWalletCheck == null && isLoggedIn();
    }

    public void requireSlotPurchaseReload() {
        requireInventoryReload();
    }

    /** 提交结果未知或提交后内存投影失败时，冻结旧背包，等待从数据库重载。 */
    public synchronized void requireInventoryReload() {
        merchantReloadRequired = true;
    }

    public boolean requiresMerchantReload() {
        return merchantReloadRequired;
    }

    public void saveCharToDB(boolean notAutosave) {
        saveCharToDB(notAutosave, null);
    }

    // 领取寄存与原角色存档共用事务。背包和钱包锁都不跨 JDBC 调用。
    public synchronized boolean saveCharToDB(boolean notAutosave, FredrickProcessor.Claim claim) {
        return saveWithSettlement(notAutosave, claim, null);
    }

    public synchronized boolean saveAuction(AuctionSettlement auction) {
        return saveInventory(auction);
    }

    /** 背包、钱包与业务记录共用存档事务，确认提交后才能修改在线投影。 */
    public synchronized boolean saveInventory(InventorySettlement settlement) {
        return settlement != null && saveWithSettlement(true, null, settlement);
    }

    private final CharacterDataStore.Checkpoint detailCheckpoint = new CharacterDataStore.Checkpoint();

    public boolean nextAutosaveIsFull() {
        return detailCheckpoint.nextIsFull(getId());
    }

    public boolean nextAutosaveNeedsContainerBaseline() {
        return detailCheckpoint.needsContainerBaseline(getId());
    }

    public CharacterDataStore.SaveStats detailSaveStats() {
        return detailCheckpoint.stats();
    }

    /** 仅自动保存可以复用上次提交的明细。交易、退出和手动存档仍完整写入。 */
    public synchronized boolean saveIncremental() {
        if (!loggedIn) return false;
        return saveWithSettlement(false, null, null, true);
    }

    private boolean saveWithSettlement(boolean notAutosave, FredrickProcessor.Claim claim,
                                       InventorySettlement settlement) {
        return saveWithSettlement(notAutosave, claim, settlement, false);
    }

    private boolean saveWithSettlement(boolean notAutosave, FredrickProcessor.Claim claim,
                                       InventorySettlement settlement, boolean incremental) {
        if (!loggedIn) {
            // 如果已经退出登录，取消自动保存当前角色任务
            CharacterSaveService service = getCharacterSaveService();
            service.unregisterSaveCharacter(this.getId());
            return false;
        }

        // 无法判定上次入账结果时，不能让旧内存覆盖已提交的钱包。
        if (!reconcileWallet()) return false;
        if (claim != null && !claim.matches(this)) return false;
        if (settlement != null && !settlement.matches(this)) return false;
        log.info(I18nUtil.getLogMessage(notAutosave ? "Character.saveCharToDB.info1" : "Character.saveCharToDB.info2"), name);

        Server.getInstance().updateCharacterEntry(this);

        try (Connection con = DatabaseConnection.getConnection()) {
            try (var transaction = new CharacterDataStore.SaveTransaction(con)) {
                var details = transaction.details(detailCheckpoint, id, incremental);
                CharacterSaveData row = new CharacterSaveData();
                row.setLevel(level);    // thanks CanIGetaPR for noticing an unnecessary "level" limitation when persisting DB data
                row.setFame(fame);

                effLock.lock();
                statWlock.lock();
                try {
                    row.setStr(attrStr);
                    row.setDex(attrDex);
                    row.setLuk(attrLuk);
                    row.setIntelligence(attrInt);
                    row.setExp(Math.abs(exp.get()));
                    row.setGachaExp(Math.abs(gachaExp.get()));
                    row.setHp(hp);
                    row.setMp(mp);
                    row.setMaxHp(maxHp);
                    row.setMaxMp(maxMp);

                    StringBuilder sps = new StringBuilder();
                    for (int j : remainingSp) {
                        sps.append(j);
                        sps.append(",");
                    }
                    String sp = sps.toString();
                    row.setSp(sp.substring(0, sp.length() - 1));

                    row.setAp(remainingAp);
                } finally {
                    statWlock.unlock();
                    effLock.unlock();
                }

                row.setGm(gmLevel);
                row.setSkinColor(skinColor.getId());
                row.setGender(gender);
                row.setJob(job.getId());
                row.setHair(hair);
                row.setFace(face);
                if (map == null || (cashShop != null && cashShop.isOpened())) {
                    row.setMap(mapId);
                } else {
                    if (map.getForcedReturnId() != MapId.NONE) {
                        row.setMap(map.getForcedReturnId());
                    } else {
                        row.setMap(getHp() < 1 ? map.getReturnMapId() : map.getId());
                    }
                }
                row.setMeso(settlement == null ? meso.get() : settlement.nextBalance());
                row.setHpMpUsed(hpMpApUsed);
                if (map == null || map.getId() == MapId.CRIMSONWOOD_VALLEY_1 || map.getId() == MapId.CRIMSONWOOD_VALLEY_2) {  // reset to first spawnpoint on those maps
                    row.setSpawnPoint(0);
                } else {
                    Portal closest = map.findClosestPlayerSpawnpoint(getPosition());
                    if (closest != null) {
                        row.setSpawnPoint(closest.getId());
                    } else {
                        row.setSpawnPoint(0);
                    }
                }

                prtLock.lock();
                try {
                    if (party != null) {
                        row.setParty(party.getId());
                    } else {
                        row.setParty(-1);
                    }
                } finally {
                    prtLock.unlock();
                }

                row.setBuddyCapacity(buddylist.getCapacity());
                if (messenger != null) {
                    row.setMessengerId(messenger.getId());
                    row.setMessengerPosition(messengerPosition);
                } else {
                    row.setMessengerId(0);
                    row.setMessengerPosition(4);
                }
                if (mapleMount != null) {
                    row.setMountLevel(mapleMount.getLevel());
                    row.setMountExp(mapleMount.getExp());
                    row.setMountTiredness(mapleMount.getTiredness());
                } else {
                    row.setMountLevel(1);
                    row.setMountExp(0);
                    row.setMountTiredness(0);
                }
                row.setEquipSlots(getSlots(1));
                row.setUseSlots(getSlots(2));
                row.setSetupSlots(getSlots(3));
                row.setEtcSlots(getSlots(4));

                monsterBook.saveCards(con, id);

                row.setMonsterBookCover(bookCover);
                row.setVanquisherStage(vanquisherStage);
                row.setDojoPoints(dojoPoints);
                row.setLastDojoStage(dojoStage);
                row.setFinishedDojoTutorial(finishedDojoTutorial ? 1 : 0);
                row.setVanquisherKills(vanquisherKills);
                row.setMatchCardWins(matchcardwins);
                row.setMatchCardLosses(matchcardlosses);
                row.setMatchCardTies(matchcardties);
                row.setOmokWins(omokwins);
                row.setOmokLosses(omoklosses);
                row.setOmokTies(omokties);
                row.setDataString(dataString);
                row.setFquest(questFame);
                row.setJailExpire(jailExpiration);
                row.setPartnerId(partnerId);
                row.setMarriageItemId(marriageItemId);
                row.setLastExpGainTime(new Timestamp(lastExpGainTime));
                row.setAriantPoints(ariantPoints);
                row.setPartySearch(canRecvPartySearchInvite);
                row.setLimitBreak(limitBreak);   // 破功值持久化（角色属性，非全局 cap）
                row.setId(id);

                int updated = BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> mapper.updateCharacter(row));
                if (updated != 1) throw new SQLException();

                List<Pet> petList = new LinkedList<>();
                petLock.lock();
                try {
                    for (int i = 0; i < 3; i++) {
                        if (pets[i] != null) {
                            petList.add(pets[i]);
                        }
                    }
                } finally {
                    petLock.unlock();
                }

                // 召唤列表和现金栏共享宠物实例，按数据库身份核对并只保存一次。
                for (Item item : getInventory(InventoryType.CASH).list()) {
                    if (item.getPet() != null) petList.add(item.getPet());
                }
                var savedPets = Pet.saveToDb(con, petList);
                var savedHexa = HexaMatrixService.saveToDb(con, getId());

                var keys = new ArrayList<CharacterSaveRows.Key>(keymap.size());
                for (Entry<Integer, KeyBinding> entry : keymap.entrySet()) {
                    keys.add(new CharacterSaveRows.Key(entry.getKey(), entry.getValue().getType(), entry.getValue().getAction()));
                }
                final byte[] savedKeys = saveQuickSlots(con);
                // 宏按位置保留空洞，整组快照在同一事务中替换。
                final SkillMacro[] savedMacros = snapshotMacros();
                var macros = new ArrayList<CharacterSaveRows.Macro>(savedMacros.length);
                for (int i = 0; i < savedMacros.length; i++) {
                    SkillMacro macro = savedMacros[i];
                    if (macro != null) {
                        macros.add(new CharacterSaveRows.Macro(macro.getSkill1(), macro.getSkill2(), macro.getSkill3(),
                                macro.getName(), macro.getShout(), i));
                    }
                }
                details.actions(keys, macros);

                List<Pair<Item, InventoryType>> itemsWithType = new ArrayList<>();
                for (Inventory iv : inventory) {
                    for (Item item : iv.list()) {
                        itemsWithType.add(new Pair<>(item, iv.getType()));
                    }
                }

                // Items
                if (claim != null) claim.beforeSave(con, this);
                if (claim != null && !claim.transfer().project(itemsWithType)) throw new SQLException();
                if (settlement != null) {
                    settlement.beforeSave(con);
                    if (!settlement.project(itemsWithType)) throw new SQLException();
                }
                ItemFactory.INVENTORY.saveItems(itemsWithType, id, con,
                        getInventory(InventoryType.EQUIP).storeVersion(), transaction.versions());

                transaction.skills(skillWrites, id, this::snapshotSkillsForSave, false);

                var locations = new ArrayList<CharacterSaveRows.Location>();
                for (SavedLocationType type : SavedLocationType.values()) {
                    var location = savedLocations[type.ordinal()];
                    if (location != null) {
                        locations.add(new CharacterSaveRows.Location(type.name(), location.getMapId(), location.getPortal()));
                    }
                }
                var rocks = new ArrayList<CharacterSaveRows.Rock>();
                for (int i = 0; i < getTrockSize(); i++) {
                    int mapId = trockmaps.get(i);
                    if (mapId != MapId.NONE) rocks.add(new CharacterSaveRows.Rock(mapId, 0));
                }
                for (int i = 0; i < getVipTrockSize(); i++) {
                    int mapId = viptrockmaps.get(i);
                    if (mapId != MapId.NONE) rocks.add(new CharacterSaveRows.Rock(mapId, 1));
                }
                var buddies = new ArrayList<CharacterSaveRows.Buddy>();
                for (BuddylistEntry buddy : buddylist.getBuddies()) {
                    if (buddy.isVisible()) buddies.add(new CharacterSaveRows.Buddy(buddy.getCharacterId(), buddy.getGroup()));
                }
                var areas = new ArrayList<CharacterSaveRows.Area>();
                for (var area : area_info.entrySet()) {
                    areas.add(new CharacterSaveRows.Area(area.getKey(), area.getValue()));
                }
                String jar = potionJar.save();
                if (jar != null && !area_info.containsKey(PotionJar.AREA)) {
                    areas.add(new CharacterSaveRows.Area(PotionJar.AREA, jar));
                }

                List<CharacterSaveRows.Event> eventRows = null;
                if (events != null) {
                    eventRows = new ArrayList<>();
                    for (var entry : events.entrySet()) {
                        eventRows.add(new CharacterSaveRows.Event(entry.getKey(), entry.getValue().getInfo()));
                    }
                }
                var questRows = new ArrayList<CharacterSaveRows.Quest>();
                for (QuestStatus quest : getQuestValues()) {
                    questRows.add(new CharacterSaveRows.Quest(quest.getQuest().getId(), quest.getStatus().getId(),
                            (int) (quest.getCompletionTime() / 1000), quest.getExpirationTime(), quest.getForfeited(),
                            quest.getCompleted(), new LinkedHashMap<>(quest.getProgress()), new ArrayList<>(quest.getMedalMaps())));
                }
                details.details(locations, rocks, buddies, areas, eventRows, questRows);

                FamilyEntry familyEntry = getFamilyEntry(); //save family rep
                if (familyEntry != null) {
                    if (familyEntry.saveReputation(con)) {
                        familyEntry.savedSuccessfully();
                    }
                    FamilyEntry senior = familyEntry.getSenior();
                    if (senior != null && senior.getChr() == null) { //only save for offline family members
                        if (senior.saveReputation(con)) {
                            senior.savedSuccessfully();
                        }
                        senior = senior.getSenior(); //save one level up as well
                        if (senior != null && senior.getChr() == null) {
                            if (senior.saveReputation(con)) {
                                senior.savedSuccessfully();
                            }
                        }
                    }

                }

                if (cashShop != null) {
                    cashShop.save(con, transaction.versions());
                }

                long savingVersion = storageVersion.get();
                boolean savingStorage = storage != null && savedStorageVersion != savingVersion;
                if (savingStorage) storage.saveToDB(con, transaction.versions());

                if (claim != null) {
                    claim.write(con, this);
                    // commit 抛错时结果可能未知。未成功同步内存前拒绝后续交易和旧状态回写。
                    merchantReloadRequired = true;
                }
                if (settlement != null) {
                    settlement.write(con, this);
                    merchantReloadRequired = true;
                }
                transaction.commit();
                savedPets.run();
                savedHexa.run();
                if (savingStorage) savedStorageVersion = savingVersion;
                if (settlement != null) {
                    if (!petLock.tryLock()) return false;
                    try {
                        if (!settlement.complete(this)) return false;
                        meso.set(settlement.nextBalance());
                        merchantReloadRequired = false;
                    } finally {
                        petLock.unlock();
                    }
                }
                if (claim != null) {
                    if (!completeClaim(claim)) return false;
                    merchantReloadRequired = false;
                }
                if (savedKeys != null) {
                    this.quickSlotLoaded = savedKeys;
                }
            }
        } catch (Exception e) {
            log.error("Error saving chr {}, level: {}, job: {}", name, level, job.getId(), e);
            return false;
        }
        return true;
    }

    private boolean completeClaim(FredrickProcessor.Claim claim) {
        if (!petLock.tryLock()) return false;
        try {
            long amount = Math.addExact(meso.get(), claim.net());
            if (amount < 0 || !claim.transfer().apply(() -> true)) return false;
            meso.set(amount);
            merchantmeso = 0;
            return true;
        } finally {
            petLock.unlock();
        }
    }

    public void sendPolice(int greason, String reason, int duration) {
        sendPacket(PacketCreator.sendPolice(String.format("You have been blocked by the#b %s Police for %s.#k", "Cosmic", reason)));
        this.banned = true;
        TimerManager.getInstance().schedule(() -> client.disconnect(false, false), duration);
    }

    public void sendPolice(String text) {
        final String message = getName() + " received this - " + text;
        if (Server.getInstance().isGmOnline(this.getWorld())) { //Alert and log if a GM is online
            Server.getInstance().broadcastGMMessage(this.getWorld(), PacketCreator.sendYellowTip(message));
        } else { //Auto DC and log if no GM is online
            client.disconnect(false, false);
        }
        log.info(message);
        //Server.getInstance().broadcastGMMessage(0, PacketCreator.serverNotice(1, getName() + " received this - " + text));
        //sendPacket(PacketCreator.sendPolice(text));
        //this.isbanned = true;
        //TimerManager.getInstance().schedule(new Runnable() {
        //    @Override
        //    public void run() {
        //        client.disconnect(false, false);
        //    }
        //}, 6000);
    }

    public void sendKeymap() {
        sendPacket(PacketCreator.getKeymap(keymap));
    }

    public void sendQuickmap() {
        // send quickslots to user
        QuickslotBinding pQuickslotKeyMapped = this.quickSlotKeyMapped;

        if (pQuickslotKeyMapped == null) {
            pQuickslotKeyMapped = new QuickslotBinding(QuickslotBinding.DEFAULT_QUICKSLOTS);
        }

        this.sendPacket(PacketCreator.QuickslotMappedInit(pQuickslotKeyMapped));
    }

    public void sendMacros() {
        // Always send the macro packet to fix a client side bug when switching characters.
        sendPacket(PacketCreator.getMacros(snapshotMacros()));
    }

    public void setBuddyCapacity(int capacity) {
        buddylist.setCapacity(capacity);
        sendPacket(PacketCreator.updateBuddyCapacity(capacity));
    }

    public void setBuffedValue(BuffStat effect, int value) {
        effLock.lock();
        chrLock.lock();
        try {
            BuffStatValueHolder mbsvh = effects.get(effect);
            if (mbsvh == null) {
                return;
            }
            mbsvh.value = value;
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public void setChalkboard(String text) {
        this.chalktext = text;
    }

    public void setDojoEnergy(int x) {
        this.dojoEnergy = Math.min(x, 10000);
    }


    public void setEventInstance(EventInstanceManager eventInstance) {
        evtLock.lock();
        try {
            this.eventInstance = eventInstance;
        } finally {
            evtLock.unlock();
        }
    }

    public void setExp(long amount) {
    	this.exp.set(amount);
    }

    public void setGachaExp(long exp) {
    	this.gachaExp.set(exp);
    }

    public void finishDojoTutorial() {
        this.finishedDojoTutorial = true;
    }

    public void setGM(int level) {
        this.gmLevel = level;
    }

    public void setHasMerchant(boolean set) {
        characterService.update(CharactersDO.builder()
                .id(id)
                .hasmerchant(set)
                .build());
        hasMerchant = set;
    }

    public void addMerchantMesos(long add) {
        setMerchantMeso(merchantmeso + add);
    }

    public void setMerchantMeso(long set) {
        characterService.update(CharactersDO.builder()
                .id(id)
                .merchantmesos(set)
                .build());
        merchantmeso = set;
    }

    /** 过期领取事务已清零旧余额，仅同步仍属于该次关店的内存投影。 */
    public synchronized void expireMerchantMeso(long expected) {
        if (!hasMerchant() && merchantmeso == expected) merchantmeso = 0;
    }

    public synchronized void withdrawMerchantMesos() {
        long merchantMeso = this.getMerchantNetMeso();
        long playerMeso = this.getMeso();

        if (merchantMeso > 0) {
            this.gainMeso(merchantMeso, false);
            this.setMerchantMeso(0);
        } else {
            long nextMeso = playerMeso + merchantMeso;

            if (nextMeso < 0) {
                this.gainMeso(-playerMeso, false);
                this.setMerchantMeso(merchantMeso + playerMeso);
            } else {
                this.gainMeso(merchantMeso, false);
                this.setMerchantMeso(0);
            }
        }
    }

    public void hpChangeAction(int oldHp) {
        boolean playerDied = false;
        if (hp <= 0) {
            if (oldHp > hp) {
                playerDied = true;
            }
        }

        final boolean chrDied = playerDied;
        Runnable r = () -> {
            updatePartyMemberHP();    // thanks BHB (BHB88) for detecting a deadlock case within player stats.

            if (chrDied) {
                playerDead();
            } else {
                checkBerserk(isHidden());
            }
        };
        if (map != null) {
            map.registerCharacterStatUpdate(r);
        }
    }

    private Pair<Stat, Integer> calcHpRatioUpdate(int newHp, int oldHp) {
        int delta = newHp - oldHp;
        this.hp = calcHpRatioUpdate(hp, oldHp, delta);

        hpChangeAction(Short.MIN_VALUE);
        return new Pair<>(Stat.HP, hp);
    }

    private Pair<Stat, Integer> calcMpRatioUpdate(int newMp, int oldMp) {
        int delta = newMp - oldMp;
        this.mp = calcMpRatioUpdate(mp, oldMp, delta);
        return new Pair<>(Stat.MP, mp);
    }

    private static int calcTransientRatio(float transientpoint) {
        int ret = (int) transientpoint;
        return !(ret <= 0 && transientpoint > 0.0f) ? ret : 1;
    }

    private Pair<Stat, Integer> calcHpRatioTransient() {
        this.hp = calcTransientRatio(transientHp * localMaxHp);

        hpChangeAction(Short.MIN_VALUE);
        return new Pair<>(Stat.HP, hp);
    }

    private Pair<Stat, Integer> calcMpRatioTransient() {
        this.mp = calcTransientRatio(transientMp * localMaxMp);
        return new Pair<>(Stat.MP, mp);
    }

    private int calcHpRatioUpdate(int curpoint, int maxpoint, int diffpoint) {
        int nextMax = Math.min(30000, maxpoint + diffpoint);

        float temp = curpoint * nextMax;
        int ret = (int) Math.ceil(temp / maxpoint);

        transientHp = (maxpoint > nextMax) ? ((float) curpoint) / maxpoint : ((float) ret) / nextMax;
        return ret;
    }

    private int calcMpRatioUpdate(int curpoint, int maxpoint, int diffpoint) {
        int nextMax = Math.min(30000, maxpoint + diffpoint);

        float temp = curpoint * nextMax;
        int ret = (int) Math.ceil(temp / maxpoint);

        transientMp = (maxpoint > nextMax) ? ((float) curpoint) / maxpoint : ((float) ret) / nextMax;
        return ret;
    }

    public boolean applyHpMpChange(int hpCon, int hpchange, int mpchange) {
        return applyHpMpChange(hpCon, hpchange, mpchange, null);
    }

    /** 血蓝足够才尝试结算弹药。回调在角色锁内执行，只可做非阻塞的内存扣减。 */
    public boolean applyHpMpChange(int hpCon, int hpchange, int mpchange, BooleanSupplier payProjectile) {
        boolean zombify = hasDisease(Disease.ZOMBIFY);

        effLock.lock();
        statWlock.lock();
        try {
            int nextHp = hp + hpchange, nextMp = mp + mpchange;
            boolean cannotApplyHp = hpchange != 0 && nextHp <= 0 && (!zombify || hpCon > 0);
            boolean cannotApplyMp = mpchange != 0 && nextMp < 0;

            if (cannotApplyHp || cannotApplyMp) {
                if (!isGM()) {
                    return false;
                }

                if (cannotApplyHp) {
                    nextHp = 1;
                }
            }

            if (payProjectile != null && !payProjectile.getAsBoolean()) return false;
            updateHpMp(nextHp, nextMp);
        } finally {
            statWlock.unlock();
            effLock.unlock();
        }

        if (GameConfig.getServerBoolean("use_server_auto_pot") || GameConfig.getServerBoolean("use_compulsory_auto_pot")) {
            float autoHpAlert, autoMpAlert;
            if (GameConfig.getServerBoolean("use_server_auto_pot")) {
                autoHpAlert = hpMpAlertService.getHpAlertPer(id);
                autoMpAlert = hpMpAlertService.getMpAlertPer(id);
            } else {
                autoHpAlert = (float) GameConfig.getServerFloat("pet_auto_hp_ratio");
                autoMpAlert = (float) GameConfig.getServerFloat("pet_auto_mp_ratio");
            }

            if (hpchange < 0) {
                KeyBinding autoHpPot = this.getKeymap().get(91);
                if (autoHpPot != null) {
                    int autoHpItemId = autoHpPot.getAction();
                    if (((float) this.getHp()) / this.getCurrentMaxHp() <= autoHpAlert) {
                        Item autoHpItem = this.getInventory(InventoryType.USE).findById(autoHpItemId);
                        if (autoHpItem != null) {
                            PetAutopotProcessor.runAutopotAction(client, autoHpItem.getPosition(), autoHpItemId);
                        }
                    }
                }
            }

            if (mpchange < 0) {
                KeyBinding autoMpPot = this.getKeymap().get(92);
                if (autoMpPot != null) {
                    int autoMpItemId = autoMpPot.getAction();
                    if (((float) this.getMp()) / this.getCurrentMaxMp() <= autoMpAlert) {
                        Item autoMpItem = this.getInventory(InventoryType.USE).findById(autoMpItemId);
                        if (autoMpItem != null) {
                            PetAutopotProcessor.runAutopotAction(client, autoMpItem.getPosition(), autoMpItemId);
                        }
                    }
                }
            }
        } else {
            if (hpchange < 0) {
                sendPacket(PacketCreator.onNotifyHPDecByField(hpchange * -1));
            }
        }

        return true;
    }

    public void setMap(int PmapId) {
        this.mapId = PmapId;
    }

    public void setMiniGamePoints(Character visitor, int winnerslot, boolean omok) {
        if (omok) {
            if (winnerslot == 1) {
                this.omokwins++;
                visitor.omoklosses++;
            } else if (winnerslot == 2) {
                visitor.omokwins++;
                this.omoklosses++;
            } else {
                this.omokties++;
                visitor.omokties++;
            }
        } else {
            if (winnerslot == 1) {
                this.matchcardwins++;
                visitor.matchcardlosses++;
            } else if (winnerslot == 2) {
                visitor.matchcardwins++;
                this.matchcardlosses++;
            } else {
                this.matchcardties++;
                visitor.matchcardties++;
            }
        }
    }

    public void setRPS(RockPaperScissor rps) {
        this.rps = rps;
    }

    public void closeRPS() {
        RockPaperScissor rps = this.rps;
        if (rps != null) {
            rps.dispose(client);
            setRPS(null);
        }
    }

    public int getDoorSlot() {
        if (doorSlot != -1) {
            return doorSlot;
        }
        return fetchDoorSlot();
    }

    public int fetchDoorSlot() {
        prtLock.lock();
        try {
            doorSlot = (party == null) ? 0 : party.getPartyDoor(this.getId());
            return doorSlot;
        } finally {
            prtLock.unlock();
        }
    }

    public void setParty(Party p) {
        prtLock.lock();
        try {
            if (p == null) {
                this.mpc = null;
                doorSlot = -1;

                party = null;
            } else {
                party = p;
            }
        } finally {
            prtLock.unlock();
        }
    }

    public short getSlots(int type) {
        return type == InventoryType.CASH.getType() ? 96 : inventory[type].getSlotLimit();
    }

    public boolean canGainSlots(int type, int slots) {
        slots += inventory[type].getSlotLimit();
        // 单栏格子上限由 game_config.inventory_slot_limit 动态配置；读不到/非法时兜底原生默认 96
        short limit = GameConfig.getServerShort("inventory_slot_limit");
        return slots <= (limit > 0 ? limit : 96);
    }

    public boolean gainSlots(int type, int slots) {
        return gainSlots(type, slots, true);
    }

    public boolean gainSlots(int type, int slots, boolean update) {
        int newLimit = gainSlotsInternal(type, slots);
        if (newLimit != -1) {
            this.saveCharToDB();
            if (update) {
                sendPacket(PacketCreator.updateInventorySlotLimit(type, newLimit));
            }
            return true;
        } else {
            return false;
        }
    }

    private int gainSlotsInternal(int type, int slots) {
        inventory[type].lockInventory();
        try {
            if (canGainSlots(type, slots)) {
                int newLimit = inventory[type].getSlotLimit() + slots;
                inventory[type].setSlotLimit(newLimit);
                return newLimit;
            } else {
                return -1;
            }
        } finally {
            inventory[type].unlockInventory();
        }
    }

    public int sellAllItemsFromName(byte invTypeId, String name) {
        //player decides from which inventory items should be sold.
        InventoryType type = InventoryType.getByType(invTypeId);

        Inventory inv = getInventory(type);
        inv.lockInventory();
        try {
            Item it = inv.findByName(name);
            if (it == null) {
                return (-1);
            }

            ItemInformationProvider ii = ItemInformationProvider.getInstance();
            return (sellAllItemsFromPosition(ii, type, it.getPosition()));
        } finally {
            inv.unlockInventory();
        }
    }

    public int sellAllItemsFromPosition(ItemInformationProvider ii, InventoryType type, short pos) {
        int mesoGain = 0;

        Inventory inv = getInventory(type);
        inv.lockInventory();
        try {
            for (short i = pos; i <= inv.getSlotLimit(); i++) {
                if (inv.getItem(i) == null) {
                    continue;
                }
                mesoGain += standaloneSell(getClient(), ii, type, i, inv.getItem(i).getQuantity());
            }
        } finally {
            inv.unlockInventory();
        }

        return (mesoGain);
    }

    private int standaloneSell(Client c, ItemInformationProvider ii, InventoryType type, short slot, short quantity) {
        if (quantity == 0) {
            quantity = 1;
        }

        Inventory inv = getInventory(type);
        inv.lockInventory();
        try {
            Item item = inv.getItem(slot);
            if (item == null) { //Basic check
                return (0);
            }

            int itemid = item.getItemId();
            if (ItemConstants.isRechargeable(itemid)) {
                quantity = item.getQuantity();
            } else if (ItemId.isWeddingToken(itemid) || ItemId.isWeddingRing(itemid)) {
                return (0);
            }

            if (quantity < 0) {
                return (0);
            }
            short iQuant = item.getQuantity();

            if (quantity <= iQuant && iQuant > 0) {
                InventoryManipulator.removeFromSlot(c, type, (byte) slot, quantity, false);
                int recvMesos = ii.getPrice(itemid, quantity);
                if (recvMesos > 0) {
                    gainMeso(recvMesos, false);
                    return (recvMesos);
                }
            }

            return (0);
        } finally {
            inv.unlockInventory();
        }
    }

    private static boolean hasMergeFlag(Item item) {
        return (item.getFlag() & ItemConstants.MERGE_UNTRADEABLE) == ItemConstants.MERGE_UNTRADEABLE;
    }

    private static void setMergeFlag(Item item) {
        short flag = item.getFlag();
        flag |= ItemConstants.MERGE_UNTRADEABLE;
        flag |= ItemConstants.UNTRADEABLE;
        item.setFlag(flag);
    }

    private List<Equip> getUpgradeableEquipped() {
        List<Equip> list = new LinkedList<>();

        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        for (Item item : getInventory(InventoryType.EQUIPPED)) {
            if (ii.isUpgradeable(item.getItemId())) {
                list.add((Equip) item);
            }
        }

        return list;
    }

    private static List<Equip> getEquipsWithStat(List<Pair<Equip, Map<StatUpgrade, Short>>> equipped, StatUpgrade stat) {
        List<Equip> equippedWithStat = new LinkedList<>();

        for (Pair<Equip, Map<StatUpgrade, Short>> eq : equipped) {
            if (eq.getRight().containsKey(stat)) {
                equippedWithStat.add(eq.getLeft());
            }
        }

        return equippedWithStat;
    }

    public boolean mergeAllItemsFromName(String name) {
        InventoryType type = InventoryType.EQUIP;

        Inventory inv = getInventory(type);
        inv.lockInventory();
        try {
            Item it = inv.findByName(name);
            if (it == null) {
                return false;
            }

            Map<StatUpgrade, Float> statups = new LinkedHashMap<>();
            mergeAllItemsFromPosition(statups, it.getPosition());

            List<Pair<Equip, Map<StatUpgrade, Short>>> upgradeableEquipped = new LinkedList<>();
            Map<Equip, List<Pair<StatUpgrade, Integer>>> equipUpgrades = new LinkedHashMap<>();
            for (Equip eq : getUpgradeableEquipped()) {
                upgradeableEquipped.add(new Pair<>(eq, eq.getStats()));
                equipUpgrades.put(eq, new LinkedList<Pair<StatUpgrade, Integer>>());
            }

            /*
            for (Entry<StatUpgrade, Float> es : statups.entrySet()) {
                System.out.println(es);
            }
            */

            for (Entry<StatUpgrade, Float> e : statups.entrySet()) {
                Double ev = Math.sqrt(e.getValue());

                Set<Equip> extraEquipped = new LinkedHashSet<>(equipUpgrades.keySet());
                List<Equip> statEquipped = getEquipsWithStat(upgradeableEquipped, e.getKey());
                float extraRate = (float) (0.2 * Math.random());

                if (!statEquipped.isEmpty()) {
                    float statRate = 1.0f - extraRate;

                    int statup = (int) Math.ceil((ev * statRate) / statEquipped.size());
                    for (Equip statEq : statEquipped) {
                        equipUpgrades.get(statEq).add(new Pair<>(e.getKey(), statup));
                        extraEquipped.remove(statEq);
                    }
                }

                if (!extraEquipped.isEmpty()) {
                    int statup = (int) Math.round((ev * extraRate) / extraEquipped.size());
                    if (statup > 0) {
                        for (Equip extraEq : extraEquipped) {
                            equipUpgrades.get(extraEq).add(new Pair<>(e.getKey(), statup));
                        }
                    }
                }
            }

            dropMessage(6, "EQUIPMENT MERGE operation results:");
            for (Entry<Equip, List<Pair<StatUpgrade, Integer>>> eqpUpg : equipUpgrades.entrySet()) {
                List<Pair<StatUpgrade, Integer>> eqpStatups = eqpUpg.getValue();
                if (!eqpStatups.isEmpty()) {
                    Equip eqp = eqpUpg.getKey();
                    setMergeFlag(eqp);

                    String showStr = " '" + ItemInformationProvider.getInstance().getName(eqp.getItemId()) + "': ";
                    String upgdStr = eqp.gainStats(eqpStatups).getLeft();

                    this.forceUpdateItem(eqp);

                    showStr += upgdStr;
                    dropMessage(6, showStr);
                }
            }

            return true;
        } finally {
            inv.unlockInventory();
        }
    }

    public void mergeAllItemsFromPosition(Map<StatUpgrade, Float> statUps, short pos) {
        Inventory inv = getInventory(InventoryType.EQUIP);
        inv.lockInventory();
        try {
            for (short i = pos; i <= inv.getSlotLimit(); i++) {
                standaloneMerge(statUps, getClient(), InventoryType.EQUIP, i, inv.getItem(i));
            }
        } finally {
            inv.unlockInventory();
        }
    }

    private void standaloneMerge(Map<StatUpgrade, Float> statUps, Client c, InventoryType type, short slot, Item item) {
        short quantity;
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        if (item == null || (quantity = item.getQuantity()) < 1 || ii.isCash(item.getItemId()) || !ii.isUpgradeable(item.getItemId()) || hasMergeFlag(item)) {
            return;
        }

        Equip e = (Equip) item;
        for (Entry<StatUpgrade, Short> s : e.getStats().entrySet()) {
            Float newVal = statUps.get(s.getKey());

            float incVal = s.getValue().floatValue();
            incVal = switch (s.getKey()) {
                case incPAD, incMAD, incPDD, incMDD -> (float) Math.log(incVal);
                default -> incVal;
            };

            if (newVal != null) {
                newVal += incVal;
            } else {
                newVal = incVal;
            }

            statUps.put(s.getKey(), newVal);
        }

        InventoryManipulator.removeFromSlot(c, type, (byte) slot, quantity, false);
    }

    public void setSlot(int slotid) {
        slots = slotid;
    }


    public void shiftPetsRight() {
        petLock.lock();
        try {
            if (pets[2] == null) {
                pets[2] = pets[1];
                pets[1] = pets[0];
                pets[0] = null;
            }
        } finally {
            petLock.unlock();
        }
    }

    private long getDojoTimeLeft() {
        return client.getChannelServer().getDojoFinishTime(map.getId()) - Server.getInstance().getCurrentTime();
    }

    public void showDojoClock() {
        if (GameConstants.isDojoBossArea(map.getId())) {
            sendPacket(PacketCreator.getClock((int) (getDojoTimeLeft() / 1000)));
        }
    }

    public void showUnderLeveledInfo(Monster mob) {
        long curTime = Server.getInstance().getCurrentTime();
        if (nextWarningTime < curTime) {
            nextWarningTime = curTime + MINUTES.toMillis(1);   // show underlevel info again after 1 minute

            showHint(I18nUtil.getMessage("Character.showUnderLeveledInfo", mob.getName(), mob.getLevel()));
        }
    }

    public void showMapOwnershipInfo(Character mapOwner) {
        long curTime = Server.getInstance().getCurrentTime();
        if (nextWarningTime < curTime) {
            nextWarningTime = curTime + MINUTES.toMillis(1); // show underlevel info again after 1 minute

            String medal = "";
            Item medalItem = mapOwner.getInventory(InventoryType.EQUIPPED).getItem((short) -49);
            if (medalItem != null) {
                medal = "<" + ItemInformationProvider.getInstance().getName(medalItem.getItemId()) + "> ";
            }

            List<String> strLines = new LinkedList<>();
            strLines.add("");
            strLines.add("");
            strLines.add("");
            strLines.add(this.getClient().getChannelServer().getServerMessage().isEmpty() ? 0 : 1, "Get off my lawn!!");

            this.sendPacket(PacketCreator.getAvatarMega(mapOwner, medal, this.getClient().getChannel(), ItemId.ROARING_TIGER_MESSENGER, strLines, true));
        }
    }

    public void showHint(String msg) {
        showHint(msg, 500);
    }

    public void showHint(String msg, int length) {
        client.announceHint(msg, length);
    }

    public void silentGiveBuffs(List<Pair<Long, PlayerBuffValueHolder>> buffs) {
        for (Pair<Long, PlayerBuffValueHolder> mbsv : buffs) {
            PlayerBuffValueHolder mbsvh = mbsv.getRight();
            mbsvh.effect.silentApplyBuff(this, mbsv.getLeft());
        }
    }

    public void silentPartyUpdate() {
        silentPartyUpdateInternal(getParty());
    }

    private void silentPartyUpdateInternal(Party chrParty) {
        if (chrParty != null) {
            getWorldServer().updateParty(chrParty.getId(), PartyOperation.SILENT_UPDATE, getMPC());
        }
    }

    public boolean skillIsCooling(int skillId) {
        effLock.lock();
        chrLock.lock();
        try {
            return coolDowns.containsKey(Integer.valueOf(skillId));
        } finally {
            chrLock.unlock();
            effLock.unlock();
        }
    }

    public void runPetFullnessSchedule(int petId) {
        Pet pet = getPet(getPetIndex(petId));
        if (pet == null || pet.getUniqueId() != petId || !pet.isSummoned()) {
            return;
        }

        int newFullness = pet.getFullness() - PetDataFactory.getHunger(pet.getItemId());
        if (newFullness <= 5) {
            pet.setFullness(15);
            unEquipPet(pet, true, true);
            dropMessage(6, I18nUtil.getMessage("Character.runFullnessSchedule"));
        } else {
            pet.setFullness(newFullness);
            pet.saveToDb();
        }

        // 收宠包不含饱食度。两条路径都按唯一编号刷新现金栏，不能沿用宠物原来的背包位置。
        Item cashPet = getInventory(InventoryType.CASH).findByCashId(petId);
        if (cashPet != null && cashPet.getPetId() == petId && cashPet.getPet() != null) {
            forceUpdateItem(cashPet);
        }
    }

    public boolean runTirednessSchedule() {
        if (mapleMount != null) {
            int tiredness = mapleMount.incrementAndGetTiredness();

            this.getMap().broadcastMessage(PacketCreator.updateMount(this.getId(), mapleMount, false));
            if (tiredness > 99) {
                mapleMount.setTiredness(99);
                this.dispelSkill(this.getJobType() * 10000000 + 1004);
                this.dropMessage(6, I18nUtil.getMessage("Character.runTirednessSchedule"));
                return false;
            }
        }

        return true;
    }

    public void startMapEffect(String msg, int itemId) {
        startMapEffect(msg, itemId, 30000);
    }

    public void startMapEffect(String msg, int itemId, int duration) {
        final MapEffect mapEffect = new MapEffect(msg, itemId);
        sendPacket(mapEffect.makeStartData());
        TimerManager.getInstance().schedule(() -> sendPacket(mapEffect.makeDestroyData()), duration);
    }

    /** 先发送插入/移除，再按新槽位刷新已移位宠物的名牌和聊天气泡。 */
    public void refreshShiftedPetGear(int firstSlot, boolean shiftedRight) {
        Pet[] roster = getPets();
        for (byte slot = (byte) firstSlot; slot < roster.length; slot++) {
            Pet shifted = roster[slot];
            if (shifted == null || !shifted.isSummoned()) continue;
            byte previous = (byte) (shiftedRight ? slot - 1 : slot + 1);
            if (hasPetNameTag(previous) != hasPetNameTag(slot)
                    || hasPetChatballoon(previous) != hasPetChatballoon(slot)) {
                // 旧端只从召唤包更新已移位宠物的名牌和气泡。
                getMap().broadcastPetUpdate(this, PacketCreator.showPetWithGear(this, shifted));
            } else {
                // 插入和收回已在客户端移动队列，仅更新外观以保留动作与发言。
                getMap().broadcastPetUpdate(this, List.of(PacketCreator.petGear(this, shifted, slot)));
            }
        }
    }

    public void unEquipAllPets() {
        // 每次收起都会压缩槽位，遍历快照避免跳过第二只。
        for (Pet pet : getPets()) {
            if (pet != null) {
                unEquipPet(pet, true);
            }
        }
    }

    public void unEquipPet(Pet pet, boolean shift_left) {
        unEquipPet(pet, shift_left, false);
    }

    public void unEquipPet(Pet pet, boolean shift_left, boolean hunger) {
        byte petIdx = this.getPetIndex(pet);
        Pet chrPet = this.getPet(petIdx);
        if (chrPet == null || chrPet.getUniqueId() != pet.getUniqueId()) return;
        chrPet.setSummoned(false);
        chrPet.saveToDb();

        this.getClient().getWorldServer().unregisterPetHunger(this, petIdx);
        getMap().broadcastPetUpdate(this, List.of(PacketCreator.showPet(this, pet, true, hunger)));

        removePet(pet, shift_left);
        if (shift_left) refreshShiftedPetGear(petIdx, false);
        commitExcludedItems();

        sendPacket(PacketCreator.petStatUpdate(this));
        refreshWornStats();
        enableActions();
    }

    private SkillMacro[] snapshotMacros() {
        synchronized (skillMacros) {
            SkillMacro[] snapshot = new SkillMacro[skillMacros.length];
            for (int i = 0; i < snapshot.length; i++) {
                SkillMacro macro = skillMacros[i];
                if (macro != null) {
                    snapshot[i] = new SkillMacro(macro.getSkill1(), macro.getSkill2(), macro.getSkill3(),
                            macro.getName(), macro.getShout(), i);
                }
            }
            return snapshot;
        }
    }

    public void replaceMacros(SkillMacro[] replacement) {
        if (replacement.length != skillMacros.length) {
            return;
        }
        synchronized (skillMacros) {
            System.arraycopy(replacement, 0, skillMacros, 0, skillMacros.length);
        }
    }

    public void updateMacros(int position, SkillMacro updateMacro) {
        synchronized (skillMacros) {
            skillMacros[position] = updateMacro;
        }
    }

    // 轮回碑石：读取当前宏用于清理 1005/1021 残留键位（对齐 master API）
    public SkillMacro getSkillMacro(int position) {
        if (position < 0 || position >= skillMacros.length) {
            return null;
        }
        synchronized (skillMacros) {
            return skillMacros[position];
        }
    }

    public void updatePartyMemberHP() {
        prtLock.lock();
        try {
            updatePartyMemberHPInternal();
        } finally {
            prtLock.unlock();
        }
    }

    private void updatePartyMemberHPInternal() {
        if (party != null) {
            int curmaxhp = getCurrentMaxHp();
            int curhp = getHp();
            for (Character partychar : this.getPartyMembersOnSameMap()) {
                partychar.sendPacket(PacketCreator.updatePartyMemberHP(getId(), curhp, curmaxhp));
            }
        }
    }

    public void setQuestProgress(int id, int infoNumber, String progress) {
        Quest q = Quest.getInstance(id);
        QuestStatus qs = getQuest(q);

        if (qs.getInfoNumber() == infoNumber && infoNumber > 0) {
            Quest iq = Quest.getInstance(infoNumber);
            QuestStatus iqs = getQuest(iq);
            iqs.setProgress(0, progress);
        } else {
            qs.setProgress(infoNumber, progress);   // quest progress is thoroughly a string match, infoNumber is actually another questid
        }

        announceUpdateQuest(DelayedQuestUpdate.UPDATE, qs, false);
        if (qs.getInfoNumber() > 0) {
            announceUpdateQuest(DelayedQuestUpdate.UPDATE, qs, true);
        }
        NpcVisibility.refresh(this, id);
    }

    public void awardQuestPoint(int awardedPoints) {
        if (GameConfig.getServerInt("quest_point_requirement") < 1 || awardedPoints < 1) {
            return;
        }

        int delta;
        synchronized (quests) {
            questFame += awardedPoints;

            delta = questFame / GameConfig.getServerInt("quest_point_requirement");
            questFame %= GameConfig.getServerInt("quest_point_requirement");
        }

        if (delta > 0) {
            gainFame(delta);
        }
    }

    private void announceUpdateQuestInternal(Character chr, Pair<DelayedQuestUpdate, Object[]> questUpdate) {
        Object[] objs = questUpdate.getRight();

        switch (questUpdate.getLeft()) {
            case UPDATE:
                sendPacket(PacketCreator.updateQuest(chr, (QuestStatus) objs[0], (Boolean) objs[1]));
                break;

            case FORFEIT:
                sendPacket(PacketCreator.forfeitQuest((Short) objs[0]));
                break;

            case COMPLETE:
                sendPacket(PacketCreator.completeQuest((Short) objs[0], (Long) objs[1]));
                break;

            case INFO:
                QuestStatus qs = (QuestStatus) objs[0];
                sendPacket(PacketCreator.updateQuestInfo(qs.getQuest().getId(), qs.getNpc()));
                break;
        }
    }

    public void announceUpdateQuest(DelayedQuestUpdate questUpdateType, Object... params) {
        Pair<DelayedQuestUpdate, Object[]> p = new Pair<>(questUpdateType, params);
        Client c = this.getClient();
        if (c.getQM() != null || c.getCM() != null) {
            synchronized (npcUpdateQuests) {
                npcUpdateQuests.add(p);
            }
        } else {
            announceUpdateQuestInternal(this, p);
        }
    }

    public void flushDelayedUpdateQuests() {
        List<Pair<DelayedQuestUpdate, Object[]>> qmQuestUpdateList;

        synchronized (npcUpdateQuests) {
            qmQuestUpdateList = new ArrayList<>(npcUpdateQuests);
            npcUpdateQuests.clear();
        }

        for (Pair<DelayedQuestUpdate, Object[]> q : qmQuestUpdateList) {
            announceUpdateQuestInternal(this, q);
        }
    }

    public void updateQuestStatus(QuestStatus qs) {
        synchronized (quests) {
            quests.put(qs.getQuestID(), qs);
        }
        if (qs.getStatus().equals(QuestStatus.Status.STARTED)) {
            announceUpdateQuest(DelayedQuestUpdate.UPDATE, qs, false);
            if (qs.getInfoNumber() > 0) {
                announceUpdateQuest(DelayedQuestUpdate.UPDATE, qs, true);
            }
            announceUpdateQuest(DelayedQuestUpdate.INFO, qs);
        } else if (qs.getStatus().equals(QuestStatus.Status.COMPLETED)) {
            Quest mquest = qs.getQuest();
            short questid = mquest.getId();
            if (!mquest.isSameDayRepeatable() && !Quest.isExploitableQuest(questid)) {
                awardQuestPoint(GameConfig.getServerInt("quest_point_per_quest_complete"));
            }
            qs.setCompleted(qs.getCompleted() + 1);   // Jayd's idea - count quest completed

            announceUpdateQuest(DelayedQuestUpdate.COMPLETE, questid, qs.getCompletionTime());
            //announceUpdateQuest(DelayedQuestUpdate.INFO, qs); // happens after giving rewards, for non-next quests only
        } else if (qs.getStatus().equals(QuestStatus.Status.NOT_STARTED)) {
            announceUpdateQuest(DelayedQuestUpdate.UPDATE, qs, false);
            if (qs.getInfoNumber() > 0) {
                announceUpdateQuest(DelayedQuestUpdate.UPDATE, qs, true);
            }
            // reminder: do not reset quest progress of infoNumbers, some quests cannot backtrack
        }
        NpcVisibility.refresh(this, qs.getQuestID());
    }

    public void cancelQuestExpirationTask() {
        evtLock.lock();
        try {
            if (questExpireTask != null) {
                questExpireTask.cancel(false);
                questExpireTask = null;
            }
        } finally {
            evtLock.unlock();
        }
    }

    public void forfeitExpirableQuests() {
        evtLock.lock();
        try {
            for (Quest quest : questExpirations.keySet()) {
                quest.forfeit(this);
            }

            questExpirations.clear();
        } finally {
            evtLock.unlock();
        }
    }

    public void questExpirationTask() {
        evtLock.lock();
        try {
            if (!questExpirations.isEmpty()) {
                if (questExpireTask == null) {
                    questExpireTask = TimerManager.getInstance().register(this::runQuestExpireTask, SECONDS.toMillis(10));
                }
            }
        } finally {
            evtLock.unlock();
        }
    }

    private void runQuestExpireTask() {
        evtLock.lock();
        try {
            long timeNow = Server.getInstance().getCurrentTime();
            List<Quest> expireList = new LinkedList<>();

            for (Entry<Quest, Long> qe : questExpirations.entrySet()) {
                if (qe.getValue() <= timeNow) {
                    expireList.add(qe.getKey());
                }
            }

            if (!expireList.isEmpty()) {
                for (Quest quest : expireList) {
                    quest.expireQuest(this);
                    questExpirations.remove(quest);
                }

                if (questExpirations.isEmpty()) {
                    questExpireTask.cancel(false);
                    questExpireTask = null;
                }
            }
        } finally {
            evtLock.unlock();
        }
    }

    private void registerQuestExpire(Quest quest, long time) {
        evtLock.lock();
        try {
            if (questExpireTask == null) {
                questExpireTask = TimerManager.getInstance().register(this::runQuestExpireTask, SECONDS.toMillis(10));
            }

            questExpirations.put(quest, Server.getInstance().getCurrentTime() + time);
        } finally {
            evtLock.unlock();
        }
    }

    public void questTimeLimit(final Quest quest, int seconds) {
        registerQuestExpire(quest, SECONDS.toMillis(seconds));
        sendPacket(PacketCreator.addQuestTimeLimit(quest.getId(), (int) SECONDS.toMillis(seconds)));
    }

    public void questTimeLimit2(final Quest quest, long expires) {
        long timeLeft = expires - System.currentTimeMillis();

        if (timeLeft <= 0) {
            quest.expireQuest(this);
        } else {
            registerQuestExpire(quest, timeLeft);
        }
    }

    public void updateSingleStat(Stat stat, long newval) {
        updateSingleStat(stat, newval, false);
    }

    private void updateSingleStat(Stat stat, long newval, boolean itemReaction) {
        sendPacket(PacketCreator.updatePlayerStats(Collections.singletonList(new Pair<>(stat, Long.valueOf(newval))), itemReaction, this));
    }

    public void sendPacket(Packet packet) {
        if (client != null) {
            client.sendPacket(packet);
        }
    }

    @Override
    public int getObjectId() {
        return getId();
    }

    @Override
    public MapObjectType getType() {
        return MapObjectType.PLAYER;
    }

    @Override
    public void sendDestroyData(Client client) {
        client.sendPacket(PacketCreator.removePlayerFromMap(this.getObjectId()));
    }

    @Override
    public void sendSpawnData(Client client) {
        for (Packet packet : spawnPackets(client, false)) client.sendPacket(packet);
    }

    // Build for one observer only. The map validates both visits again before queueing.
    public List<Packet> spawnPackets(Client client, boolean enteringField) {
        Character observer = client.getPlayer();
        boolean hidden = isHidden();
        if (observer == null || (hidden && !observer.isGM())) return List.of();
        List<Packet> spawn = PacketCreator.spawnPlayerWithPetGear(client, this, enteringField);
        if (enteringField && !hidden) return spawn;
        boolean chair = !enteringField && buffEffects.containsKey(getJobMapChair(job));
        List<Packet> packets = new ArrayList<>(spawn);
        if (!enteringField) {
            // 2026-12-24 元素属性伤害系统：进图/视野内出生下发 0x374D（triggerBurst=0），
            // 远端玩家据此渲染元素公转光球与共鸣档位
            try {
                var elementalService = org.gms.combat.element.ElementalEnchantService.getInstance();
                if (elementalService != null) {
                    var snap = elementalService.getSnapshot(this);
                    packets.add(PacketCreator.elementRemoteVisual(
                            id, snap.getActiveElem(), snap.getResonanceTier(), (byte) 0));
                }
            } catch (Exception ignored) {
                // 元素视觉同步失败不影响出生主流程
            }
        }
        if (chair) packets.add(PacketCreator.giveForeignChairSkillEffect(id));
        if (hidden) {
            List<Pair<BuffStat, Integer>> dsstat = Collections.singletonList(new Pair<>(BuffStat.DARKSIGHT, 0));
            packets.add(PacketCreator.giveForeignBuff(getId(), dsstat));
        }
        return packets;
    }

    @Override
    public void setObjectId(int id) {
    }

    @Override
    public String toString() {
        return name;
    }

    public Set<NewYearCardRecord> getNewYearRecords() {
        return newyears;
    }

    public Set<NewYearCardRecord> getReceivedNewYearRecords() {
        Set<NewYearCardRecord> received = new LinkedHashSet<>();

        for (NewYearCardRecord nyc : newyears) {
            if (nyc.isReceiverReceivedCard()) {
                received.add(nyc);
            }
        }

        return received;
    }

    public NewYearCardRecord getNewYearRecord(int cardid) {
        for (NewYearCardRecord nyc : newyears) {
            if (nyc.getId() == cardid) {
                return nyc;
            }
        }

        return null;
    }

    public void addNewYearRecord(NewYearCardRecord newyear) {
        newyears.add(newyear);
    }

    public void removeNewYearRecord(NewYearCardRecord newyear) {
        newyears.remove(newyear);
    }

    public void portalDelay(long delay) {
        this.portaldelay = System.currentTimeMillis() + delay;
    }

    public long portalDelay() {
        return portaldelay;
    }

    /**
     * 标记一次瞬移类位移（例如树洞/传送动作）。
     */
    public void markTeleportLikeMove() {
        this.lastTeleportLikeMoveTime = monotonicNow();
    }

    /**
     * 标记一次瞬移类位移，并记录传送前后坐标用于后续攻击距离双坐标校验。
     *
     * <p>只在位移明显时建立上下文，避免普通小步移动误入传送保护逻辑。</p>
     */
    public void markTeleportLikeMove(Point beforePos, Point afterPos) {
        synchronized (movementContextLock) {
            long now = monotonicNow();
            this.lastTeleportLikeMoveTime = now;

            if (!shouldBuildTeleportDistanceContext(beforePos, afterPos)) {
                clearTeleportDistanceContextLocked();
                return;
            }

            this.teleportBeforePos = copyPoint(beforePos);
            this.teleportAfterPos = copyPoint(afterPos);
            this.teleportContextMapId = getMapId();
            this.teleportContextExpireTime = now + TELEPORT_DISTANCE_CONTEXT_EXPIRE_NS;
            this.teleportContextRemainingChecks = TELEPORT_DISTANCE_CONTEXT_MAX_ATTACK_CHECKS;
        }
    }

    /**
     * 记录一次普通移动前后坐标，用于极短时间窗内的攻击距离双坐标校验。
     */
    public void markRegularMove(Point beforePos, Point afterPos) {
        synchronized (movementContextLock) {
            long now = monotonicNow();
            if (!shouldBuildMovementDistanceContext(beforePos, afterPos)) {
                clearMovementDistanceContextLocked();
                return;
            }

            this.movementBeforePos = copyPoint(beforePos);
            this.movementAfterPos = copyPoint(afterPos);
            this.movementContextMapId = getMapId();
            this.movementContextExpireTime = now + MOVEMENT_DISTANCE_CONTEXT_EXPIRE_NS;
            this.movementContextRemainingChecks = MOVEMENT_DISTANCE_CONTEXT_MAX_ATTACK_CHECKS;
        }
    }

    /**
     * 获取最近一次瞬移类位移时间戳（单调时钟纳秒）。
     */
    public long getLastTeleportLikeMoveTime() {
        return lastTeleportLikeMoveTime;
    }

    /**
     * 获取用于攻击距离校验的“传送前坐标”。
     *
     * <p>仅在上下文仍有效时返回，超时/跨图/次数耗尽会自动清理。</p>
     */
    public Point getTeleportBeforePositionForDistanceCheck() {
        synchronized (movementContextLock) {
            if (!isTeleportDistanceContextActiveLocked(monotonicNow())) {
                clearTeleportDistanceContextLocked();
                return null;
            }
            return copyPoint(teleportBeforePos);
        }
    }

    /**
     * 获取用于攻击距离校验的“普通移动前坐标”。
     */
    public Point getMovementBeforePositionForDistanceCheck() {
        synchronized (movementContextLock) {
            if (!isMovementDistanceContextActiveLocked(monotonicNow())) {
                clearMovementDistanceContextLocked();
                return null;
            }
            return copyPoint(movementBeforePos);
        }
    }

    /**
     * 记录传送前玩家坐标，供宠物拾取反作弊旧位置物品补偿使用。
     * 每次内传送门触发时由 InnerPortalHandler 调用。
     */
    public void setPetLootTeleportBeforePos(Point pos) {
        this.petLootTeleportBeforePos = pos;
        this.petLootTeleportBeforePosTime = monotonicNow();
    }

    /**
     * 获取宠物拾取补偿用的传送前坐标。
     * 1.5s 内有效，超时自动失效，避免旧坐标残留下一次捡包误判。
     */
    public Point getPetLootTeleportBeforePos() {
        if (petLootTeleportBeforePos == null) {
            return null;
        }
        if (monotonicNow() - petLootTeleportBeforePosTime > PET_LOOT_TELEPORT_CONTEXT_EXPIRE_NS) {
            petLootTeleportBeforePos = null;
            return null;
        }
        return new Point(petLootTeleportBeforePos);
    }

    /**
     * 消费一次传送距离保护校验次数（按攻击包维度消费）。
     */
    public void consumeTeleportDistanceCheckContext() {
        synchronized (movementContextLock) {
            if (!isTeleportDistanceContextActiveLocked(monotonicNow())) {
                clearTeleportDistanceContextLocked();
                return;
            }

            teleportContextRemainingChecks--;
            if (teleportContextRemainingChecks <= 0) {
                clearTeleportDistanceContextLocked();
            }
        }
    }

    /**
     * 消费一次普通移动距离保护校验次数。
     */
    public void consumeMovementDistanceCheckContext() {
        synchronized (movementContextLock) {
            if (!isMovementDistanceContextActiveLocked(monotonicNow())) {
                clearMovementDistanceContextLocked();
                return;
            }

            movementContextRemainingChecks--;
            if (movementContextRemainingChecks <= 0) {
                clearMovementDistanceContextLocked();
            }
        }
    }

    /**
     * 显式清空“传送距离校验上下文”。
     *
     * <p>用于跨图切换等关键状态变更点，确保不会携带旧地图上下文参与后续判定。</p>
     */
    public void clearTeleportDistanceContext() {
        synchronized (movementContextLock) {
            clearTeleportDistanceContextLocked();
            clearMovementDistanceContextLocked();
            lastTeleportLikeMoveTime = 0L;
        }
    }

    private boolean isTeleportDistanceContextActiveLocked(long now) {
        return teleportBeforePos != null
                && teleportAfterPos != null
                && teleportContextRemainingChecks > 0
                && now <= teleportContextExpireTime
                && teleportContextMapId == getMapId();
    }

    private boolean isMovementDistanceContextActiveLocked(long now) {
        return movementBeforePos != null
                && movementAfterPos != null
                && movementContextRemainingChecks > 0
                && now <= movementContextExpireTime
                && movementContextMapId == getMapId();
    }

    private void clearTeleportDistanceContextLocked() {
        teleportBeforePos = null;
        teleportAfterPos = null;
        teleportContextMapId = MapId.NONE;
        teleportContextExpireTime = 0L;
        teleportContextRemainingChecks = 0;
    }

    private void clearMovementDistanceContextLocked() {
        movementBeforePos = null;
        movementAfterPos = null;
        movementContextMapId = MapId.NONE;
        movementContextExpireTime = 0L;
        movementContextRemainingChecks = 0;
    }

    /**
     * 仅当传送前后坐标有效且位移幅度足够大时，才建立距离校验上下文。
     */
    private static boolean shouldBuildTeleportDistanceContext(Point beforePos, Point afterPos) {
        return beforePos != null
                && afterPos != null
                && beforePos.distanceSq(afterPos) >= TELEPORT_DISTANCE_CONTEXT_MIN_SHIFT_SQ;
    }

    private static boolean shouldBuildMovementDistanceContext(Point beforePos, Point afterPos) {
        return beforePos != null
                && afterPos != null
                && beforePos.distanceSq(afterPos) >= MOVEMENT_DISTANCE_CONTEXT_MIN_SHIFT_SQ;
    }

    private static Point copyPoint(Point pos) {
        return pos == null ? null : new Point(pos);
    }

    private static long monotonicNow() {
        return System.nanoTime();
    }

    public void blockPortal(String scriptName) {
        if (!blockedPortals.contains(scriptName) && scriptName != null) {
            blockedPortals.add(scriptName);
            enableActions();
        }
    }

    public void unblockPortal(String scriptName) {
        if (blockedPortals.contains(scriptName) && scriptName != null) {
            blockedPortals.remove(scriptName);
        }
    }

    public boolean containsAreaInfo(int area, String info) {
        short area_ = (short) area;
        if (area_info.containsKey(area_)) {
            return area_info.get(area_).contains(info);
        }
        return false;
    }

    public void updateAreaInfo(int area, String info) {
        area_info.put((short) area, info);
        sendPacket(PacketCreator.updateAreaInfo(area, info));
    }

    public Map<Short, String> getAreaInfos() {
        return area_info;
    }

    public void autoBan(String reason) {
        if (this.isGM() || this.isBanned()) {  // thanks RedHat for noticing GM's being able to get banned
            return;
        }
        this.ban(reason);
        sendPacket(PacketCreator.sendPolice(I18nUtil.getMessage("Character.autoBan.message1")));  //发送自动封禁提示
        TimerManager.getInstance().schedule(() -> client.disconnect(false, false), 5000);

        Server.getInstance().broadcastGMMessage(this.getWorld(), PacketCreator.serverNotice(6, Character.makeMapleReadable(this.name) + " was autobanned for " + reason));
    }

    public void block(int reason, int days, String desc) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DATE, days);
        accountService.update(AccountsDO.builder()
                .id(accountId)
                .banreason(desc)
                .tempban(new Timestamp(cal.getTimeInMillis()))
                .greason(reason)
                .build());
    }

    public List<Integer> getTrockMaps() {
        return trockmaps;
    }

    public List<Integer> getVipTrockMaps() {
        return viptrockmaps;
    }

    public int getTrockSize() {
        int ret = trockmaps.indexOf(MapId.NONE);
        if (ret == -1) {
            ret = 5;
        }

        return ret;
    }

    public void deleteFromTrocks(int map) {
        trockmaps.remove(Integer.valueOf(map));
        while (trockmaps.size() < 10) {
            trockmaps.add(MapId.NONE);
        }
    }

    public void addTrockMap() {
        int index = trockmaps.indexOf(MapId.NONE);
        if (index != -1) {
            trockmaps.set(index, getMapId());
        }
    }

    public boolean isTrockMap(int id) {
        int index = trockmaps.indexOf(id);
        return index != -1;
    }

    public int getVipTrockSize() {
        int ret = viptrockmaps.indexOf(MapId.NONE);

        if (ret == -1) {
            ret = 10;
        }

        return ret;
    }

    public void deleteFromVipTrocks(int map) {
        viptrockmaps.remove(Integer.valueOf(map));
        while (viptrockmaps.size() < 10) {
            viptrockmaps.add(MapId.NONE);
        }
    }

    public void addVipTrockMap() {
        int index = viptrockmaps.indexOf(MapId.NONE);
        if (index != -1) {
            viptrockmaps.set(index, getMapId());
        }
    }

    public boolean isVipTrockMap(int id) {
        int index = viptrockmaps.indexOf(id);
        return index != -1;
    }

    public AutobanManager getAutoBanManager() {
        return autoBan;
    }

    public void setAutoBanManager(AutobanManager autoBan) {
        this.autoBan = autoBan;
    }

    private final Object androidPublication = new Object();
    private volatile AndroidPair publishedAndroid;

    /** 切图时本人没有远端角色出生帧，未供电时也需明确清空。 */
    public void sendAndroidAppearance() {
        publishAndroid(true, null);
    }

    public void refreshAndroidHeartState() {
        publishAndroid(false, null);
    }

    /** 旧面板只校正当前连接，不消费正在等待地图广播的变化。 */
    public void resyncAndroidAppearance(Client source) {
        if (source != null) publishAndroid(false, source);
    }

    private void publishAndroid(boolean entering, Client retry) {
        for (;;) {
            AndroidPair before = publishedAndroid;
            // 背包取快照与地图发包不同时持锁。期间有较新的发布，重新取当前实例。
            AndroidPair pair = AndroidPair.read(this);
            synchronized (androidPublication) {
                if (before != publishedAndroid) continue;
                if (retry != null) {
                    if (retry == getClient()) retry.sendPacket(pair.appearance(getId()));
                    return;
                }
                if (!entering && pair.equals(before)) return;
                equippedAndroidItemId = pair.android();
                equippedHeartItemId = pair.heart();
                publishedAndroid = pair;
                if (entering) {
                    sendPacket(pair.appearance(getId()));
                } else {
                    var field = getMap();
                    if (field != null) field.broadcastPetUpdate(this, List.of(pair.appearance(getId())));
                }
                return;
            }
        }
    }

    public boolean hasEquippedHeart() {
        return this.equippedHeartItemId != 0;
    }

    public void equippedItem(Equip equip) {
        int itemid = equip.getItemId();

        if (itemid == ItemId.PENDANT_OF_THE_SPIRIT) {
            this.equipPendantOfSpirit();
        }
    }

    public void unequippedItem(Equip equip) {
        int itemid = equip.getItemId();

        if (itemid == ItemId.PENDANT_OF_THE_SPIRIT) {
            this.unequipPendantOfSpirit();
        }
    }

    private void equipPendantOfSpirit() {   //精灵吊坠装备时长经验计算
        if (pendantOfSpirit == null) {
            pendantOfSpirit = TimerManager.getInstance().register(() -> {
                if (pendantExp < 3) {
                    pendantExp++;
                    //用于准确提示装备1小时内还是装备经过几小时
                    message(I18nUtil.getMessage(pendantExp <= 2 ? "Character.equipPendantOfSpirit.message1" : "Character.equipPendantOfSpirit.message2", pendantExp == 3 ? 2 : pendantExp, pendantExp * 10));
                } else {
                    pendantOfSpirit.cancel(false);
                }
            }, 3600000); //1 hour
        }
    }

    private void unequipPendantOfSpirit() {
        if (pendantOfSpirit != null) {
            pendantOfSpirit.cancel(false);
            pendantOfSpirit = null;
        }
        pendantExp = 0;
    }

    private Collection<Item> getUpgradeableEquipList() {
        Collection<Item> fullList = getInventory(InventoryType.EQUIPPED).list();
        if (GameConfig.getServerBoolean("use_equipment_level_up_cash")) {
            return fullList;
        }

        Collection<Item> eqpList = new LinkedHashSet<>();
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        for (Item it : fullList) {
            if (!ii.isCash(it.getItemId())) {
                eqpList.add(it);
            }
        }

        return eqpList;
    }

    public void increaseEquipExp(int expGain) {
        if (allowExpGain) {     // thanks Vcoc for suggesting equip EXP gain conditionally
            if (expGain < 0) {
                expGain = Integer.MAX_VALUE;
            }

            ItemInformationProvider ii = ItemInformationProvider.getInstance();
            for (Item item : getUpgradeableEquipList()) {
                Equip nEquip = (Equip) item;
                String itemName = ii.getName(nEquip.getItemId());
                if (itemName == null) {
                    continue;
                }

                nEquip.gainItemExp(client, expGain);
            }
        }
    }

    public void showAllEquipFeatures() {
        StringBuilder showMsg = new StringBuilder();

        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        for (Item item : getInventory(InventoryType.EQUIPPED).list()) {
            Equip nEquip = (Equip) item;
            String itemName = ii.getName(nEquip.getItemId());
            if (itemName == null) {
                continue;
            }

            showMsg.append(nEquip.showEquipFeatures(client));
        }

        if (!showMsg.isEmpty()) {
            this.showHint("#ePLAYER EQUIPMENTS:#n\r\n\r\n" + showMsg, 400);
        }
    }

    public void broadcastMarriageMessage() {
        Guild guild = this.getGuild();
        if (guild != null) {
            guild.broadcast(PacketCreator.marriageMessage(0, name));
        }

        Family family = this.getFamily();
        if (family != null) {
            family.broadcast(PacketCreator.marriageMessage(1, name));
        }
    }

    public void setCpqTimer(ScheduledFuture<?> timer) {
        this.cpqSchedule = timer;
    }

    public void clearCpqTimer() {
        if (cpqSchedule != null) {
            cpqSchedule.cancel(true);
        }
        cpqSchedule = null;
    }

    public final void empty(final boolean remove) {
        if (dragonBloodSchedule != null) {
            dragonBloodSchedule.cancel(true);
        }
        dragonBloodSchedule = null;

        if (hpDecreaseTask != null) {
            hpDecreaseTask.cancel(true);
        }
        hpDecreaseTask = null;

        if (beholderHealingSchedule != null) {
            beholderHealingSchedule.cancel(true);
        }
        beholderHealingSchedule = null;

        if (beholderBuffSchedule != null) {
            beholderBuffSchedule.cancel(true);
        }
        beholderBuffSchedule = null;

        if (berserkSchedule != null) {
            berserkSchedule.cancel(true);
        }
        berserkSchedule = null;

        unregisterChairBuff();
        cancelBuffExpireTask();
        cancelDiseaseExpireTask();
        cancelSkillCooldownTask();
        cancelExpirationTask();

        if (questExpireTask != null) {
            questExpireTask.cancel(true);
        }
        questExpireTask = null;

        if (recoveryTask != null) {
            recoveryTask.cancel(true);
        }
        recoveryTask = null;

        if (extraRecoveryTask != null) {
            extraRecoveryTask.cancel(true);
        }
        extraRecoveryTask = null;

        // already done on unregisterChairBuff
        /* if (chairRecoveryTask != null) { chairRecoveryTask.cancel(true); }
        chairRecoveryTask = null; */

        if (pendantOfSpirit != null) {
            pendantOfSpirit.cancel(true);
        }
        pendantOfSpirit = null;

        clearCpqTimer();

        evtLock.lock();
        try {
            if (questExpireTask != null) {
                questExpireTask.cancel(false);
                questExpireTask = null;

                questExpirations.clear();
                questExpirations = null;
            }
        } finally {
            evtLock.unlock();
        }

        if (mapleMount != null) {
            mapleMount.empty();
            mapleMount = null;
        }
        if (remove) {
            partyQuest = null;
            events = null;
            mpc = null;
            mgc = null;
            party = null;
            FamilyEntry familyEntry = getFamilyEntry();
            if (familyEntry != null) {
                familyEntry.setCharacter(null);
                setFamilyEntry(null);
            }

            getWorldServer().registerTimedMapObject(() -> {
                client = null;  // clients still triggers handlers a few times after disconnecting
                map = null;
                setListener(null);

                // thanks Shavit for noticing a memory leak with inventories holding owner object
                for (int i = 0; i < inventory.length; i++) {
                    inventory[i].dispose();
                }
                inventory = null;
            }, MINUTES.toMillis(5));
        }
    }

    public void logOff() {
        this.loggedIn = false;
        // 原生回购 session-only：下线时清空回购列表（282 Char.java:292）
        clearRepurchaseItems();
        // 下线清理战斗统计运行时（换频道/断线同走 Client.disconnect → logOff）。
        VCoreRune.leave(this);
        soulActive.clear(this);
        VCoreSpecial.leave(this);
        battleStatsOnLeave("logout");
        characterService.update(CharactersDO.builder()
                .id(id)
                .lastLogoutTime(new Timestamp(System.currentTimeMillis()))
                .build());
    }


    public long getLoggedInTime() {
        return System.currentTimeMillis() - loginTime;
    }

    public boolean getWhiteChat() {
        return isGM() && whiteChat;
    }

    public void toggleWhiteChat() {
        whiteChat = !whiteChat;
    }

    public boolean gotPartyQuestItem(String partyquestchar) {
        return dataString.contains(partyquestchar);
    }

    public void removePartyQuestItem(String letter) {
        if (gotPartyQuestItem(letter)) {
            dataString = dataString.substring(0, dataString.indexOf(letter)) + dataString.substring(dataString.indexOf(letter) + letter.length());
        }
    }

    public void setPartyQuestItemObtained(String partyquestchar) {
        if (!dataString.contains(partyquestchar)) {
            this.dataString += partyquestchar;
        }
    }

    public void createDragon() {
        dragon = new Dragon(this);
    }

    public long getJailExpirationTimeLeft() {
        return jailExpiration - System.currentTimeMillis();
    }

    private void setFutureJailExpiration(long time) {
        jailExpiration = System.currentTimeMillis() + time;
    }

    public void addJailExpirationTime(long time) {
        long timeLeft = getJailExpirationTimeLeft();

        if (timeLeft <= 0) {
            setFutureJailExpiration(time);
        } else {
            setFutureJailExpiration(timeLeft + time);
        }
    }

    public void removeJailExpirationTime() {
        jailExpiration = 0;
    }

    public boolean registerNameChange(String newName) {
        try {
            if (nameChangeService.registerNameChange(this, newName)) {
                pendingNameChange = true;
                return true;
            }
        } catch (Exception e) {
            log.error(I18nUtil.getLogMessage("Character.registerNameChange.error1"), getName(), newName, e);
        }
        return false;
    }

    public boolean cancelPendingNameChange() {
        try {
            nameChangeService.cancelPendingNameChange(this, true);
            return true;
        } catch (Exception e) {
            log.error(I18nUtil.getLogMessage("Character.cancelPendingNameChange.error1"), getName(), e);
            return false;
        }
    }

    public void doPendingNameChange() { //called on logout
        if (!pendingNameChange) {
            return;
        }
        nameChangeService.applyNameChange(getId(), getName());
    }

    public int checkWorldTransferEligibility() {
        if (getLevel() < 20) {
            return 2;
        } else if (getClient().getTempBanCalendar() != null && getClient().getTempBanCalendar().getTimeInMillis() + (int) DAYS.toMillis(30) < Calendar.getInstance().getTimeInMillis()) {
            return 3;
        } else if (isMarried()) {
            return 4;
        } else if (getGuildRank() < 2) {
            return 5;
        } else if (getFamily() != null) {
            return 8;
        } else {
            return 0;
        }
    }

    public boolean registerWorldTransfer(int newWorld) {
        try {
            return worldTransferService.registerWorldTransfer(this, newWorld);
        } catch (Exception e) {
            log.error(I18nUtil.getLogMessage("Character.registerWorldTransfer.error1"), getName(), newWorld, e);
        }
        return false;
    }

    public boolean cancelPendingWorldTransfer() {
        try {
            worldTransferService.cancelPendingWorldTransfer(this, true);
            return true;
        } catch (Exception e) {
            log.error(I18nUtil.getLogMessage("Character.cancelPendingWorldTransfer.error1"), getName(), e);
            return false;
        }
    }

    public String getLastCommandMessage() {
        return this.commandtext;
    }

    public void setLastCommandMessage(String text) {
        this.commandtext = text;
    }

    public int getRewardPoints() {
        AccountsDO accountsDO = accountService.findById(accountId);
        return accountsDO == null ? -1 : Optional.ofNullable(accountsDO.getRewardpoints()).orElse(-1);
    }

    public void setRewardPoints(int value) {
        accountService.update(AccountsDO.builder()
                .id(accountId)
                .rewardpoints(value)
                .build());
    }

    public void setReborns(int value) {
        if (!GameConfig.getServerBoolean("use_rebirth_system")) {
            yellowMessage(I18nUtil.getMessage("Character.USE_REBIRTH_SYSTEM")); //重生系统未启用
            throw new NotEnabledException();
        }

        characterService.update(CharactersDO.builder()
                .id(id)
                .reborns(value)
                .build());
    }

    public void addReborns() {
        setReborns(getReborns() + 1);
    }

    public int getReborns() {
        if (!GameConfig.getServerBoolean("use_rebirth_system")) {
            yellowMessage(I18nUtil.getMessage("Character.USE_REBIRTH_SYSTEM")); //重生系统未启用
            throw new NotEnabledException();
        }

        CharactersDO charactersDO = characterService.findById(id);
        return charactersDO == null ? 0 : Optional.ofNullable(charactersDO.getReborns()).orElse(0);
    }

    public void executeRebornAsId(int jobId) {
        executeRebornAs(Job.getById(jobId));
    }

    public void executeRebornAs(Job job) {
        if (!GameConfig.getServerBoolean("use_rebirth_system")) {
            yellowMessage(I18nUtil.getMessage("Character.USE_REBIRTH_SYSTEM")); //重生系统未启用
            throw new NotEnabledException();
        }
        if (getLevel() != getMaxClassLevel()) {
            return;
        }
        addReborns();
        changeJob(job);
        setLevel(0);
        levelUp(true);
    }

    //EVENTS
    @Getter
    private byte team = 0;
    @Setter
    @Getter
    private Fitness fitness;
    @Setter
    @Getter
    private Ola ola;
    private long snowballattack;

    public void setTeam(int team) {
        this.team = (byte) team;
    }

    public long getLastSnowballAttack() {
        return snowballattack;
    }

    public void setLastSnowballAttack(long time) {
        this.snowballattack = time;
    }

    // MCPQ

    @Setter
    @Getter
    public AriantColiseum ariantColiseum;
    @Setter
    @Getter
    private MonsterCarnival monsterCarnival;
    @Setter
    @Getter
    private MonsterCarnivalParty monsterCarnivalParty = null;

    private int cp = 0;
    private int totCP = 0;
    @Setter
    @Getter
    private int FestivalPoints;
    @Setter
    @Getter
    private boolean challenged = false;

    public void gainFestivalPoints(int gain) {
        this.FestivalPoints += gain;
    }

    public int getCP() {
        return cp;
    }

    public void gainCP(int gain) {
        if (this.getMonsterCarnival() != null) {
            if (gain > 0) {
                this.setTotalCP(this.getTotalCP() + gain);
            }
            this.setCP(this.getCP() + gain);
            if (this.getParty() != null) {
                this.getMonsterCarnival().setCP(this.getMonsterCarnival().getCP(team) + gain, team);
                if (gain > 0) {
                    this.getMonsterCarnival().setTotalCP(this.getMonsterCarnival().getTotalCP(team) + gain, team);
                }
            }
            if (this.getCP() > this.getTotalCP()) {
                this.setTotalCP(this.getCP());
            }
            sendPacket(PacketCreator.CPUpdate(false, this.getCP(), this.getTotalCP(), getTeam()));
            if (this.getParty() != null && getTeam() != -1) {
                this.getMap().broadcastMessage(PacketCreator.CPUpdate(true, this.getMonsterCarnival().getCP(team), this.getMonsterCarnival().getTotalCP(team), getTeam()));
            }
        }
    }

    public void setTotalCP(int a) {
        this.totCP = a;
    }

    public void setCP(int a) {
        this.cp = a;
    }

    public int getTotalCP() {
        return totCP;
    }

    public void resetCP() {
        this.cp = 0;
        this.totCP = 0;
        this.monsterCarnival = null;
    }

    public void gainAriantPoints(int points) {
        this.ariantPoints += points;
    }

    /**
     * 发装备，除id外都可以传null，传null取装备默认属性
     *
     * @param itemId      装备id
     * @param attStr      力量
     * @param attDex      敏捷
     * @param attInt      智力
     * @param attLuk      运气
     * @param attHp       血量
     * @param attMp       蓝量
     * @param pAtk        物理攻击
     * @param mAtk        魔法攻击
     * @param pDef        物理防御
     * @param mDef        魔法防御
     * @param acc         命中
     * @param avoid       回避
     * @param hands       攻击速度
     * @param speed       移动速度
     * @param jump        跳跃
     * @param upgradeSlot 可升级次数
     * @param expireTime  失效时间，-1为不失效 来自 @leevccc 的建议，传值则为分钟
     */
    public void gainEquip(int itemId, Short attStr, Short attDex, Short attInt, Short attLuk, Short attHp, Short attMp,
                          Short pAtk, Short mAtk, Short pDef, Short mDef, Short acc, Short avoid, Short hands, Short speed,
                          Short jump, Byte upgradeSlot, Long expireTime) {
        if (!ItemConstants.getInventoryType(itemId).equals(InventoryType.EQUIP)) {
            message(I18nUtil.getMessage("AbstractPlayerInteraction.gainEquip.message1"));
            return;
        }
        Equip baseEquip = (Equip) ItemInformationProvider.getInstance().getEquipById(itemId);
        baseEquip.setQuantity((short) 1);
        if (!InventoryManipulator.checkSpace(getClient(), itemId, 1, baseEquip.getOwner())) {
            message(I18nUtil.getMessage("AbstractPlayerInteraction.gainEquip.message2", InventoryType.EQUIP.getName()));
        }
        RequireUtil.requireNotEmptyAndThen(baseEquip, attStr, Equip::setStr);
        RequireUtil.requireNotEmptyAndThen(baseEquip, attDex, Equip::setDex);
        RequireUtil.requireNotEmptyAndThen(baseEquip, attInt, Equip::setInt);
        RequireUtil.requireNotEmptyAndThen(baseEquip, attLuk, Equip::setLuk);
        RequireUtil.requireNotEmptyAndThen(baseEquip, attHp, Equip::setHp);
        RequireUtil.requireNotEmptyAndThen(baseEquip, attMp, Equip::setMp);
        RequireUtil.requireNotEmptyAndThen(baseEquip, pAtk, Equip::setWatk);
        RequireUtil.requireNotEmptyAndThen(baseEquip, mAtk, Equip::setMatk);
        RequireUtil.requireNotEmptyAndThen(baseEquip, pDef, Equip::setWdef);
        RequireUtil.requireNotEmptyAndThen(baseEquip, mDef, Equip::setMdef);
        RequireUtil.requireNotEmptyAndThen(baseEquip, acc, Equip::setAcc);
        RequireUtil.requireNotEmptyAndThen(baseEquip, avoid, Equip::setAvoid);
        RequireUtil.requireNotEmptyAndThen(baseEquip, hands, Equip::setHands);
        RequireUtil.requireNotEmptyAndThen(baseEquip, speed, Equip::setSpeed);
        RequireUtil.requireNotEmptyAndThen(baseEquip, jump, Equip::setJump);
        RequireUtil.requireNotEmptyAndThen(baseEquip, upgradeSlot, Equip::setUpgradeSlots);
        RequireUtil.requireNotEmptyAndThen(baseEquip, expireTime, (eq, ep) -> {
            if (ep > 0) {
                eq.setExpiration(TimeUnit.MINUTES.toMillis(ep) + System.currentTimeMillis());
            } else {
                eq.setExpiration(-1);
            }
        });
        InventoryManipulator.addFromDrop(getClient(), baseEquip, false);
    }

    public void setFamilyBuff(boolean type, float exp, float drop) {
        this.familyBuff = type;
        this.familyExp = exp;
        this.familyDrop = drop;
    }

    public void startFamilyBuffTimer(int delay) {
        if (FamilyBuffTimer != null && !FamilyBuffTimer.isCancelled()) {
            FamilyBuffTimer.cancel(false);
        }
        FamilyBuffTimer = TimerManager.getInstance().schedule(() -> {
            try {
                sendPacket(PacketCreator.cancelFamilyBuff());
            } finally {
                cancelFamilyBuffTimer();
            }
        }, delay);
    }

    public void cancelFamilyBuffTimer() {
        if (FamilyBuffTimer != null && !FamilyBuffTimer.isCancelled()) {
            FamilyBuffTimer.cancel(false);
            setFamilyBuff(false, 1, 1);
        }
    }

    /////////////////////////////////////////////////////////////////////////////////
    //module: 角色在线时间
    private int m_iCurrentOnlineTime = -1;//-1用于服务器重启时角色初始变量时间
    private AtomicBoolean timeUpdating = new AtomicBoolean(false);

    public int getCurrentOnlineTime() {
        return this.m_iCurrentOnlineTime;
    }

    public void setCurrentOnlineTime(final int iTime) {
        this.m_iCurrentOnlineTime = iTime;
    }

    public void updateOnlineTime() {
        if (m_iCurrentOnlineTime == -1) {
            return;
        }
        String strNewOnlineTime = String.valueOf(m_iCurrentOnlineTime);
        getAbstractPlayerInteraction().saveOrUpdateAccountExtendValue(ExtendKey.ONLINE_TIME.getKey(), strNewOnlineTime, true);
    }

    /**
     * 获取地图类
     * @param mapid 地图ID
     * @param showMsg   true = 地图不存在弹出提示，false = 不提示
     * @return
     */
    public MapleMap getMap(int mapid, boolean showMsg) {
        MapleMap map = null;
        try {
            map = client.getChannelServer().getMapFactory().getMap(mapid);
        } catch (Exception ignored) {
        }
        if (map == null && showMsg) {
            String msg = I18nUtil.getMessage("Character.Map.Change.message1", Integer.toString(mapid));
            log.warn(I18nUtil.getLogMessage("Character.Map.Change.warn1"), getName(), getMap().getMapName(), getMapId(),
                    I18nUtil.getLogMessage("SystemRescue.info.map.message1"),
                    mapid);
            dropMessage(5, msg);                 //聊天窗红色消息提示
            dropMessage(1, msg);                 //弹窗消息
            enableActions();
        }
        return map;
    }

    /**
     * 通知客户端启用操作，解除假死
     */
    public void enableActions() {
        sendPacket(PacketCreator.enableActions());
    }

    // ==================== 攻击间隔滑动窗口（稳定度识别） ====================

    /** 窗口大小：最近 N 次攻击间隔 */
    public static final int WINDOW_SIZE = 10;
    /** 变异系数阈值：CV < 此值判定为稳定高速 */
    public static final double STABLE_CV = 0.3;
    /** 网络抖动透明上限：< 此值的间隔不更新状态、不入窗口 */
    public static final long MIN_INTERVAL = 50;
    /** 平均阈值：窗口 avg >= 此值判定为正常频率 */
    public static final long NORMAL_AVG = 250;
    /** 窗口自动过期时间：60s 无写入自动重置 */
    private static final long CLEANUP_MS = 60_000;

    /** 各技能攻击间隔滑动窗口 */
    private final ConcurrentHashMap<Integer, AttackWindow> skillWindows = new ConcurrentHashMap<>();

    /** 全局最后攻击时间戳，只被正常主动技能更新 */
    private volatile long globalAttackTime;

    /** 滑动窗口判定结果 */
    public enum SkillWindowResult {
        PASS,          // 数据不足 / avg >= 250 → 正常
        STABLE_HACK,   // avg < 250 且 CV < STABLE_CV → 稳定高速
        BURST          // avg < 250 但 CV >= STABLE_CV → 网络暴发
    }

    /** 环形缓冲，保存最近 N 次攻击间隔，满后自动计算 avg + CV */
    static final class AttackWindow {
        private final long[] buf = new long[WINDOW_SIZE];
        private int idx;
        private int count;
        private long lastPush;

        AttackWindow() {
            this.lastPush = System.currentTimeMillis();
        }

        synchronized void push(long interval) {
            long now = System.currentTimeMillis();
            if (now - lastPush > CLEANUP_MS) {
                idx = 0;
                count = 0;
            }
            buf[idx] = interval;
            idx = (idx + 1) % WINDOW_SIZE;
            if (count < WINDOW_SIZE) count++;
            lastPush = now;
        }

        synchronized boolean isFull() {
            return count == WINDOW_SIZE;
        }

        synchronized double avg() {
            long sum = 0;
            for (int i = 0; i < count; i++) sum += buf[i];
            return (double) sum / count;
        }

        synchronized double stddev() {
            double a = avg();
            double sumSq = 0;
            for (int i = 0; i < count; i++) {
                double d = buf[i] - a;
                sumSq += d * d;
            }
            return Math.sqrt(sumSq / count);
        }
    }

    /**
     * 推入间隔到滑动窗口，返回窗口判定结果。
     * 窗口不满或 avg >= 250 返回 PASS；
     * avg < 250 且 CV < STABLE_CV 返回 STABLE_HACK；
     * avg < 250 但 CV >= STABLE_CV 返回 BURST。
     */
    public SkillWindowResult checkSkillWindow(int skillId, long interval) {
        AttackWindow w = skillWindows.computeIfAbsent(skillId, k -> new AttackWindow());
        w.push(interval);
        if (!w.isFull()) return SkillWindowResult.PASS;
        double avg = w.avg();
        if (avg >= NORMAL_AVG) return SkillWindowResult.PASS;
        double cv = w.stddev() / avg;
        return cv < STABLE_CV ? SkillWindowResult.STABLE_HACK : SkillWindowResult.BURST;
    }

    /** 获取指定技能的滑动窗口（外部只读 avg / isFull），无则返回 null */
    public AttackWindow getSkillWindow(int skillId) {
        return skillWindows.get(skillId);
    }

    /** 获取全局攻击间隔。首次或未设时返回 Long.MAX_VALUE */
    public long getGlobalInterval(long now) {
        long last = globalAttackTime;
        return last == 0 ? Long.MAX_VALUE : now - last;
    }

    /** 更新全局攻击时间戳，只被正常主动技能调用 */
    public void updateGlobalTime(long now) {
        globalAttackTime = now;
    }
}
