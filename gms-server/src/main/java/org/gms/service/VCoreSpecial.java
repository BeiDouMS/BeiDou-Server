package org.gms.service;

import org.gms.client.Character;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.VCoreSkillEntry;
import org.gms.combat.stat.CombatStatModifier;
import org.gms.combat.stat.CombatStatSource;
import org.gms.combat.stat.CombatStatType;
import org.gms.net.server.Server;
import org.gms.net.server.channel.handlers.VCoreHandler;
import org.gms.server.TimerManager;
import org.gms.util.PacketCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;

import static org.gms.service.VCoreService.*;
import static org.gms.service.VCoreSpecialRules.*;

/** 只接受已结算的游戏事件。核心状态、到期时间、触发冷却和余额在同一笔存档内发布。 */
public final class VCoreSpecial {
    private VCoreSpecial() {}
    private static final Logger log = LoggerFactory.getLogger(VCoreSpecial.class);
    private static final Map<Integer, Session> ACTIVE = new ConcurrentHashMap<>();

    private static final Map<Integer, LegacyExpiry> LEGACY = new ConcurrentHashMap<>();
    private record LegacyExpiry(Character owner, ScheduledFuture<?> timer) {}

    private static void cancelLegacy(int cid) {
        LegacyExpiry watch = LEGACY.remove(cid);
        if (watch != null && watch.timer != null) watch.timer.cancel(false);
    }

    // 旧档的限时核心可能先于当前特殊核心到期。仅在确有到期时间时注册一次刷新。
    private static void watchLegacy(Character chr, long now) {
        int cid = chr.getId();
        cancelLegacy(cid);
        long next = getCores(cid).stream().filter(e -> e.getSlot() == 1 || e.getSlot() == 2)
                .mapToLong(VCoreSkillEntry::getDateExpire).filter(end -> end > now).min().orElse(0);
        if (next <= 0) return;
        var timer = TimerManager.getInstance().schedule(() -> {
            synchronized (guard(cid)) {
                var watch = LEGACY.get(cid);
                if (watch == null || watch.owner != chr) return;
                watchLegacy(chr, System.currentTimeMillis());
            }
            chr.refreshCombatProfile();
            chr.sendCombatPanelStats();
            chr.sendPacket(VCoreHandler.listPacket(chr));
        }, next - now);
        LEGACY.put(cid, new LegacyExpiry(chr, timer));
    }

    private static final class Session {
        final Character owner;
        final Rule rule;
        final Counter counter;
        final int job;
        volatile long expiry, buffUntil;
        ScheduledFuture<?> timer;

        Session(Character owner, Rule rule, long expiry, long now) {
            this.owner = owner;
            this.rule = rule;
            this.job = owner.getJob().getId();
            this.expiry = expiry;
            this.counter = new Counter(now);
        }
        void cancel() {
            if (timer != null) timer.cancel(false);
            buffUntil = 0;
        }
    }

    static boolean connected(Rule rule) {
        return rule != null && rule.verified() && (rule.trigger() != Trigger.RUNE || VCoreRune.ready());
    }

    static boolean available(Rule rule) {
        if (!connected(rule)) return false;
        var skill = SkillFactory.getSkill(rule.skill());
        return skill != null && skill.getMaxLevel() > 0;
    }

    static boolean managed(VCoreSkillEntry row) {
        return row.getSlot() == OWNED || row.getSlot() == SELECTED;
    }

    private static VCoreSkillEntry findSpecial(List<VCoreSkillEntry> rows, int id) {
        for (var row : rows) if (managed(row) && row.getVcoreid() == id) return row;
        return null;
    }

    static int selected(List<VCoreSkillEntry> rows, long now) {
        int selected = 0;
        for (var row : rows) {
            if (row.getSlot() != SELECTED || row.getDateExpire() <= now) continue;
            if (selected != 0) return -1;
            selected = row.getVcoreid();
        }
        return selected;
    }

    /** 只构造回包视图，不把未购买模板写入角色背包。 */
    public static void appendViews(int cid, List<VCoreSkillEntry> output, long now) {
        var rows = getCores(cid);
        for (Rule rule : all().values()) {
            if (!available(rule)) {
                output.add(new VCoreSkillEntry(rule.id(), 0, 0, rule.skill(), 0, 0, -1L, NOT_OPEN, 0, 1));
                continue;
            }
            var source = findSpecial(rows, rule.id());
            long expiry = source == null ? 0 : source.getDateExpire();
            int state = source == null ? NOT_OPEN : expiry > now ? source.getSlot() : OWNED;
            int remaining = (int) Math.max(0, Math.min(Integer.MAX_VALUE, (expiry - now + 999) / 1000));
            int price = source == null ? COST : extensionCost(expiry, now);
            output.add(new VCoreSkillEntry(rule.id(), source == null ? 0 : 1, price, rule.skill(),
                    (int) expiry, (int) (expiry >>> 32), expiry, state, remaining, 0));
        }
    }

    public static int change(Character chr, int operation, int id, int quoted, int expectedActive, long expectedExpiry) {
        if (chr == null || !chr.isAlive() || chr.getLevel() < 200 || chr.requiresMerchantReload()) return CODE_INVALID_STATE;
        int cid = chr.getId();
        synchronized (guard(cid)) {
            if (!loadOnce(cid) || refresh(chr).isEmpty() || !available(get(id))) return CODE_NO_CONFIG;
            long now = System.currentTimeMillis();
            int code = changeAt(cid, operation, id, quoted, expectedActive, expectedExpiry, now);
            if (code != CODE_OK) return code;
            sync(chr, now);
        }
        return CODE_OK;
    }

    static int changeAt(int cid, int operation, int id, int quoted, int expectedActive, long expectedExpiry, long now) {
        var rule = get(id);
        if (!connected(rule)) return CODE_NO_CONFIG;
        var rows = copyRows(cid);
        int active = selected(rows, now);
        if (active < 0 || active != expectedActive || rows.stream().filter(e ->
                managed(e) && e.getVcoreid() == id).count() > 1) return CODE_INVALID_STATE;
        var row = findSpecial(rows, id);
        if (row == null ? expectedExpiry != 0 : row.getDateExpire() != expectedExpiry
                || row.getSkill1() != rule.skill() || row.getLevel() != 1) return CODE_INVALID_STATE;
        int cost = 0;
        switch (operation) {
            case 2 -> {
                if (row != null) return CODE_INVALID_STATE;
                cost = COST;
                rows.add(new VCoreSkillEntry(id, 1, 0, rule.skill(), 0, 0, now + 7 * DAY, OWNED, -1, 0));
            }
            case 3 -> {
                if (row == null) return CODE_NOT_FOUND;
                cost = extensionCost(row.getDateExpire(), now);
                if (cost <= 0) return CODE_INVALID_STATE;
                if (row.getDateExpire() <= now) row.setSlot(OWNED);
                row.setDateExpire(now + 30 * DAY);
            }
            case 4, 5 -> {
                if (row == null || row.getDateExpire() <= now || (operation == 4) == (id == active)) return CODE_INVALID_STATE;
                for (var previous : rows) if (previous.getSlot() == SELECTED) previous.setSlot(OWNED);
                if (operation == 4) row.setSlot(SELECTED);
            }
            default -> { return CODE_INVALID_STATE; }
        }
        if (quoted != cost) return CODE_INVALID_STATE;
        if (points(cid) < cost) return CODE_NO_POINTS;
        return saveSpecial(cid, rows, points(cid) - cost) ? CODE_OK : CODE_INVALID_STATE;
    }

    static void enter(Character chr, boolean enableSpecial) {
        synchronized (guard(chr.getId())) {
            long now = System.currentTimeMillis();
            if (enableSpecial) sync(chr, now);
            else clearSelected(chr.getId());
            watchLegacy(chr, now);
        }
    }

    private static void sync(Character chr, long now) {
        int cid = chr.getId();
        var rows = getCores(cid);
        int selected = selected(rows, now);
        var source = selected > 0 ? findSpecial(rows, selected) : null;
        Rule rule = get(selected);
        Session session = ACTIVE.get(cid);
        if (source == null || !available(rule) || source.getSkill1() != rule.skill() || source.getLevel() != 1) {
            clearSelected(cid);
            return;
        }
        if (session == null || session.owner != chr || session.rule.id() != selected
                || session.job != chr.getJob().getId() || session.expiry <= now) {
            clearSelected(cid);
            session = new Session(chr, rule, source.getDateExpire(), now);
            ACTIVE.put(cid, session);
        } else session.expiry = source.getDateExpire();
        schedule(session, now);
    }

    static void clear(int cid) {
        synchronized (guard(cid)) {
            cancelLegacy(cid);
            clearSelected(cid);
        }
    }

    private static void clearSelected(int cid) {
        synchronized (guard(cid)) {
            Session session = ACTIVE.remove(cid);
            if (session != null) session.cancel();
        }
    }

    public static void leave(Character chr) {
        if (chr == null) return;
        synchronized (guard(chr.getId())) {
            var session = ACTIVE.get(chr.getId());
            if (session != null && session.owner == chr) clearSelected(chr.getId());
            var watch = LEGACY.get(chr.getId());
            if (watch != null && watch.owner == chr) cancelLegacy(chr.getId());
        }
    }

    private static void schedule(Session session, long now) {
        if (session.timer != null) session.timer.cancel(false);
        long next = session.buffUntil > now ? Math.min(session.expiry, session.buffUntil) : session.expiry;
        session.timer = TimerManager.getInstance().schedule(() -> expire(session), Math.max(1, next - now));
    }

    private static void expire(Session session) {
        Character chr = session.owner;
        boolean expired;
        synchronized (guard(chr.getId())) {
            if (ACTIVE.get(chr.getId()) != session) return;
            long now = System.currentTimeMillis();
            expired = now >= session.expiry;
            if (expired) clearSelected(chr.getId());
            else {
                if (session.buffUntil <= now) session.buffUntil = 0;
                schedule(session, now);
            }
        }
        chr.refreshCombatProfile();
        chr.sendCombatPanelStats();
        if (expired) chr.sendPacket(VCoreHandler.listPacket(chr));
    }

    public static void attack(Character chr, Map<Integer, Integer> positiveLinesByOid) {
        if (chr == null || positiveLinesByOid == null) return;
        VCoreRuneEffects.onAttack(chr, positiveLinesByOid);
        Session s = ACTIVE.get(chr.getId());
        if (s == null || s.owner != chr) return;
        int first = 0, total = 0;
        for (var hit : positiveLinesByOid.entrySet()) {
            if (hit.getKey() == null || hit.getValue() == null || hit.getKey() <= 0 || hit.getValue() <= 0) continue;
            if (s.rule.trigger() == Trigger.SAME_MOB) event(chr, Trigger.ATTACK, hit.getValue(), hit.getKey());
            else {
                if (first == 0) first = hit.getKey();
                total = (int) Math.min(Integer.MAX_VALUE, (long) total + hit.getValue());
            }
        }
        if (total > 0) event(chr, Trigger.ATTACK, total, first);
    }

    public static void hit(Character chr) { event(chr, Trigger.HIT, 1, 0); }
    public static void kill(Character chr) {
        // 282 实际击杀结算同时派发 KILL 和 COMBO_KILL，每次只计一次。
        event(chr, Trigger.KILL, 1, 0);
        combo(chr);
    }
    public static void combo(Character chr) { event(chr, Trigger.COMBO, 1, 0); }
    static void rune(Character chr) { event(chr, Trigger.RUNE, 1, 0); }
    public static void death(Character chr) { event(chr, Trigger.DEATH, 1, 0); }
    public static void skill(Character chr) { event(chr, Trigger.SKILL, 1, 0); }

    private static void event(Character chr, Trigger type, int amount, int oid) {
        if (chr == null || !ACTIVE.containsKey(chr.getId())) return;
        int cid = chr.getId();
        try {
            Rule rule;
            synchronized (guard(cid)) {
                Session session = ACTIVE.get(cid);
                if (session == null || session.owner != chr || chr.getLevel() < 200
                        || session.job != chr.getJob().getId() || (type != Trigger.DEATH && !chr.isAlive())) return;
                long now = System.currentTimeMillis();
                if (now >= session.expiry) return;
                rule = session.rule;
                var row = findSpecial(getCores(cid), rule.id());
                if (row == null || row.getSlot() != SELECTED || row.getDateExpire() <= now
                        || !session.counter.matches(rule, type, amount, oid, now, readyAt(row),
                        ThreadLocalRandom.current()::nextDouble)) return;
                var next = copyRows(cid);
                reserve(findSpecial(next, rule.id()), now + rule.cooldown());
                if (!saveSpecial(cid, next, points(cid))) return;
                if (rule.seconds() > 0) {
                    session.buffUntil = Math.min(session.expiry, now + rule.seconds() * 1000L);
                    schedule(session, now);
                }
            }
            apply(chr, rule);
        } catch (RuntimeException failure) {
            log.warn("[V核心] 特殊效果处理失败 cid={}", cid, failure);
        }
    }

    private static void apply(Character chr, Rule rule) {
        switch (rule.effect()) {
            case HEAL -> {
                if (chr.isAlive()) chr.addHP(Math.max(0, chr.getCurrentMaxHp() - chr.getHp()));
            }
            case REDUCE -> reduce(chr, rule.magnitude());
            default -> {
                chr.refreshCombatProfile();
                chr.sendCombatPanelStats();
            }
        }
        chr.sendPacket(VCoreHandler.effect(rule.skill(), rule.seconds()));
    }

    static long reducedDuration(long remaining, int percent) {
        if (remaining <= 0 || percent <= 0 || percent > 100) return remaining;
        return remaining - (remaining / 100 * percent + remaining % 100 * percent / 100);
    }

    private static void reduce(Character chr, int percent) {
        long now = Server.getInstance().getCurrentTime();
        for (var cooldown : chr.getAllCooldowns()) {
            int id = cooldown.skillId;
            if (id <= 0 || id == 5221999 || id / 1000 == 400007 || cooldown.startTime <= 0
                    || cooldown.length <= 0 || cooldown.length == Long.MAX_VALUE || cooldown.startTime > now) continue;
            var skill = SkillFactory.getSkill(id);
            if (skill == null || skill.isNotCooltimeReset()) continue;
            long left = cooldown.length - (now - cooldown.startTime);
            long reduced = reducedDuration(left, percent);
            if (reduced >= left || !chr.reduceVCoreCooldown(id, cooldown.startTime, cooldown.length, now, reduced)) continue;
            chr.sendPacket(PacketCreator.skillCooldown(id, (int) Math.min(Short.MAX_VALUE, 1 + (reduced - 1) / 1000)));
        }
    }

    private static Rule buff(Character chr) {
        if (chr == null) return null;
        Session session = ACTIVE.get(chr.getId());
        if (session == null || session.owner != chr || chr.getLevel() < 200 || chr.getJob() == null
                || chr.getJob().getId() != session.job) return null;
        long now = System.currentTimeMillis();
        return now < session.expiry && now < session.buffUntil ? session.rule : null;
    }

    public static boolean invulnerable(Character chr) {
        var rule = buff(chr);
        return rule != null && rule.effect() == Effect.IMMUNE;
    }

    public static int experiencePercent(Character chr) {
        var rule = buff(chr);
        return rule != null && rule.effect() == Effect.EXPERIENCE ? rule.magnitude() : 0;
    }

    public static void modifiers(Character chr, List<CombatStatModifier> output) {
        var rule = buff(chr);
        if (rule == null) return;
        CombatStatType type = switch (rule.effect()) {
            case DAMAGE -> CombatStatType.DAM_R;
            case BOSS -> CombatStatType.BOSS_DAM_R;
            case CRITICAL -> CombatStatType.CRIT_RATE;
            case IGNORE -> CombatStatType.IGNORE_PDR;
            default -> null;
        };
        if (type != null) output.add(new CombatStatModifier(type, rule.magnitude(),
                CombatStatSource.SKILL_PASSIVE, "vcore:special:" + rule.skill()));
    }
}
