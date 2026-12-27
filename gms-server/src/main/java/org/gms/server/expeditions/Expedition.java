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
import org.gms.config.GameConfig;
import org.gms.constants.id.MapId;
import org.gms.constants.id.MobId;
import org.gms.net.packet.Packet;
import org.gms.net.server.PlayerStorage;
import org.gms.net.server.Server;
import org.gms.net.server.channel.Channel;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.server.expeditions.ExpeditionBossAuditStore.AuditRow;
import org.gms.service.ExpeditionBossService;
import org.gms.service.PartyQuestService;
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
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicInteger;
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

    private final Character leader;
    private final ExpeditionType type;
    private final AtomicInteger deathCount = new AtomicInteger(-1);
    private volatile boolean registering;
    private final MapleMap startMap;
    private final List<String> bossLogs;
    private ScheduledFuture<?> schedule;
    private final Map<Integer, String> members = new ConcurrentHashMap<>();
    private final List<Integer> banned = new CopyOnWriteArrayList<>();
    private volatile long startTime;
    private final KillSettlement settlement = new KillSettlement();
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

    // 每场远征在注册队伍之前读取一次 game_config(server)，例如 zakum_expedition_death_count。
    // 未配置、非正数、非法值均关闭。品克缤由原有脚本 fallenPlayers 独立计数。
    public void armDeathCount() {
        if (type == ExpeditionType.PINKBEAN) {
            return;
        }
        String value = GameConfig.getServerString(type.name().toLowerCase(Locale.ROOT) + "_expedition_death_count");
        if (value == null || value.isBlank()) {
            return;
        }
        try {
            int count = Integer.parseInt(value.trim());
            deathCount.set(count > 0 ? count : -1);
        } catch (NumberFormatException ex) {
            log.warn(I18nUtil.getLogMessage("Expedition.deathCount.error", type, leader.getId()), ex);
        }
    }

    public int getDeathCount() {
        return deathCount.get();
    }

    // 返回扣减前的值。1 → 0 仍可继续，只有下一次在 0 上死亡才结束本场。
    public int consumeDeath() {
        return deathCount.getAndUpdate(value -> value > 0 ? value - 1 : value);
    }

    public void disableDeathCount() {
        deathCount.set(-1);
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
        disableDeathCount();
        settleKill(log && !registering);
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
        int minutes = (int) (duration / MINUTES.toMillis(1));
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
        // Announcements may fail after admission has already succeeded.
        startTime = System.currentTimeMillis();
        broadcastExped(PacketCreator.removeClock());
        if (!silent) {
            broadcastExped(PacketCreator.serverNotice(6, I18nUtil.getMessage("Expedition.start.message1")));
        }
        // 2026-12-07 远征审计：记录开始时间（与击杀审计 start_at 对应）
        log.info(I18nUtil.getLogMessage("Expedition.kill.start", type.name(), leader.getName(),
                startMap.getWorldServer().getId(), startMap.getChannelServer().getId(), startTime));
        // 2026-12-08：远征事件审计——每个在线成员记录 JOIN（进入远征）
        int w = startMap.getWorldServer().getId();
        int ch = startMap.getChannelServer().getId();
        // CWKPQ 的进入和完成由事件实例按队员统一记账，保留其余旧活动的远征审计。
        boolean isPQ = type != ExpeditionType.CWKPQ && ExpeditionBossService.isPartyQuest(type.name());
        for (Character chr : roster) {
            ExpeditionEventStore.logEvent(w, ch, type.name(), chr.getId(), chr.getName(),
                    ExpeditionEventStore.EV_JOIN, "expedition start, leader=" + leader.getName());
            // 2026-12-08：借 Expedition 框架的 5 个组队副本(PQ)也写 PQ 进入审计
            if (isPQ) {
                PartyQuestService.logVisit(w, ch, type.name(), chr.getId(), chr.getName(), "ENTER", 0, "PQ start via Expedition");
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

    // 只合并沿用同一血条的变身。箱子、小怪、联动部件和不同难度均不进入此表。
    private final PhaseDamage phases = new PhaseDamage();

    static final class PhaseDamage {
        private final Map<Integer, Map<Integer, Long>> history = new HashMap<>();

        static boolean accepts(ExpeditionType type, int map, int id, boolean killed, boolean changing) {
            if (type != ExpeditionType.PIERRE && type != ExpeditionType.CQ) return false;
            int delta = id - type.getFinalMob();
            return map == type.getBattleMap() && delta >= 0 && delta <= (type == ExpeditionType.CQ ? 3 : 2)
                    && (killed ? delta != 0 : changing);
        }

        synchronized void record(int oid, Map<Integer, Long> damage) {
            history.putIfAbsent(oid, Map.copyOf(damage));
        }

        synchronized Map<Integer, Long> combined(int oid, Map<Integer, Long> current) {
            Map<Integer, Long> result = new HashMap<>(current);
            history.forEach((old, damage) -> {
                if (old != oid) damage.forEach((cid, value) -> result.merge(cid, value, Long::sum));
            });
            return result;
        }
    }

    public void recordPhase(EventInstanceManager event, Monster mob, boolean killed) {
        if (type != ExpeditionType.PIERRE && type != ExpeditionType.CQ) return;
        MapleMap room = mob.getMap();
        if (room == null || room.getEventInstance() != event || event.isEventCleared() || event.isEventDisposed()) return;
        if (PhaseDamage.accepts(type, room.getId(), mob.getId(), killed, "1".equals(event.getProperty("isTransforming"))))
            phases.record(mob.getObjectId(), mob.getTakenDamageSnapshot());
    }

    /** 分身和变身阶段只在本次远征最终本体并入，按角色去重，每人只抽一次。 */
    public Map<Integer, Long> bossDropContributions(Monster mob) {
        Map<Integer, Long> damage = mob.getTakenDamageSnapshot();
        if ((type == ExpeditionType.PIERRE || type == ExpeditionType.CQ)
                && isFinalBoss(type, mob.getMap().getId(), mob.getId())) {
            damage = phases.combined(mob.getObjectId(), damage);
        }
        return damage;
    }

    /** 只选通关本体。开场封印、变身、部件、奖励箱和普通副本怪不能产生远征击杀。 */
    static boolean isFinalBoss(ExpeditionType type, int field, int mob) {
        if (type.hasDedicatedBattle()) return field == type.getBattleMap() && mob == type.getFinalMob();
        return switch (type) {
            case ZAKUM, CHAOS_ZAKUM -> field == 280030000 && mob == MobId.ZAKUM_3;
            case HORNTAIL, CHAOS_HORNTAIL -> field == 240060200 && mob == MobId.HORNTAIL;
            case PINKBEAN -> field == 270050100 && mob == MobId.PINK_BEAN;
            case SCARGA -> field == 551030200 && (mob == MobId.FURIOUS_TARGA || mob == MobId.FURIOUS_SCARLION);
            case SCARLION -> field == 551010000 && mob == MobId.FURIOUS_SCARLION;
            case KREXEL -> field == 541000300 && mob == 9420520;
            case SHOWA -> field == 801040100 && mob == 9400300;
            default -> false;
        };
    }

    /**
     * 经验回调先于脚本 monsterKilled。在此只冻结击杀时刻和伤害，通关由原实例确认。
     * 被动清图也能把 HP 置零，除龙王联动结算外，击杀者须对本体造成过实际伤害。
     */
    public void monsterKilled(Character chr, Monster mob) {
        if (registering || startTime <= 0 || chr == null || mob == null || mob.isAlive() || mob.isFake()) return;
        MapleMap field = mob.getMap();
        if (field == null || !isFinalBoss(type, field.getId(), mob.getId())) return;
        EventInstanceManager event = field.getEventInstance();
        if (event == null || event.isEventDisposed() || event.isEventCleared() || event.getTimeLeft() <= 0
                || !contains(chr) || chr.getMap() != field || chr.getEventInstance() != event
                || event.getPlayerById(chr.getId()) != chr) return;

        long killAt = System.currentTimeMillis();
        Map<Integer, Long> damage = mob.getTakenDamageSnapshot();
        if (damage.getOrDefault(chr.getId(), 0L) <= 0
                && !(mob.getId() == MobId.HORNTAIL && field.isHorntailDefeated())) return;
        // 终态的击杀资格仍只取本体本次受击，统计和 MVP 才跨形态。
        int mvpCid = mob.getHighestDamagerId();
        if (type == ExpeditionType.PIERRE || type == ExpeditionType.CQ) {
            damage = phases.combined(mob.getObjectId(), damage);
            long best = damage.getOrDefault(mvpCid, 0L);
            for (Entry<Integer, Long> entry : damage.entrySet()) {
                if (entry.getValue() > best || (entry.getValue() == best && entry.getKey() < mvpCid)) {
                    best = entry.getValue();
                    mvpCid = entry.getKey();
                }
            }
        }
        long totalDamage = 0;
        for (long value : damage.values()) totalDamage += value;
        Map<Integer, String> names = getMembers();
        // 招募名单中的在线成员也可能已经退出副本。击杀时冻结名单，脚本随后可能先清图再结算。
        Map<Integer, Character> audience = new HashMap<>();
        for (Character member : getActiveMembers()) {
            names.put(member.getId(), member.getName());
            if (member.getMap() == field && member.getEventInstance() == event
                    && event.getPlayerById(member.getId()) == member) {
                audience.put(member.getId(), member);
            }
        }
        String detail = ExpeditionBossAuditStore.buildDamageDetailJson(damage, names, mvpCid, audience.keySet(), totalDamage);
        settlement.capture(event, new AuditRow(
                startMap.getWorldServer().getId(), startMap.getChannelServer().getId(),
                type.name(), mob.getId(), mob.getName(), leader.getId(), leader.getName(),
                startTime, killAt, Math.max(0L, killAt - startTime), damage.size(), audience.size(),
                chr.getId(), chr.getName() == null ? names.get(chr.getId()) : chr.getName(),
                mvpCid == 0 ? null : mvpCid, names.get(mvpCid), damage.getOrDefault(mvpCid, 0L), totalDamage, detail), audience);
    }

    /** 同一远征的两个回调可能并发。只在锁中移交快照，不持锁执行数据库和网络操作。 */
    static final class KillSettlement {
        private EventInstanceManager source;
        private int firstScarga;
        private AuditRow pending;
        private Map<Integer, Character> audience = Map.of();
        private boolean closed;
        private boolean inserting;

        synchronized void capture(EventInstanceManager event, AuditRow row, Map<Integer, Character> recipients) {
            if (closed || pending != null || (source != null && source != event)) return;
            source = event;
            if (ExpeditionType.SCARGA.name().equals(row.expeditionType())) {
                if (firstScarga == 0) {
                    firstScarga = row.bossMobId();
                    return;
                }
                if (firstScarga == row.bossMobId()) return;
            }
            pending = row;
            audience = Map.copyOf(recipients);
        }

        synchronized AuditRow claim(boolean completed) {
            if (inserting) return null;
            if (!closed) {
                closed = true;
                // NPC 主动结束也调用 dispose(true)。仅接受原实例 setEventCleared 的确认。
                if (!completed || source == null || !source.isEventCleared()) {
                    pending = null;
                    audience = Map.of();
                }
                source = null;
            }
            if (!completed || pending == null) return null;
            inserting = true;
            return pending;
        }

        synchronized Map<Integer, Character> finish(boolean inserted) {
            var recipients = audience;
            if (inserted) {
                pending = null;
                audience = Map.of();
            }
            inserting = false;
            return recipients;
        }
    }

    void settleKill(boolean completed) {
        AuditRow row = settlement.claim(completed);
        if (row == null) return;
        boolean inserted;
        try {
            inserted = ExpeditionBossAuditStore.insert(row);
        } catch (RuntimeException e) {
            // 未写入时不给玩家报成功。保留已确认的快照，后续通关回调可以重试。
            settlement.finish(false);
            log.warn(I18nUtil.getLogMessage("Expedition.kill.audit.fail", type.name(), row.bossMobId(), e.toString()), e);
            return;
        }
        var recipients = settlement.finish(true);
        // 同一快照可能已由后台或上次断线前的提交写入。补账不能重放游戏侧副作用。
        if (!inserted) return;
        // 主表已落库，后续通知或附属日志异常均不得使主表重复插入。
        try {
            publishKill(row, recipients);
        } catch (RuntimeException e) {
            log.warn(I18nUtil.getLogMessage("Expedition.event.fail"), type.name(), ExpeditionEventStore.EV_KILL, e.toString(), e);
        }
    }

    private void publishKill(AuditRow row, Map<Integer, Character> recipients) {
        String timeStamp = new SimpleDateFormat("HH:mm:ss").format(new Date(row.killAt()));
        long sec = row.durationMs() / 1000;
        String elapsed = I18nUtil.getMessage("Expedition.getTimeString.message1", (int) (sec / 60), (int) (sec % 60));
        bossLogs.add(I18nUtil.getMessage("Expedition.monsterKilled.message1", row.bossName(), elapsed, timeStamp) + "\r\n");
        log.info(I18nUtil.getLogMessage("Expedition.kill.audit", type.name(), row.bossName(), row.bossMobId(),
                row.worldId(), row.channelId(), row.leaderName(), row.durationMs(), row.participantCount(),
                row.partyMemberCount(), row.killerName(), row.mvpName(), row.mvpDamage(), row.totalDamage(), row.damageDetailJson()));

        String durationHms = String.format(Locale.ROOT, "%02d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60);
        String notice = I18nUtil.getMessage("Expedition.kill.notice", row.killerName(),
                String.valueOf(row.channelId()), row.bossName(), durationHms);
        Packet packet = PacketCreator.serverNotice(0, notice);
        for (Character member : getActiveMembers()) {
            if (recipients.get(member.getId()) == member) member.sendPacket(packet);
        }

        ExpeditionEventStore.logEvent(row.worldId(), row.channelId(), type.name(), row.killerCid(),
                row.killerName(), ExpeditionEventStore.EV_KILL,
                "boss=" + row.bossMobId() + ", durationMs=" + row.durationMs() + ", totalDamage=" + row.totalDamage());
        if (type != ExpeditionType.CWKPQ && ExpeditionBossService.isPartyQuest(type.name())) {
            PartyQuestService.logVisit(row.worldId(), row.channelId(), type.name(), row.killerCid(), row.killerName(),
                    "COMPLETE", row.durationMs(), "boss=" + row.bossMobId());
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
