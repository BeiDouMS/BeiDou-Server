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

package org.gms.server.expeditions;

import org.gms.client.Character;
import org.gms.constants.id.MapId;
import org.gms.constants.id.MobId;
import org.gms.net.packet.Packet;
import org.gms.net.server.PlayerStorage;
import org.gms.net.server.Server;
import org.gms.net.server.channel.Channel;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.server.TimerManager;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.util.PacketCreator;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;

import static java.util.concurrent.TimeUnit.MINUTES;
import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * @author Alan (SharpAceX)
 */
public class Expedition {
    private static final Logger log = LoggerFactory.getLogger(Expedition.class);

    private static final int[] EXPEDITION_BOSSES = {
            MobId.ZAKUM_1,
            MobId.ZAKUM_2,
            MobId.ZAKUM_3,
            MobId.ZAKUM_ARM_1,
            MobId.ZAKUM_ARM_2,
            MobId.ZAKUM_ARM_3,
            MobId.ZAKUM_ARM_4,
            MobId.ZAKUM_ARM_5,
            MobId.ZAKUM_ARM_6,
            MobId.ZAKUM_ARM_7,
            MobId.ZAKUM_ARM_8,
            MobId.HORNTAIL_PREHEAD_LEFT,
            MobId.HORNTAIL_PREHEAD_RIGHT,
            MobId.HORNTAIL_HEAD_A,
            MobId.HORNTAIL_HEAD_B,
            MobId.HORNTAIL_HEAD_C,
            MobId.HORNTAIL_HAND_LEFT,
            MobId.HORNTAIL_HAND_RIGHT,
            MobId.HORNTAIL_WINGS,
            MobId.HORNTAIL_LEGS,
            MobId.HORNTAIL_TAIL,
            MobId.SCARLION_STATUE,
            MobId.SCARLION,
            MobId.ANGRY_SCARLION,
            MobId.FURIOUS_SCARLION,
            MobId.TARGA_STATUE,
            MobId.TARGA,
            MobId.ANGRY_TARGA,
            MobId.FURIOUS_TARGA,
    };

    private final Character leader;
    private final ExpeditionType type;
    private volatile boolean registering;
    private final MapleMap startMap;
    private final List<String> bossLogs;
    private ScheduledFuture<?> schedule;
    private final Map<Integer, String> members = new ConcurrentHashMap<>();
    private final List<Integer> banned = new CopyOnWriteArrayList<>();
    private long startTime;
    /** 2026-12-07 远征击杀审计：一次远征只落一条审计（扎昆/黑龙多部位会多次触发 monsterKilled）。 */
    private volatile boolean killAuditWritten = false;
    private final Properties props = new Properties();
    private final boolean silent;
    private final int minSize;
    private final int maxSize;
    private final Lock pL = new ReentrantLock(true);

    public Expedition(Character player, ExpeditionType met, boolean sil, int minPlayers, int maxPlayers) {
        leader = player;
        members.put(player.getId(), player.getName());
        startMap = player.getMap();
        type = met;
        silent = sil;
        minSize = (minPlayers != 0) ? minPlayers : type.getMinSize();
        maxSize = (maxPlayers != 0) ? maxPlayers : type.getMaxSize();
        bossLogs = new CopyOnWriteArrayList<>();
    }

    public int getMinSize() {
        return minSize;
    }

    public int getMaxSize() {
        return maxSize;
    }

    public void beginRegistration() {
        registering = true;
        leader.sendPacket(PacketCreator.getClock((int) MINUTES.toSeconds(type.getRegistrationMinutes())));
        if (!silent) {
            startMap.broadcastMessage(leader, PacketCreator.serverNotice(6, I18nUtil.getMessage("Expedition.beginRegistration.message1", leader.getName())), false);
            leader.sendPacket(PacketCreator.serverNotice(6, I18nUtil.getMessage("Expedition.beginRegistration.message2")));
        }
        scheduleRegistrationEnd();
    }

    private void scheduleRegistrationEnd() {
        final Expedition exped = this;
        startTime = System.currentTimeMillis() + MINUTES.toMillis(type.getRegistrationMinutes());

        schedule = TimerManager.getInstance().schedule(() -> {
            synchronized (exped) {
                if (!registering) return;
                registering = false;
            }
            exped.removeChannelExpedition(startMap.getChannelServer());
            if (!silent) {
                startMap.broadcastMessage(PacketCreator.serverNotice(6, I18nUtil.getMessage("Expedition.scheduleRegistrationEnd.message1")));
            }
            dispose(false);
        }, MINUTES.toMillis(type.getRegistrationMinutes()));
    }

    public void dispose(boolean log) {
        broadcastExped(PacketCreator.removeClock());

        if (schedule != null) {
            schedule.cancel(false);
        }
        if (log && !registering) {
            log();
        }
    }

    private void log() {
        final String gmMessage = I18nUtil.getMessage("Expedition.log.message1", type, leader.getName(), getTimeString(getStartTime()));
        Server.getInstance().broadcastGMMessage(getLeader().getWorld(), PacketCreator.serverNotice(6, gmMessage));

        String log = I18nUtil.getMessage("Expedition.log.message2", type) + "\r\n";
        log += getTimeString(startTime) + "\r\n";

        for (String memberName : getMembers().values()) {
            log += ">>" + memberName + "\r\n";
        }
        log += I18nUtil.getMessage("Expedition.log.message3") + "\r\n";
        for (String message : bossLogs) {
            log += message;
        }
        log += "\r\n";

        Expedition.log.info(log);
    }

    private static String getTimeString(long then) {
        long duration = System.currentTimeMillis() - then;
        int seconds = (int) (duration / SECONDS.toMillis(1)) % 60;
        int minutes = (int) ((duration / MINUTES.toMillis(1)) % 60);
        return I18nUtil.getMessage("Expedition.getTimeString.message1", minutes, seconds);
    }

    public void finishRegistration() {
        registering = false;
    }

    public void start() {
        if (type.hasDedicatedBattle()) return;
        finishRegistration();
        registerExpeditionAttempt();
        announceStart(getActiveMembers());
    }

    /** 固定本次开战名单，验证、入场、扣次和审计只用这一份名单。 */
    public synchronized boolean startBattle(String eventName, Predicate<List<Character>> register) {
        if (!registering || !type.hasDedicatedBattle()) return false;
        List<Character> roster = List.copyOf(getActiveMembers());
        if (!ExpeditionBossLog.admitBattle(this, eventName, roster, () -> register.test(roster))) return false;
        finishRegistration();
        try {
            announceStart(roster);
        } catch (RuntimeException ex) {
            // 开战和扣次已成功，发送附加提示失败时不能二次扣次。
            log.warn(I18nUtil.getLogMessage("Expedition.admission.error", type.name(), ex.getMessage()), ex);
        }
        return true;
    }

    private void announceStart(List<Character> roster) {
        broadcastExped(PacketCreator.removeClock());
        if (!silent) {
            broadcastExped(PacketCreator.serverNotice(6, I18nUtil.getMessage("Expedition.start.message1")));
        }
        startTime = System.currentTimeMillis();
        // 2026-12-07 远征审计：记录开始时间（与击杀审计 start_at 对应）
        log.info(I18nUtil.getLogMessage("Expedition.kill.start", type.name(), leader.getName(),
                startMap.getWorldServer().getId(), startMap.getChannelServer().getId(), startTime));
        // 2026-12-08：远征事件审计——每个在线成员记录 JOIN（进入远征）
        int w = startMap.getWorldServer().getId();
        int ch = startMap.getChannelServer().getId();
        // CWKPQ 的进入和完成由事件实例按队员统一记账，保留其余旧活动的远征审计。
        boolean isPQ = type != ExpeditionType.CWKPQ && org.gms.service.ExpeditionBossService.isPartyQuest(type.name());
        for (Character chr : roster) {
            ExpeditionEventStore.logEvent(w, ch, type.name(), chr.getId(), chr.getName(),
                    ExpeditionEventStore.EV_JOIN, "expedition start, leader=" + leader.getName());
            // 2026-12-08：借 Expedition 框架的 5 个组队副本(PQ)也写 PQ 进入审计
            if (isPQ) {
                org.gms.service.PartyQuestService.logVisit(w, ch, type.name(), chr.getId(), chr.getName(), "ENTER", 0, "PQ start via Expedition");
            }
        }
        Server.getInstance().broadcastGMMessage(startMap.getWorld(), PacketCreator.serverNotice(6, I18nUtil.getMessage("Expedition.start.message2", type.toString(), leader.getName())));
    }

    public synchronized String addMember(Character player) {
        if (!registering) {
            return I18nUtil.getMessage("Expedition.addMember.message1");
        }
        if (banned.contains(player.getId())) {
            return I18nUtil.getMessage("Expedition.addMember.message2", leader.getName());
        }
        if (members.size() >= this.getMaxSize()) { //Would be a miracle if anybody ever saw this
            return I18nUtil.getMessage("Expedition.addMember.message3");
        }

        int channel = this.getRecruitingMap().getChannelServer().getId();
        if (!ExpeditionBossLog.attemptBoss(player.getId(), channel, this, false)) {    // thanks Conrad, Cato for noticing some expeditions have entry limit
            return I18nUtil.getMessage("Expedition.addMember.message4");
        }

        members.put(player.getId(), player.getName());
        player.sendPacket(PacketCreator.getClock((int) (startTime - System.currentTimeMillis()) / 1000));
        if (!silent) {
            broadcastExped(PacketCreator.serverNotice(6, I18nUtil.getMessage("Expedition.addMember.message5", player.getName())));
        }
        return I18nUtil.getMessage("Expedition.addMember.message6");
    }

    public synchronized int addMemberInt(Character player) {
        if (!registering) {
            return 1; //"Sorry, this expedition is already underway. Registration is closed!";
        }
        if (banned.contains(player.getId())) {
            return 2; //"Sorry, you've been banned from this expedition by #b" + leader.getName() + "#k.";
        }
        if (members.size() >= this.getMaxSize()) { //Would be a miracle if anybody ever saw this
            return 3; //"Sorry, this expedition is full!";
        }

        members.put(player.getId(), player.getName());
        player.sendPacket(PacketCreator.getClock((int) (startTime - System.currentTimeMillis()) / 1000));
        if (!silent) {
            broadcastExped(PacketCreator.serverNotice(6, I18nUtil.getMessage("Expedition.addMemberInt.message1", player.getName())));
        }
        return 0; //"You have registered for the expedition successfully!";
    }

    private void registerExpeditionAttempt() {
        int channel = this.getRecruitingMap().getChannelServer().getId();

        for (Character chr : getActiveMembers()) {
            ExpeditionBossLog.attemptBoss(chr.getId(), channel, this, true);
        }
    }

    private void broadcastExped(Packet packet) {
        for (Character chr : getActiveMembers()) {
            chr.sendPacket(packet);
        }
    }

    public synchronized boolean removeMember(Character chr) {
        if (members.remove(chr.getId()) != null) {
            chr.sendPacket(PacketCreator.removeClock());
            if (!silent) {
                broadcastExped(PacketCreator.serverNotice(6, I18nUtil.getMessage("Expedition.removeMember.message1", chr.getName())));
                chr.dropMessage(6, I18nUtil.getMessage("Expedition.removeMember.message2"));
            }
            return true;
        }

        return false;
    }

    public synchronized void ban(Entry<Integer, String> chr) {
        if (type.hasDedicatedBattle() && !registering) return;
        int cid = chr.getKey();
        if (!banned.contains(cid)) {
            banned.add(cid);
            members.remove(cid);

            if (!silent) {
                broadcastExped(PacketCreator.serverNotice(6, I18nUtil.getMessage("Expedition.ban.message1", chr.getValue())));
            }

            Character player = startMap.getWorldServer().getPlayerStorage().getCharacterById(cid);
            if (player != null && player.isLoggedInWorld()) {
                player.sendPacket(PacketCreator.removeClock());
                if (!silent) {
                    player.dropMessage(6, I18nUtil.getMessage("Expedition.ban.message2"));
                }
                if (ExpeditionType.ARIANT.equals(type) || ExpeditionType.ARIANT1.equals(type) || ExpeditionType.ARIANT2.equals(type)) {
                    player.changeMap(MapId.ARPQ_LOBBY);
                }
            }
        }
    }

    public void monsterKilled(Character chr, Monster mob) {
        // 旧经验回调早于脚本通关，不能让替身、小怪或宝箱抢占本次唯一击杀记录。
        if (type.hasDedicatedBattle() && (mob.getId() != type.getFinalMob()
                || mob.getMap() == null || mob.getMap().getId() != type.getBattleMap())) return;
        for (int expeditionBoss : EXPEDITION_BOSSES) {
            if (mob.getId() == expeditionBoss) { //If the monster killed was a boss
                String timeStamp = new SimpleDateFormat("HH:mm:ss").format(new Date());
                bossLogs.add(I18nUtil.getMessage("Expedition.monsterKilled.message1", mob.getName(), getTimeString(startTime), timeStamp) + "\r\n");
                recordKillAudit(chr, mob);
                return;
            }
        }
        // 2026-12-07：PinkBean/Papulatus/Balrog 等主体不在 EXPEDITION_BOSSES 数组，
        // 但它们仍是远征 boss，同样记审计与白色广播（bossLogs 旧文本只对上面数组保留）。
        recordKillAudit(chr, mob);
    }

    /**
     * 2026-12-07 远征 Boss 击杀：白色聊天区广播 + 详细服务日志 + 审计落库（一次远征幂等一条）。
     * 调用点 EIM.monsterKilled(chr,mob)（EventInstanceManager.java:620），此时 Monster.takenDamage 尚未清空。
     */
    private void recordKillAudit(Character chr, Monster mob) {
        long killAt = System.currentTimeMillis();
        long durationMs = startTime > 0 ? killAt - startTime : 0;

        // 个人伤害快照（cid→damage），MVP 取伤害最高者
        Map<Integer, Long> damage = mob.getTakenDamageSnapshot();
        int mvpCid = mob.getHighestDamagerId();
        long mvpDamage = damage.getOrDefault(mvpCid, 0L);
        long totalDamage = 0;
        for (Long v : damage.values()) {
            totalDamage += v;
        }
        // 角色名解析：击杀者/队长/MVP 优先从在线成员取，其次从 members Map 取
        List<Character> active = getActiveMembers();
        Map<Integer, String> names = new HashMap<>();
        Set<Integer> partyCids = new HashSet<>();
        for (Character c : active) {
            names.put(c.getId(), c.getName());
            partyCids.add(c.getId());
        }
        names.putAll(getMembers());
        String mvpName = names.get(mvpCid);
        String killerName = chr == null ? null : chr.getName();
        if (killerName == null && chr != null) {
            killerName = names.get(chr.getId());
        }
        Character leaderChr = getLeader();
        Integer leaderCid = leaderChr == null ? null : leaderChr.getId();
        String leaderName = leaderChr == null ? null : leaderChr.getName();

        // 白色聊天区广播（type0=SYSTEM 白字，UIChatBar.cpp:2413 确认 SYSTEM=WHITE）
        // 耗时格式 时:分:秒（用户 2026-12-07 追加要求）
        long sec = durationMs / 1000;
        String durationHms = String.format("%02d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60);
        String killerLabel = killerName == null ? (mvpName == null ? "未知" : mvpName) : killerName;
        String notice = I18nUtil.getMessage("Expedition.kill.notice", killerLabel,
                String.valueOf(startMap.getChannelServer().getId()), mob.getName(), durationHms);
        broadcastExped(PacketCreator.serverNotice(0, notice));

        // 详细服务日志（INFO，上线级审计节点）
        String detail = ExpeditionBossAuditStore.buildDamageDetailJson(damage, names, mvpCid, partyCids, totalDamage);
        log.info(I18nUtil.getLogMessage("Expedition.kill.audit", type.name(), mob.getName(), mob.getId(),
                startMap.getWorldServer().getId(), startMap.getChannelServer().getId(),
                leaderName, durationMs, damage.size(), active.size(),
                killerLabel, mvpName, mvpDamage, totalDamage, detail));

        // 审计落库（一次远征一条；扎昆/黑龙多部位只首次记）
        if (killAuditWritten) {
            return;
        }
        killAuditWritten = true;
        try {
            ExpeditionBossAuditStore.insert(new ExpeditionBossAuditStore.AuditRow(
                    startMap.getWorldServer().getId(), startMap.getChannelServer().getId(),
                    type.name(), mob.getId(), mob.getName(),
                    leaderCid, leaderName, startTime, killAt, durationMs,
                    damage.size(), active.size(),
                    chr == null ? null : chr.getId(), killerName,
                    mvpCid == 0 ? null : mvpCid, mvpName, mvpDamage, totalDamage, detail));
            // 2026-12-08：借 Expedition 框架的 PQ 完成审计（COMPLETE，耗时=本次远征时长）
            if (type != ExpeditionType.CWKPQ && org.gms.service.ExpeditionBossService.isPartyQuest(type.name())) {
                org.gms.service.PartyQuestService.logVisit(startMap.getWorldServer().getId(), startMap.getChannelServer().getId(),
                        type.name(), chr == null ? (leaderChr == null ? 0 : leaderChr.getId()) : chr.getId(),
                        chr == null ? leaderName : killerName, "COMPLETE", durationMs, "boss=" + mob.getId());
            }
            // 2026-12-08：远征事件审计——击杀事件（队长+击杀者）
            ExpeditionEventStore.logEvent(startMap.getWorldServer().getId(), startMap.getChannelServer().getId(),
                    type.name(), chr == null ? (leaderChr == null ? 0 : leaderChr.getId()) : chr.getId(),
                    chr == null ? leaderName : killerName, ExpeditionEventStore.EV_KILL,
                    "boss=" + mob.getId() + ", durationMs=" + durationMs + ", totalDamage=" + totalDamage);
        } catch (Exception e) {
            log.warn(I18nUtil.getLogMessage("Expedition.kill.audit.fail", type.name(), mob.getId(), e.toString()));
        }
    }

    public void setProperty(String key, String value) {
        pL.lock();
        try {
            props.setProperty(key, value);
        } finally {
            pL.unlock();
        }
    }

    public String getProperty(String key) {
        pL.lock();
        try {
            return props.getProperty(key);
        } finally {
            pL.unlock();
        }
    }

    public ExpeditionType getType() {
        return type;
    }

    public List<Character> getActiveMembers() {    // thanks MedicOP for figuring out an issue with broadcasting packets to offline members
        PlayerStorage ps = startMap.getWorldServer().getPlayerStorage();

        List<Character> activeMembers = new LinkedList<>();
        for (Integer chrid : getMembers().keySet()) {
            Character chr = ps.getCharacterById(chrid);
            if (chr != null && chr.isLoggedInWorld()) {
                activeMembers.add(chr);
            }
        }

        return activeMembers;
    }

    public Map<Integer, String> getMembers() {
        return new HashMap<>(members);
    }

    public List<Entry<Integer, String>> getMemberList() {
        List<Entry<Integer, String>> memberList = new LinkedList<>();
        Entry<Integer, String> leaderEntry = null;

        for (Entry<Integer, String> e : getMembers().entrySet()) {
            if (!isLeader(e.getKey())) {
                memberList.add(e);
            } else {
                leaderEntry = e;
            }
        }

        if (leaderEntry != null) {
            memberList.add(0, leaderEntry);
        }

        return memberList;
    }

    public final boolean isExpeditionTeamTogether() {
        List<Character> chars = getActiveMembers();
        if (chars.size() <= 1) {
            return true;
        }

        Iterator<Character> iterator = chars.iterator();
        Character mc = iterator.next();
        int mapId = mc.getMapId();

        for (; iterator.hasNext(); ) {
            mc = iterator.next();
            if (mc.getMapId() != mapId) {
                return false;
            }
        }

        return true;
    }

    public final void warpExpeditionTeam(int warpFrom, int warpTo) {
        List<Character> players = getActiveMembers();

        for (Character chr : players) {
            if (chr.getMapId() == warpFrom) {
                chr.changeMap(warpTo);
            }
        }
    }

    public final void warpExpeditionTeam(int warpTo) {
        List<Character> players = getActiveMembers();

        for (Character chr : players) {
            chr.changeMap(warpTo);
        }
    }

    public final void warpExpeditionTeamToMapSpawnPoint(int warpFrom, int warpTo, int toSp) {
        List<Character> players = getActiveMembers();

        for (Character chr : players) {
            if (chr.getMapId() == warpFrom) {
                chr.changeMap(warpTo, toSp);
            }
        }
    }

    public final void warpExpeditionTeamToMapSpawnPoint(int warpTo, int toSp) {
        List<Character> players = getActiveMembers();

        for (Character chr : players) {
            chr.changeMap(warpTo, toSp);
        }
    }

    public final boolean addChannelExpedition(Channel ch) {
        return ch.addExpedition(this);
    }

    public final void removeChannelExpedition(Channel ch) {
        ch.removeExpedition(this);
    }

    public Character getLeader() {
        return leader;
    }

    public MapleMap getRecruitingMap() {
        return startMap;
    }

    public boolean contains(Character player) {
        return members.containsKey(player.getId()) || isLeader(player);
    }

    public boolean isLeader(Character player) {
        return isLeader(player.getId());
    }

    public boolean isLeader(int playerid) {
        return leader.getId() == playerid;
    }

    public boolean isRegistering() {
        return registering;
    }

    public boolean isInProgress() {
        return !registering;
    }

    public long getStartTime() {
        return startTime;
    }

    public List<String> getBossLogs() {
        return bossLogs;
    }
}
