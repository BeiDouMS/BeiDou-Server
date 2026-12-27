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
package org.gms.scripting.event;

import org.gms.client.Character;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.config.GameConfig;
import org.gms.dao.mapper.PartyQuestMapper.Member;
import org.gms.service.PartyQuestRun;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.server.coordinator.world.EventRecallCoordinator;
import org.gms.net.server.world.Party;
import org.gms.net.server.world.PartyCharacter;
import org.gms.util.I18nUtil;
import org.gms.util.NumberTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.scripting.AbstractPlayerInteraction;
import org.gms.scripting.event.scheduler.EventScriptScheduler;
import org.gms.server.ItemInformationProvider;
import org.gms.server.StatEffect;
import org.gms.server.ThreadManager;
import org.gms.server.TimerManager;
import org.gms.server.expeditions.Expedition;
import org.gms.server.life.LifeFactory;
import org.gms.server.life.Monster;
import org.gms.server.artisan.ArtisanRun;
import org.gms.server.life.NPC;
import org.gms.server.maps.MapManager;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.Portal;
import org.gms.server.maps.Reactor;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import javax.script.ScriptException;
import java.awt.*;
import java.util.List;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import static java.util.concurrent.TimeUnit.MINUTES;

/**
 * 事件实例管理器类，负责管理游戏内事件实例的创建、运行和销毁。
 * 处理玩家加入/退出、怪物生成/击杀、奖励发放、地图切换等事件相关逻辑。
 * 提供线程安全的事件状态管理和脚本调度功能。
 */
public class EventInstanceManager {
    private static final Logger log = LoggerFactory.getLogger(EventInstanceManager.class);
    private final Map<Integer, Character> chars = new HashMap<>();// 存储参与事件的玩家，key为玩家ID
    private int leaderId = -1; // 事件队伍领袖ID
    private final List<Monster> mobs = new LinkedList<>();// 事件中生成的怪物列表
    private final Map<Character, Integer> killCount = new HashMap<>();// 玩家击杀计数
    private EventManager em; // 所属事件管理器
    private final PartyQuestRun partyQuest;
    private final ArtisanRun artisanRun;

    public ArtisanRun getArtisanRun() {
        return artisanRun;
    }
    private boolean rejectedStart;
    private EventScriptScheduler ess; // 事件脚本调度器
    private MapManager mapManager; // 地图管理器
    private String name; // 事件实例名称

    //伤害统计排名
    private volatile boolean recordDamage = false;   // 伤害统计记录开关，由脚本调用 startDamageRecording() 开启
    private static final long MAX_DAMAGE_THRESHOLD = Long.MAX_VALUE - 1_000_000_000L;
    private final Map<Integer, Long> playerDamage = new ConcurrentHashMap<>();// 玩家伤害量
    private final Map<Integer, String> playerNames = new ConcurrentHashMap<>(); //玩家角色名

    // 事件属性存储
    private final Properties props = new Properties();
    private final Map<String, Object> objectProps = new HashMap<>();

    // 事件计时相关
    private long timeStarted = 0; // 事件开始时间
    private long eventTime = 0; // 事件总时长

    // 远征队相关
    private volatile Expedition expedition = null;
    // 串行化扣次、全员快照及重发，避免两张地图并发死亡时倒序显示旧次数。
    private final Object deathCountLock = new Object();
    private ScheduledFuture<?> deathCountWipe;

    // 事件使用的地图ID列表
    private final List<Integer> mapIds = new LinkedList<>();

    // 读写锁控制
    private final Lock readLock;
    private final Lock writeLock;

    private final Lock propertyLock = new ReentrantLock(true);// 属性操作锁
    private final Lock scriptLock = new ReentrantLock(true);// 脚本操作锁

    private ScheduledFuture<?> event_schedule = null;// 事件调度任务

    // 状态标志
    private volatile boolean disposed = false; // 是否已销毁
    private volatile boolean eventCleared = false; // 事件是否完成
    private volatile boolean eventStarted = false; // 事件是否开始

    // 奖励相关配置
    private final Map<Integer, List<Integer>> collectionSet = new HashMap<>(GameConfig.getServerInt("max_event_levels"));
    private final Map<Integer, List<Integer>> collectionQty = new HashMap<>(GameConfig.getServerInt("max_event_levels"));
    private final Map<Integer, Integer> collectionExp = new HashMap<>(GameConfig.getServerInt("max_event_levels"));

    // 清理阶段奖励
    private final List<Integer> onMapClearExp = new ArrayList<>();
    private final List<Integer> onMapClearMeso = new ArrayList<>();

    // 玩家状态网格
    private final Map<Integer, Integer> playerGrid = new HashMap<>();

    // 已开启的门记录
    private final Map<Integer, Pair<String, Integer>> openedGates = new HashMap<>();

    // 事件专属物品
    private final Set<Integer> exclusiveItems = new HashSet<>();

    /**
     * 构造函数，初始化事件实例
     * @param em 事件管理器
     * @param name 事件实例名称
     */
    public EventInstanceManager(EventManager em, String name) {
        this.em = em;
        this.artisanRun = new ArtisanRun(em.getName());
        this.name = name;
        this.ess = new EventScriptScheduler();
        this.mapManager = new MapManager(this, em.getWorldServer().getId(), em.getChannelServer().getId());
        this.partyQuest = PartyQuestRun.create(em.getName(), em.getWorldServer().getId(), em.getChannelServer().getId());

        // 初始化读写锁
        ReadWriteLock readWriteLock = new ReentrantReadWriteLock(true);
        this.readLock = readWriteLock.readLock();
        this.writeLock = readWriteLock.writeLock();
    }

    public void setName(String name) {
        this.name = name;
    }

    public EventManager getEm() {
        scriptLock.lock();
        try {
            return em;
        } finally {
            scriptLock.unlock();
        }
    }

    public int getEventPlayersJobs() {
        //Bits -> 0: BEGINNER 1: WARRIOR 2: MAGICIAN
        //        3: BOWMAN 4: THIEF 5: PIRATE

        int mask = 0;
        for (Character chr : getPlayers()) {
            mask |= (1 << chr.getJob().getJobNiche());
        }

        return mask;
    }

    public void applyEventPlayersItemBuff(int itemId) {
        List<Character> players = getPlayerList();
        StatEffect mse = ItemInformationProvider.getInstance().getItemEffect(itemId);

        if (mse != null) {
            for (Character player : players) {
                mse.applyTo(player);
            }
        }
    }

    public void applyEventPlayersSkillBuff(int skillId) {
        applyEventPlayersSkillBuff(skillId, Integer.MAX_VALUE);
    }

    public void applyEventPlayersSkillBuff(int skillId, int skillLv) {
        List<Character> players = getPlayerList();
        Skill skill = SkillFactory.getSkill(skillId);

        if (skill != null) {
            StatEffect mse = skill.getEffect(Math.min(skillLv, skill.getMaxLevel()));
            if (mse != null) {
                for (Character player : players) {
                    mse.applyTo(player);
                }
            }
        }
    }

    public void giveEventPlayersExp(int gain) {
        giveEventPlayersExp(gain, -1);
    }

    public void giveEventPlayersExp(int gain, int mapId) {
        if (gain == 0) {
            return;
        }

        List<Character> players = getPlayerList();

        if (mapId == -1) {
            for (Character mc : players) {
                mc.gainExp(NumberTool.floatToInt(gain * mc.getExpRate()), true, true);
            }
        } else {
            for (Character mc : players) {
                if (mc.getMapId() == mapId) {
                    mc.gainExp(NumberTool.floatToInt(gain * mc.getExpRate()), true, true);
                }
            }
        }
    }

    public void giveEventPlayersMeso(int gain) {
        giveEventPlayersMeso(gain, -1);
    }

    public void giveEventPlayersMeso(int gain, int mapId) {
        if (gain == 0) {
            return;
        }

        List<Character> players = getPlayerList();

        if (mapId == -1) {
            for (Character mc : players) {
                mc.gainMeso(NumberTool.floatToInt(gain * mc.getMesoRate()));
            }
        } else {
            for (Character mc : players) {
                if (mc.getMapId() == mapId) {
                    mc.gainMeso(NumberTool.floatToInt(gain * mc.getMesoRate()));
                }
            }
        }

    }

    public Object invokeScriptFunction(String name, Object... args) throws ScriptException, NoSuchMethodException {
        if (!disposed) {
            return em.getIv().invokeFunction(name, args);
        } else {
            return null;
        }
    }

    public synchronized void registerPlayer(final Character chr) {
        registerPlayer(chr, true);
    }

    /**
     * 注册玩家到事件实例
     * @param chr 要注册的玩家角色
     * @param runEntryScript 是否执行入口脚本
     */
    public synchronized void registerPlayer(final Character chr, boolean runEntryScript) {
        if (chr == null || !chr.isLoggedInWorld() || disposed) {
            return;
        }
        // 家族任务补进、远征后加入和断线重连也必须走同一实例的入场检查。
        if (partyQuest != null && !admitPartyQuest(chr, List.of(chr))) return;
        if (battleMembers != null && (!battleMembers.contains(chr.getId()) || eventCleared
                || getIntProperty("canJoin") != 1 || getTimeLeft() <= 0 || !chr.isAlive()
                || chr.getEventInstance() != null || chr.getClient() == null
                || chr.getClient().getChannel() != em.getChannelServer().getId())) return;
        artisanRun.capture(chr);

        writeLock.lock(); // 获取写锁
        try {
            if (chars.containsKey(chr.getId())) {
                return; // 已注册则返回
            }

            chars.put(chr.getId(), chr); // 添加玩家到集合
            artisanRun.enter(chr.getId());
            chr.setEventInstance(this); // 设置玩家事件实例
        } finally {
            writeLock.unlock(); // 释放写锁
        }

        if (runEntryScript) {
            try {
                invokeScriptFunction("playerEntry", EventInstanceManager.this, chr);// 调用玩家进入脚本函数
            } catch (ScriptException | NoSuchMethodException ex) {
                ex.printStackTrace();
                if (partyQuest != null && getPlayerById(chr.getId()) == chr) unregisterPlayer(chr);
                return;
            }
        }
        if (partyQuest != null && !disposed && chr.isLoggedInWorld() && chr.getEventInstance() == this
                && getPlayerById(chr.getId()) == chr) {
            partyQuest.registered(chr.getId());
        }
    }

    public void exitPlayer(final Character chr) {
        if (chr == null || !chr.isLoggedIn()) {
            return;
        }

        unregisterPlayer(chr);

        try {
            invokeScriptFunction("playerExit", EventInstanceManager.this, chr);
        } catch (ScriptException | NoSuchMethodException ex) {
            ex.printStackTrace();
        }
    }

    public void dropMessage(int type, String message) {
        for (Character chr : getPlayers()) {
            chr.dropMessage(type, message);
        }
    }

    public void restartEventTimer(long time) {
        stopEventTimer();
        startEventTimer(time);
    }

    public void startEventTimer(long time) {
        timeStarted = System.currentTimeMillis();
        eventTime = time;

        for (Character chr : getPlayers()) {
            chr.sendPacket(PacketCreator.getClock((int) (time / 1000)));
        }

        event_schedule = TimerManager.getInstance().schedule(() -> {
            dismissEventTimer();

            try {
                invokeScriptFunction("scheduledTimeout", EventInstanceManager.this);
            } catch (ScriptException | NoSuchMethodException ex) {
                log.error("事件脚本 {} 没有封装scheduledTimeout函数", em.getName(), ex);
            }
        }, time);
    }

    public void addEventTimer(long time) {
        if (event_schedule != null) {
            if (event_schedule.cancel(false)) {
                long nextTime = getTimeLeft() + time;
                eventTime += time;

                event_schedule = TimerManager.getInstance().schedule(() -> {
                    dismissEventTimer();

                    try {
                        invokeScriptFunction("scheduledTimeout", EventInstanceManager.this);
                    } catch (ScriptException | NoSuchMethodException ex) {
                        log.error("事件脚本 {} 没有封装scheduledTimeout函数", em.getName(), ex);
                    }
                }, nextTime);
            }
        } else {
            startEventTimer(time);
        }
    }

    private void dismissEventTimer() {
        for (Character chr : getPlayers()) {
            chr.sendPacket(PacketCreator.removeClock());
        }

        event_schedule = null;
        eventTime = 0;
        timeStarted = 0;
    }

    public void stopEventTimer() {
        if (event_schedule != null) {
            event_schedule.cancel(false);
            event_schedule = null;
        }

        dismissEventTimer();
    }

    public boolean isTimerStarted() {
        return eventTime > 0 && timeStarted > 0;
    }

    public long getTimeLeft() {
        return eventTime - (System.currentTimeMillis() - timeStarted);
    }

    public void registerParty(Character chr) {
        if (chr.isPartyLeader()) {
            registerParty(chr.getParty(), chr.getMap());
        }
    }

    public void registerParty(Party party, MapleMap map) {
        if (partyQuest != null) {
            registerStartingParty(party, map, party.getLeader().getPlayer());
            return;
        }
        for (PartyCharacter mpc : party.getEligibleMembers()) {
            if (mpc.isOnline()) {   // thanks resinate
                Character chr = map.getCharacterById(mpc.getId());
                if (chr != null) {
                    registerPlayer(chr);
                }
            }
        }
    }

    private boolean admitPartyQuest(Character leader, List<Character> members) {
        if (partyQuest == null) return true;
        if (leader == null || disposed || members.stream().noneMatch(chr -> chr.getId() == leader.getId())) {
            if (leader != null) leader.dropMessage(5, I18nUtil.getMessage("PartyQuest.unavailable"));
            return false;
        }
        var denial = partyQuest.enter(members.stream().map(chr -> new Member(chr.getId(), chr.getName())).toList());
        if (denial == null) return true;
        leader.dropMessage(5, I18nUtil.getMessage(denial.messageKey(), denial.memberName()));
        return false;
    }

    public synchronized boolean admitForcedPlayer(Character player) {
        if (battleMembers != null) return false; // 专属战场不接收缩地石等强制传入
        if (disposed || player == null || !player.isLoggedInWorld() || getPlayerById(player.getId()) != null) {
            return false;
        }
        return admitStartingPlayer(player, player);
    }

    boolean admitStartingPlayer(Character player, Character leader) {
        if (partyQuest == null) return true;
        return admitPartyQuest(leader, player != null && player.isLoggedInWorld() ? List.of(player) : List.of());
    }

    boolean admitStartingExpedition(Expedition exped, Character leader) {
        if (partyQuest == null) return true;
        int map = exped.getRecruitingMap().getId();
        return admitPartyQuest(leader, exped.getActiveMembers().stream()
                .filter(chr -> chr.getMapId() == map && chr.isLoggedInWorld()).toList());
    }

    boolean registerStartingParty(Party party, MapleMap map, Character leader) {
        if (partyQuest == null) {
            registerParty(party, map);
            return true;
        }
        // 复用事件自己的等级、地图和组队条件。固定同一份名单，整批成功后再执行 playerEntry。
        List<Character> roster = em.getEligibleParty(party).stream().filter(PartyCharacter::isOnline)
                .map(member -> map.getCharacterById(member.getId())).filter(Objects::nonNull)
                .filter(Character::isLoggedInWorld).toList();
        if (!admitPartyQuest(leader, roster)) return false;
        roster.forEach(this::registerPlayer);
        return hasStartingPlayers();
    }

    boolean hasStartingPlayers() {
        return partyQuest == null || (!disposed && getPlayerCount() > 0 && partyQuest.hasRegistrations());
    }

    /** 未开局的实例直接归还大厅，不触发退场冷却和家族任务重新排队脚本。 */
    synchronized void rejectPartyQuestStart() {
        if (partyQuest == null || eventStarted || disposed) return;
        rejectedStart = true;
        dispose(false);
    }

    // 仅专属战场设置。断线召回与脚本重进共用开战时已核验的角色号，通关后仍禁止补进。
    private Set<Integer> battleMembers;

    /** 只有五场独立战斗使用，名单不能在扣次和传送之间重新从世界服读取。 */
    synchronized boolean registerBattle(Expedition exped, List<Character> roster) {
        if (roster.isEmpty() || disposed || eventCleared || eventStarted || expedition != null) return false;
        battleMembers = new HashSet<>();
        for (Character member : roster) battleMembers.add(member.getId());
        if (battleMembers.size() != roster.size()) return false;
        attachExpedition(exped);
        try {
            for (Character chr : roster) {
                if (!chr.isLoggedInWorld() || !chr.isAlive() || chr.getEventInstance() != null
                        || chr.getMap() != exped.getRecruitingMap()) return false;
                registerPlayer(chr, false);
                if (getPlayerById(chr.getId()) != chr || chr.getEventInstance() != this) return false;
                invokeScriptFunction("playerEntry", this, chr);
            }
        } catch (ScriptException | NoSuchMethodException ex) {
            log.error(I18nUtil.getLogMessage("Expedition.admission.error", exped.getType().name(), ex.getMessage()), ex);
            return false;
        }
        return !disposed && !eventCleared && getPlayerCount() == roster.size()
                && roster.stream().allMatch(chr -> chr.isLoggedInWorld() && chr.getEventInstance() == this
                && getPlayerById(chr.getId()) == chr && chr.getMapId() == exped.getType().getBattleMap()
                && chr.getMap().getEventInstance() == this);
    }

    /** 入场失败时保留招募队伍，已传送的队员送回入口。仅销毁本轮空场，不触发正常退场冷却。 */
    synchronized void rejectBattleStart(MapleMap lobby) {
        if (eventStarted || disposed) return;
        List<Character> entered = getPlayers();
        rejectedStart = true;
        dispose(false);
        for (Character chr : entered) {
            if (chr.isLoggedInWorld() && chr.getEventInstance() == null && chr.getMap() != null
                    && chr.getMap().getEventInstance() == this) {
                chr.changeMap(lobby, 0);
            }
        }
    }

    private void attachExpedition(Expedition exped) {
        exped.armDeathCount();
        expedition = exped;
    }

    public void registerExpedition(Expedition exped) {
        if (disposed || eventCleared || expedition != null) {
            return;
        }
        attachExpedition(exped);
        registerExpeditionTeam(exped, exped.getRecruitingMap().getId());
    }

    private void registerExpeditionTeam(Expedition exped, int recruitMap) {
        for (Character chr : exped.getActiveMembers()) {
            if (chr.getMapId() == recruitMap) {
                registerPlayer(chr);
            }
        }
    }

    public void unregisterPlayer(final Character chr) {
        try {
            invokeScriptFunction("playerUnregistered", EventInstanceManager.this, chr);
        } catch (ScriptException | NoSuchMethodException ex) {
            log.error("事件脚本 {} 没有封装playerUnregistered函数", em.getName(), ex);
        }

        writeLock.lock();
        try {
            if (chars.get(chr.getId()) != chr) {
                return; // 旧脚本的退出回调不能移除同 ID 的重连角色
            }
            chars.remove(chr.getId());
            artisanRun.exit(chr.getId());
            if (chr.getEventInstance() == this) {
                chr.setEventInstance(null);
            }
        } finally {
            writeLock.unlock();
        }

        synchronized (deathCountLock) {
            Expedition run = expedition;
            if (run != null && run.getDeathCount() >= 0 && chr.getEventInstance() == null) {
                sendDeathCount(run, chr, -1);
            }
        }
        gridRemove(chr);
        dropExclusiveItems(chr);
    }

    public int getPlayerCount() {
        readLock.lock();
        try {
            return chars.size();
        } finally {
            readLock.unlock();
        }
    }

    public Map<Integer, Long> bossDropContributions(Monster mob) {
        Expedition run = expedition;
        if (disposed || mob.getMap().getEventInstance() != this) return Map.of();
        return run == null ? mob.getTakenDamageSnapshot() : run.bossDropContributions(mob);
    }

    public Character getPlayerById(int id) {
        readLock.lock();
        try {
            return chars.get(id);
        } finally {
            readLock.unlock();
        }
    }

    public List<Character> getPlayers() {
        readLock.lock();
        try {
            return new ArrayList<>(chars.values());
        } finally {
            readLock.unlock();
        }
    }

    private List<Character> getPlayerList() {
        readLock.lock();
        try {
            return new LinkedList<>(chars.values());
        } finally {
            readLock.unlock();
        }
    }

    public void registerMonster(Monster mob) {
        if (!mob.getStats().isFriendly()) { //We cannot register moon bunny
            mobs.add(mob);
        }
    }

    public void movePlayer(final Character chr) {
        try {
            invokeScriptFunction("moveMap", EventInstanceManager.this, chr);
        } catch (ScriptException | NoSuchMethodException ex) {
            ex.printStackTrace();
        }
    }

    public void changedMap(final Character chr, final int mapId) {
        try {
            invokeScriptFunction("changedMap", EventInstanceManager.this, chr, mapId);
        } catch (ScriptException | NoSuchMethodException ex) {
        } // optional
    }

    public void afterChangedMap(final Character chr, final int mapId) {
        try {
            invokeScriptFunction("afterChangedMap", EventInstanceManager.this, chr, mapId);
        } catch (ScriptException | NoSuchMethodException ex) {
        } // optional

        // SET_FIELD 清除旧面板，须在实际进图之后重发，包括多阶段地图与同图复活。
        synchronized (deathCountLock) {
            Expedition run = expedition;
            if (isCounting(run) && isPlayerInInstance(chr) && chr.getMapId() == mapId) {
                sendDeathCount(run, chr, run.getDeathCount());
            }
        }
    }

    public synchronized void changedLeader(final PartyCharacter ldr) {
        try {
            invokeScriptFunction("changedLeader", EventInstanceManager.this, ldr);
        } catch (ScriptException | NoSuchMethodException ex) {
            ex.printStackTrace();
        }

        leaderId = ldr.getId();
    }

    public void monsterKilled(final Monster mob, final boolean hasKiller) {
        int scriptResult = 0;

        scriptLock.lock();
        try {
            mobs.remove(mob);

            if (eventStarted) {
                scriptResult = 1;

                if (mobs.isEmpty()) {
                    scriptResult = 2;
                }
            }
        } finally {
            scriptLock.unlock();
        }

        if (scriptResult > 0) {
            boolean wasClear = eventCleared;
            Expedition run = expedition;
            if (!wasClear && run != null) {
                try {
                    run.recordPhase(this, mob, hasKiller);
                } catch (RuntimeException error) {
                    // Optional audit enrichment must never interrupt the event script.
                    log.warn("Unable to record expedition phase for mob {}", mob.getId(), error);
                }
            }
            try {
                invokeScriptFunction("monsterKilled", mob, EventInstanceManager.this, hasKiller);
            } catch (ScriptException | NoSuchMethodException ex) {
                ex.printStackTrace();
            } finally {
                // 仅认可原事件确认的胜利。取消、清图、变身和奖励箱不会触发个人结算。
                if (!wasClear && eventCleared && hasKiller) {
                    artisanRun.settle(this, mob, true, true);
                }
            }

            if (scriptResult > 1) {
                try {
                    invokeScriptFunction("allMonstersDead", EventInstanceManager.this, hasKiller);
                } catch (ScriptException | NoSuchMethodException ex) {
                    ex.printStackTrace();
                }
            }
        }
    }

    public void friendlyKilled(final Monster mob, final boolean hasKiller) {
        try {
            invokeScriptFunction("friendlyKilled", mob, EventInstanceManager.this, hasKiller);
        } catch (ScriptException | NoSuchMethodException ex) {
        } //optional
    }

    public void friendlyDamaged(final Monster mob) {
        try {
            invokeScriptFunction("friendlyDamaged", EventInstanceManager.this, mob);
        } catch (ScriptException | NoSuchMethodException ex) {
        } // optional
    }

    public void friendlyItemDrop(final Monster mob) {
        try {
            invokeScriptFunction("friendlyItemDrop", EventInstanceManager.this, mob);
        } catch (ScriptException | NoSuchMethodException ex) {
        } // optional
    }

    private boolean isCounting(Expedition run) {
        return run != null && expedition == run && !disposed && !eventCleared && run.getDeathCount() >= 0;
    }

    private boolean isPlayerInInstance(Character chr) {
        if (chr == null || chr.getEventInstance() != this || getPlayerById(chr.getId()) != chr) {
            return false;
        }
        MapleMap map = chr.getMap();
        return map != null && map.getEventInstance() == this;
    }

    private void sendDeathCount(Expedition run, Character chr, int remaining) {
        try {
            OutPacket packet = OutPacket.create(SendOpcode.EXPED_DEATH_COUNT);
            packet.writeInt(remaining);
            chr.sendPacket(packet);
        } catch (RuntimeException ex) {
            log.warn(I18nUtil.getLogMessage("Expedition.deathCount.error", run.getType(), chr.getId()), ex);
        }
    }

    private void chargeDeathCount(Character chr) {
        synchronized (deathCountLock) {
            Expedition run = expedition;
            if (!isCounting(run) || deathCountWipe != null || !isPlayerInInstance(chr)) {
                return;
            }
            int previous = run.consumeDeath();
            if (previous > 0) {
                for (Character member : getPlayers()) {
                    if (isPlayerInInstance(member)) {
                        sendDeathCount(run, member, previous - 1);
                    }
                }
            } else if (previous == 0) {
                // 仅登记一次。离开地图属性更新线程后再传送，避免持锁跨图。
                deathCountWipe = TimerManager.getInstance().schedule(() -> wipeExpedition(run), 1500);
            }
        }
    }

    private void wipeExpedition(Expedition run) {
        if (!isCounting(run)) {
            return;
        }
        for (Character member : getPlayers()) {
            if (!isCounting(run)) {
                return;
            }
            if (!isPlayerInInstance(member)) {
                continue;
            }
            try {
                MapleMap previous = member.getMap();
                MapleMap target = previous.getReturnMap();
                if (target == null || target.getEventInstance() != null || target.getPortal(0) == null) {
                    target = run.getRecruitingMap();
                }
                // 地图加载与异步脚本期间角色可能已离场或加入新副本。
                if (!isCounting(run) || !isPlayerInInstance(member) || member.getMap() != previous) {
                    continue;
                }
                member.dropMessage(1, I18nUtil.getMessage("Expedition.deathCount.exhausted"));
                unregisterPlayer(member);
                if (isCounting(run) && member.isLoggedInWorld() && member.getEventInstance() == null
                        && member.getMap() == previous && target != null && target.getEventInstance() == null) {
                    member.changeMap(target, 0); // 保留死亡状态，沿用正常复活流程
                }
            } catch (RuntimeException ex) {
                log.error(I18nUtil.getLogMessage("Expedition.deathCount.error", run.getType(), member.getId()), ex);
            }
        }
        if (isCounting(run)) {
            dispose();
        }
    }

    private void stopDeathCount() {
        synchronized (deathCountLock) {
            if (deathCountWipe != null) {
                deathCountWipe.cancel(false);
                deathCountWipe = null;
            }
            Expedition run = expedition;
            if (run != null && run.getDeathCount() >= 0) {
                run.disableDeathCount();
                for (Character member : getPlayers()) {
                    if (member.getEventInstance() == this) {
                        sendDeathCount(run, member, -1);
                    }
                }
            }
        }
    }

    public void playerKilled(final Character chr) {
        // 死亡时扣次，复活道具和 playerRevive 不重复扣次。保留脚本自己的死亡逻辑。
        chargeDeathCount(chr);
        ThreadManager.getInstance().newTask(() -> {
            try {
                invokeScriptFunction("playerDead", EventInstanceManager.this, chr);
            } catch (ScriptException | NoSuchMethodException ex) {
            } // optional
        });
    }

    public void reviveMonster(final Monster mob) {
        try {
            invokeScriptFunction("monsterRevive", EventInstanceManager.this, mob);
        } catch (ScriptException | NoSuchMethodException ex) {
        } // optional
    }

    public boolean revivePlayer(final Character chr) {
        try {
            Object b = invokeScriptFunction("playerRevive", EventInstanceManager.this, chr);
            if (b instanceof Boolean) {
                return (Boolean) b;
            }
        } catch (ScriptException | NoSuchMethodException ex) {
        } // optional

        return true;
    }

    public void playerDisconnected(final Character chr) {
        try {
            invokeScriptFunction("playerDisconnected", EventInstanceManager.this, chr);
        } catch (ScriptException | NoSuchMethodException ex) {
            ex.printStackTrace();
        }

        EventRecallCoordinator.getInstance().storeEventInstance(chr.getId(), this);
    }

    public void monsterKilled(Character chr, final Monster mob) {
        try {
            final int inc = (int) invokeScriptFunction("monsterValue", EventInstanceManager.this, mob.getId());

            if (inc != 0) {
                Integer kc = killCount.get(chr);
                if (kc == null) {
                    kc = inc;
                } else {
                    kc += inc;
                }
                killCount.put(chr, kc);
                if (expedition != null) {
                    expedition.monsterKilled(chr, mob);
                }
            }
        } catch (ScriptException | NoSuchMethodException ex) {
            ex.printStackTrace();
        }
    }

    public int getKillCount(Character chr) {
        Integer kc = killCount.get(chr);
        return (kc == null) ? 0 : kc;
    }

    public void dispose() {
        stopDeathCount();
        readLock.lock();
        try {
            for (Character chr : chars.values()) {
                if (chr.getEventInstance() == this) {
                    chr.setEventInstance(null);
                }
            }
        } finally {
            readLock.unlock();
        }

        dispose(false);
    }

    public synchronized void dispose(boolean shutdown) {    // should not trigger any event script method after disposed
        if (disposed) {
            return;
        }

        stopDeathCount();
        try {
            if (!rejectedStart) invokeScriptFunction("dispose", EventInstanceManager.this);
        } catch (ScriptException | NoSuchMethodException ex) {
            ex.printStackTrace();
        }
        disposed = true;

        ess.dispose();

        writeLock.lock();
        try {
            for (Character chr : chars.values()) {
                if (chr.getEventInstance() == this) {
                    chr.setEventInstance(null);
                }
            }
            chars.clear();
            mobs.clear();
            ess = null;
        } finally {
            writeLock.unlock();
        }

        if (event_schedule != null) {
            event_schedule.cancel(false);
            event_schedule = null;
        }

        killCount.clear();
        mapIds.clear();
        props.clear();
        objectProps.clear();

        // 清理伤害统计数据
        clearDamage();

        disposeExpedition();

        scriptLock.lock();
        try {
            if (rejectedStart) {
                em.discardPartyQuestInstance(this);
            } else if (!eventCleared) {
                em.disposeInstance(name);
            }
        } finally {
            scriptLock.unlock();
        }

        TimerManager.getInstance().schedule(() -> {
            mapManager.dispose();   // issues from instantly disposing some event objects found thanks to MedicOP
            writeLock.lock();
            try {
                mapManager = null;
                em = null;
            } finally {
                writeLock.unlock();
            }
        }, MINUTES.toMillis(1));
    }

    public MapManager getMapFactory() {
        return mapManager;
    }

    public void schedule(final String methodName, long delay) {
        readLock.lock();
        try {
            if (ess != null) {
                Runnable r = () -> {
                    try {
                        invokeScriptFunction(methodName, EventInstanceManager.this);
                    } catch (ScriptException | NoSuchMethodException ex) {
                        ex.printStackTrace();
                    }
                };

                ess.registerEntry(r, delay);
            }
        } finally {
            readLock.unlock();
        }
    }

    public String getName() {
        return name;
    }

    public MapleMap getMapInstance(int mapId) {
        MapleMap map = mapManager.getMap(mapId);
        map.setEventInstance(this);

        if (!mapManager.isMapLoaded(mapId)) {
            scriptLock.lock();
            try {
                if (em.getProperty("shuffleReactors") != null && em.getProperty("shuffleReactors").equals("true")) {
                    map.shuffleReactors();
                }
            } finally {
                scriptLock.unlock();
            }
        }
        return map;
    }

    public void setIntProperty(String key, Integer value) {
        setProperty(key, value);
    }

    public void setProperty(String key, Integer value) {
        setProperty(key, "" + value);
    }

    public void setProperty(String key, String value) {
        propertyLock.lock();
        try {
            props.setProperty(key, value);
        } finally {
            propertyLock.unlock();
        }
    }

    public Object setProperty(String key, String value, boolean prev) {
        propertyLock.lock();
        try {
            return props.setProperty(key, value);
        } finally {
            propertyLock.unlock();
        }
    }

    public void setObjectProperty(String key, Object obj) {
        propertyLock.lock();
        try {
            objectProps.put(key, obj);
        } finally {
            propertyLock.unlock();
        }
    }

    public String getProperty(String key) {
        propertyLock.lock();
        try {
            return props.getProperty(key);
        } finally {
            propertyLock.unlock();
        }
    }

    public int getIntProperty(String key) {
        propertyLock.lock();
        try {
            return Integer.parseInt(props.getProperty(key) != null ? props.getProperty(key) : String.valueOf(0));
        } finally {
            propertyLock.unlock();
        }
    }

    public Object getObjectProperty(String key) {
        propertyLock.lock();
        try {
            return objectProps.get(key);
        } finally {
            propertyLock.unlock();
        }
    }

    public void leftParty(final Character chr) {
        try {
            invokeScriptFunction("leftParty", EventInstanceManager.this, chr);
        } catch (ScriptException | NoSuchMethodException ex) {
            ex.printStackTrace();
        }
    }

    public void disbandParty() {
        try {
            invokeScriptFunction("disbandParty", EventInstanceManager.this);
        } catch (ScriptException | NoSuchMethodException ex) {
            ex.printStackTrace();
        }
    }

    public void clearPQ() {
        try {
            invokeScriptFunction("clearPQ", EventInstanceManager.this);
        } catch (ScriptException | NoSuchMethodException ex) {
            ex.printStackTrace();
        }
    }

    public void removePlayer(final Character chr) {
        try {
            invokeScriptFunction("playerExit", EventInstanceManager.this, chr);
        } catch (ScriptException | NoSuchMethodException ex) {
            ex.printStackTrace();
        }
    }

    public boolean isLeader(Character chr) {
        return (chr.getParty().getLeaderId() == chr.getId());
    }

    public boolean isEventLeader(Character chr) {
        return (chr.getId() == getLeaderId());
    }

    public final MapleMap getInstanceMap(final int mapid) {
        if (disposed) {
            return null;
        }
        mapIds.add(mapid);
        return getMapFactory().getMap(mapid);
    }

    /** 2026-12-24: CongMS eim.setInstanceMap 别名，复用 getInstanceMap 的实例地图登记语义。 */
    public final MapleMap setInstanceMap(final int mapid) {
        return getInstanceMap(mapid);
    }

    public final boolean disposeIfPlayerBelow(final byte size, final int towarp) {
        if (disposed) {
            return true;
        }
        if (chars == null) {
            return false;
        }

        MapleMap map = null;
        if (towarp > 0) {
            map = this.getMapFactory().getMap(towarp);
        }

        List<Character> players = getPlayerList();

        try {
            if (players.size() < size) {
                for (Character chr : players) {
                    if (chr == null) {
                        continue;
                    }

                    unregisterPlayer(chr);
                    if (towarp > 0) {
                        chr.changeMap(map, map.getPortal(0));
                    }
                }

                dispose();
                return true;
            }
        } catch (Exception ex) {
            ex.printStackTrace();
        }

        return false;
    }

    public void spawnNpc(int npcId, Point pos, MapleMap map) {
        NPC npc = LifeFactory.getNPC(npcId);
        if (npc != null) {
            npc.setPosition(pos);
            npc.setCy(pos.y);
            npc.setRx0(pos.x + 50);
            npc.setRx1(pos.x - 50);
            npc.setFh(map.getFootholds().findBelow(pos).getId());
            map.addMapObject(npc);
            map.broadcastNpcSpawn(npc);
        }
    }

    public void dispatchRaiseQuestMobCount(int mobid, int mapid) {
        Map<Integer, Character> mapChars = getInstanceMap(mapid).getMapPlayers();
        if (!mapChars.isEmpty()) {
            List<Character> eventMembers = getPlayers();

            for (Character evChr : eventMembers) {
                Character chr = mapChars.get(evChr.getId());

                if (chr != null && chr.isLoggedInWorld()) {
                    chr.raiseQuestMobCount(mobid);
                }
            }
        }
    }

    public Monster getMonster(int mid) {
        return (LifeFactory.getMonster(mid));
    }

    private List<Integer> convertToIntegerList(List<Object> objects) {
        List<Integer> intList = new ArrayList<>();

        for (Object object : objects) {
            intList.add((Integer) object);
        }

        return intList;
    }

    public void setEventClearStageExp(List<Object> gain) {
        onMapClearExp.clear();
        onMapClearExp.addAll(convertToIntegerList(gain));
    }

    public void setEventClearStageMeso(List<Object> gain) {
        onMapClearMeso.clear();
        onMapClearMeso.addAll(convertToIntegerList(gain));
    }

    public Integer getClearStageExp(int stage) {    //stage counts from ONE.
        if (stage > onMapClearExp.size()) {
            return 0;
        }
        return onMapClearExp.get(stage - 1);
    }

    public Integer getClearStageMeso(int stage) {   //stage counts from ONE.
        if (stage > onMapClearMeso.size()) {
            return 0;
        }
        return onMapClearMeso.get(stage - 1);
    }

    public List<Integer> getClearStageBonus(int stage) {
        List<Integer> list = new ArrayList<>();
        list.add(getClearStageExp(stage));
        list.add(getClearStageMeso(stage));

        return list;
    }

    private void dropExclusiveItems(Character chr) {
        AbstractPlayerInteraction api = chr.getAbstractPlayerInteraction();

        for (Integer item : exclusiveItems) {
            api.removeAll(item);
        }
    }

    public void dropAllExclusiveItems() {
        getPlayers().forEach(this::dropExclusiveItems);
    }

    public final void setExclusiveItems(List<Object> items) {
        List<Integer> exclusive = convertToIntegerList(items);

        writeLock.lock();
        try {
            exclusiveItems.addAll(exclusive);
        } finally {
            writeLock.unlock();
        }
    }

    public final void setEventRewards(List<Object> rwds, List<Object> qtys, int expGiven) {
        setEventRewards(1, rwds, qtys, expGiven);
    }

    public final void setEventRewards(List<Object> rwds, List<Object> qtys) {
        setEventRewards(1, rwds, qtys);
    }

    public final void setEventRewards(int eventLevel, List<Object> rwds, List<Object> qtys) {
        setEventRewards(eventLevel, rwds, qtys, 0);
    }

    public final void setEventRewards(int eventLevel, List<Object> rwds, List<Object> qtys, int expGiven) {
        // fixed EXP will be rewarded at the same time the random item is given

        if (eventLevel <= 0 || eventLevel > GameConfig.getServerInt("max_event_levels")) {
            return;
        }
        eventLevel--;    //event level starts from 1

        List<Integer> rewardIds = convertToIntegerList(rwds);
        List<Integer> rewardQtys = convertToIntegerList(qtys);

        //rewardsSet and rewardsQty hold temporary values
        writeLock.lock();
        try {
            collectionSet.put(eventLevel, rewardIds);
            collectionQty.put(eventLevel, rewardQtys);
            collectionExp.put(eventLevel, expGiven);
        } finally {
            writeLock.unlock();
        }
    }

    private byte getRewardListRequirements(int level) {
        if (level >= collectionSet.size()) {
            return 0;
        }

        byte rewardTypes = 0;
        List<Integer> list = collectionSet.get(level);

        for (Integer itemId : list) {
            rewardTypes |= (1 << ItemConstants.getInventoryType(itemId).getType());
        }

        return rewardTypes;
    }

    private boolean hasRewardSlot(Character player, int eventLevel) {
        byte listReq = getRewardListRequirements(eventLevel);   //gets all types of items present in the event reward list

        //iterating over all valid inventory types
        for (byte type = 1; type <= 5; type++) {
            if ((listReq >> type) % 2 == 1 && !player.hasEmptySlot(type)) {
                return false;
            }
        }

        return true;
    }

    public final boolean giveEventReward(Character player) {
        return giveEventReward(player, 1);
    }

    //gives out EXP & a random item in a similar fashion of when clearing KPQ, LPQ, etc.
    public final boolean giveEventReward(Character player, int eventLevel) {
        List<Integer> rewardsSet, rewardsQty;
        Integer rewardExp;

        readLock.lock();
        try {
            eventLevel--;       //event level starts counting from 1
            if (eventLevel >= collectionSet.size()) {
                return true;
            }

            rewardsSet = collectionSet.get(eventLevel);
            rewardsQty = collectionQty.get(eventLevel);

            rewardExp = collectionExp.get(eventLevel);
        } finally {
            readLock.unlock();
        }

        if (rewardExp == null) {
            rewardExp = 0;
        }

        if (rewardsSet == null || rewardsSet.isEmpty()) {
            if (rewardExp > 0) {
                player.gainExp(rewardExp);
            }
            return true;
        }

        if (!hasRewardSlot(player, eventLevel)) {
            return false;
        }

        AbstractPlayerInteraction api = player.getAbstractPlayerInteraction();
        int rnd = (int) Math.floor(Math.random() * rewardsSet.size());

        api.gainItem(rewardsSet.get(rnd), rewardsQty.get(rnd).shortValue());
        if (rewardExp > 0) {
            player.gainExp(rewardExp);
        }
        return true;
    }

    private void disposeExpedition() {
        // 开场失败只解除本次实例的关联。保留招募队伍，允许常规清理先撤回入场状态。
        if (rejectedStart) {
            expedition = null;
            return;
        }
        if (expedition != null) {
            expedition.dispose(eventCleared);

            scriptLock.lock();
            try {
                expedition.removeChannelExpedition(em.getChannelServer());
            } finally {
                scriptLock.unlock();
            }

            expedition = null;
        }
    }

    public final synchronized void startEvent() {
        eventStarted = true;

        try {
            invokeScriptFunction("afterSetup", EventInstanceManager.this);
        } catch (ScriptException | NoSuchMethodException ex) {
            ex.printStackTrace();
        }
    }

    /** 仅记入通关统计。守卫泰利斯的出口不触发全队加分和停表，保持原脚本行为。 */
    public final boolean recordPartyQuestCompletion() {
        return partyQuest == null || (!disposed && partyQuest.complete());
    }

    public final void setEventCleared() {
        if (!recordPartyQuestCompletion()) return;
        eventCleared = true;
        stopDeathCount();

        for (Character chr : getPlayers()) {
            chr.awardQuestPoint(GameConfig.getServerInt("quest_point_per_event_clear"));
        }

        scriptLock.lock();
        try {
            em.disposeInstance(name);
        } finally {
            scriptLock.unlock();
        }

        disposeExpedition();
    }

    public final boolean isEventCleared() {
        return eventCleared;
    }

    public final boolean isEventDisposed() {
        return disposed;
    }

    private boolean isEventTeamLeaderOn() {
        for (Character chr : getPlayers()) {
            if (chr.getId() == getLeaderId()) {
                return true;
            }
        }

        return false;
    }

    public final boolean checkEventTeamLacking(boolean leavingEventMap, int minPlayers) {
        if (eventCleared && getPlayerCount() > 1) {
            return false;
        }

        if (!eventCleared && leavingEventMap && !isEventTeamLeaderOn()) {
            return true;
        }
        return getPlayerCount() < minPlayers;
    }

    public final boolean isExpeditionTeamLackingNow(boolean leavingEventMap, int minPlayers, Character quitter) {
        if (eventCleared) {
            return leavingEventMap && getPlayerCount() <= 1;
        } else {
            // thanks Conrad for noticing expeditions don't need to have neither the leader nor meet the minimum requirement inside the event
            return getPlayerCount() <= 1;
        }
    }

    public final boolean isEventTeamLackingNow(boolean leavingEventMap, int minPlayers, Character quitter) {
        if (eventCleared) {
            return leavingEventMap && getPlayerCount() <= 1;
        } else {
            if (leavingEventMap && getLeaderId() == quitter.getId()) {
                return true;
            }
            return getPlayerCount() <= minPlayers;
        }
    }

    public final boolean isEventTeamTogether() {
        readLock.lock();
        try {
            if (chars.size() <= 1) {
                return true;
            }

            Iterator<Character> iterator = chars.values().iterator();
            Character mc = iterator.next();
            int mapId = mc.getMapId();

            for (; iterator.hasNext(); ) {
                mc = iterator.next();
                if (mc.getMapId() != mapId) {
                    return false;
                }
            }

            return true;
        } finally {
            readLock.unlock();
        }
    }

    public final void warpEventTeam(int warpFrom, int warpTo) {
        List<Character> players = getPlayerList();

        for (Character chr : players) {
            if (chr.getMapId() == warpFrom) {
                chr.changeMap(warpTo);
            }
        }
    }

    public final void warpEventTeam(int warpTo) {
        List<Character> players = getPlayerList();

        for (Character chr : players) {
            chr.changeMap(warpTo);
        }
    }

    public final void warpEventTeamToMapSpawnPoint(int warpFrom, int warpTo, int toSp) {
        List<Character> players = getPlayerList();

        for (Character chr : players) {
            if (chr.getMapId() == warpFrom) {
                chr.changeMap(warpTo, toSp);
            }
        }
    }

    public final void warpEventTeamToMapSpawnPoint(int warpTo, int toSp) {
        List<Character> players = getPlayerList();

        for (Character chr : players) {
            chr.changeMap(warpTo, toSp);
        }
    }

    public final int getLeaderId() {
        readLock.lock();
        try {
            return leaderId;
        } finally {
            readLock.unlock();
        }
    }

    public Character getLeader() {
        readLock.lock();
        try {
            return chars.get(leaderId);
        } finally {
            readLock.unlock();
        }
    }

    public final void setLeader(Character chr) {
        writeLock.lock();
        try {
            leaderId = chr.getId();
        } finally {
            writeLock.unlock();
        }
    }

    public final void showWrongEffect() {
        showWrongEffect(getLeader().getMapId());
    }

    public final void showWrongEffect(int mapId) {
        MapleMap map = getMapInstance(mapId);
        map.broadcastMessage(PacketCreator.showEffect("quest/party/wrong_kor"));
        map.broadcastMessage(PacketCreator.playSound("Party1/Failed"));
    }

    public final void showClearEffect() {
        showClearEffect(false);
    }

    public final void showClearEffect(boolean hasGate) {
        Character leader = getLeader();
        if (leader != null) {
            showClearEffect(hasGate, leader.getMapId());
        }
    }

    public final void showClearEffect(int mapId) {
        showClearEffect(false, mapId);
    }

    public final void showClearEffect(boolean hasGate, int mapId) {
        showClearEffect(hasGate, mapId, "gate", 2);
    }

    public final void showClearEffect(int mapId, String mapObj, int newState) {
        showClearEffect(true, mapId, mapObj, newState);
    }

    public final void showClearEffect(boolean hasGate, int mapId, String mapObj, int newState) {
        MapleMap map = getMapInstance(mapId);
        map.broadcastMessage(PacketCreator.showEffect("quest/party/clear"));
        map.broadcastMessage(PacketCreator.playSound("Party1/Clear"));
        if (hasGate) {
            map.broadcastMessage(PacketCreator.environmentChange(mapObj, newState));
            writeLock.lock();
            try {
                openedGates.put(map.getId(), new Pair<>(mapObj, newState));
            } finally {
                writeLock.unlock();
            }
        }
    }

    public final void recoverOpenedGate(Character chr, int thisMapId) {
        Pair<String, Integer> gateData = null;

        readLock.lock();
        try {
            if (openedGates.containsKey(thisMapId)) {
                gateData = openedGates.get(thisMapId);
            }
        } finally {
            readLock.unlock();
        }

        if (gateData != null) {
            chr.sendPacket(PacketCreator.environmentChange(gateData.getLeft(), gateData.getRight()));
        }
    }

    public final void giveEventPlayersStageReward(int thisStage) {
        List<Integer> list = getClearStageBonus(thisStage);     // will give bonus exp & mesos to everyone in the event
        giveEventPlayersExp(list.get(0));
        giveEventPlayersMeso(list.get(1));
    }

    public final void linkToNextStage(int thisStage, String eventFamily, int thisMapId) {
        giveEventPlayersStageReward(thisStage);
        thisStage--;    //stages counts from ONE, scripts from ZERO

        MapleMap nextStage = getMapInstance(thisMapId);
        Portal portal = nextStage.getPortal("next00");
        if (portal != null) {
            portal.setScriptName(eventFamily + thisStage);
        }
    }

    public final void linkPortalToScript(int thisStage, String portalName, String scriptName, int thisMapId) {
        giveEventPlayersStageReward(thisStage);
        thisStage--;    //stages counts from ONE, scripts from ZERO

        MapleMap nextStage = getMapInstance(thisMapId);
        Portal portal = nextStage.getPortal(portalName);
        if (portal != null) {
            portal.setScriptName(scriptName);
        }
    }

    // registers a player status in an event
    public final void gridInsert(Character chr, int newStatus) {
        writeLock.lock();
        try {
            playerGrid.put(chr.getId(), newStatus);
        } finally {
            writeLock.unlock();
        }
    }

    // unregisters a player status in an event
    public final void gridRemove(Character chr) {
        writeLock.lock();
        try {
            playerGrid.remove(chr.getId());
        } finally {
            writeLock.unlock();
        }
    }

    // checks a player status
    public final int gridCheck(Character chr) {
        readLock.lock();
        try {
            Integer i = playerGrid.get(chr.getId());
            return (i != null) ? i : -1;
        } finally {
            readLock.unlock();
        }
    }

    public final int gridSize() {
        readLock.lock();
        try {
            return playerGrid.size();
        } finally {
            readLock.unlock();
        }
    }

    public final void gridClear() {
        writeLock.lock();
        try {
            playerGrid.clear();
        } finally {
            writeLock.unlock();
        }
    }

    public boolean activatedAllReactorsOnMap(int mapId, int minReactorId, int maxReactorId) {
        return activatedAllReactorsOnMap(this.getMapInstance(mapId), minReactorId, maxReactorId);
    }

    public boolean activatedAllReactorsOnMap(MapleMap map, int minReactorId, int maxReactorId) {
        if (map == null) {
            return true;
        }

        for (Reactor mr : map.getReactorsByIdRange(minReactorId, maxReactorId)) {
            if (mr.getReactorType() != -1) {
                return false;
            }
        }

        return true;
    }

    /**
     * 开始记录伤害（仅在全局开关开启时生效）
     * 需要在副本初始化时调用（如 setup 或 playerEntry）
     */
    public void startDamageRecording() {
        if (recordDamage) return;
        if (GameConfig.getServerBoolean("damage_ranking")) {
            recordDamage = true;
        } else {
            log.debug("全局伤害统计未启用，无法记录伤害");
        }
    }

    public void addDamage(Character chr, long damage) {
        if (!recordDamage || chr == null || damage <= 0) return;

        long newValue = playerDamage.merge(chr.getId(), damage, Long::sum);
        playerNames.putIfAbsent(chr.getId(), chr.getName()); //保存角色名
        // 防止溢出
        if (newValue < 0) {
            log.warn("玩家 {} 伤害累计溢出，重置为最大值", chr.getName());
            playerDamage.put(chr.getId(), Long.MAX_VALUE);
        } else if (newValue > MAX_DAMAGE_THRESHOLD) {
            log.warn("玩家 {} 伤害累计接近最大值", chr.getName());
        }
    }

    // 添加通报伤害排名的方法
    public synchronized void broadcastDamageRanking() {
        if (!GameConfig.getServerBoolean("damage_ranking")) {
            log.debug("伤害统计功能已被服务器禁用。");
            return;
        }
        if (!recordDamage) {
            log.debug("该副本未开启伤害统计。");
            return;
        }
        if (playerDamage.isEmpty()) {
            log.debug("尚无伤害数据。");
            return;
        }

        // 按伤害值降序排序
        List<Map.Entry<Integer, Long>> sorted = new ArrayList<>(playerDamage.entrySet());
        sorted.sort((e1, e2) -> e2.getValue().compareTo(e1.getValue()));

        long totalDamage = sorted.stream().mapToLong(Map.Entry::getValue).sum();

        dropMessage(6, "========== 伤害统计 ==========");
        dropMessage(6, "总伤害: " + totalDamage);
        int rank = 1;
        for (Map.Entry<Integer, Long> entry : sorted) {
            if (rank > 5) break;
            int cid = entry.getKey();
            String name = playerNames.get(cid);
            if (name == null) {
                name = "未知玩家";   // fallback，理论上不会发生
            }
            dropMessage(6, rank + "名: " + name + " - " + entry.getValue() + " 伤害");
            rank++;
        }
        dropMessage(6, "==============================");
    }
    public synchronized void clearDamage() {
        recordDamage = false;
        playerDamage.clear();
        playerNames.clear();
    }
}
