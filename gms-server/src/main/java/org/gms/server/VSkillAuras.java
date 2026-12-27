package org.gms.server;

import org.gms.client.Character;
import org.gms.combat.damage.DefenseCalculator;
import org.gms.server.life.Element;
import org.gms.server.life.Monster;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;

/** 短时队伍加成。按角色对象而非账号绑定，不延长 083 原有增益或修改人物永久属性。 */
public final class VSkillAuras {
    private static final Map<Character, Object> SESSIONS = Collections.synchronizedMap(new WeakHashMap<>());

    private record Aura(WeakReference<Character> caster, int value, long until, Object session) {
        Aura(Character owner, int value, int seconds) {
            this(new WeakReference<>(owner), value, System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds),
                    SESSIONS.computeIfAbsent(owner, unused -> new Object()));
        }

        boolean valid(Character receiver) {
            var owner = caster.get();
            return owner != null && SESSIONS.get(owner) == session && until - System.nanoTime() > 0 && owner.isAlive() && owner.isLoggedInWorld()
                    && owner.getMap() == receiver.getMap() && (owner == receiver || owner.getPartyId() > 0
                    && owner.getPartyId() == receiver.getPartyId());
        }
    }

    private static final Map<Character, Aura> PRAYER = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Character, Aura> ANGEL = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Character, Aura> ELEMENTAL = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Character, Aura> BLAST_ARMOR = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Character, Aura> HEROS_WILL = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Character, Aura> LEGEND = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Character, Aura> BOMBARDMENT = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Character, Aura> PEACE = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Character, Aura> EMBER = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Monster, Aura> MARKS = Collections.synchronizedMap(new WeakHashMap<>());

    private VSkillAuras() {}

    static void leave(Character owner) {
        SESSIONS.remove(owner);
        PRAYER.remove(owner);
        ANGEL.remove(owner);
        EMBER.remove(owner);
        BOMBARDMENT.remove(owner);
        PEACE.remove(owner);
        BLAST_ARMOR.remove(owner);
        HEROS_WILL.remove(owner);
        LEGEND.remove(owner);
        ELEMENTAL.remove(owner);
    }

    private static boolean teammate(Character owner, Character member) {
        return member != null && member != owner && member.isAlive() && member.isLoggedInWorld()
                && owner.getMap() == member.getMap() && owner.getPartyId() > 0 && member.getPartyId() == owner.getPartyId();
    }

    static void pray(Character owner, int level, boolean restore) {
        int cap = 18 + level / 2;
        PRAYER.put(owner, new Aura(owner, cap, 3));
        int intelligence = Math.max(0, owner.getTotalInt());
        int percent = Math.min(10, 1 + intelligence / 2000);
        var members = owner.getPartyMembersOnSameMap().stream().filter(m -> teammate(owner, m))
                .filter(m -> {
                    var point = m.getPosition();
                    var here = owner.getPosition();
                    return point != null && Math.abs(point.x - here.x) <= 320 && point.y - here.y >= -300
                            && point.y - here.y <= 30;
                }).toList();
        int bonus = Math.clamp(6 + intelligence / 3000 - 3 * Math.max(0, members.size() - 1), 6, cap);
        for (var member : members) {
            var active = PRAYER.get(member);
            if (active != null && active.valid(member) && active.caster.get() != owner
                    && (active.caster.get() == member || active.value >= bonus)) continue;
            PRAYER.put(member, new Aura(owner, bonus, 3));
            if (restore) {
                member.addMPHP(member.getCurrentMaxHp() * percent / 100, member.getCurrentMaxMp() * percent / 100);
                member.dispelDebuffs();
            }
        }
    }

    static void heal(Character owner, int level) {
        ANGEL.put(owner, new Aura(owner, 100, 4));
        int bonus = Math.min(40, 5 + Math.max(0, owner.getTotalInt()) / 1250);
        for (var member : owner.getPartyMembersOnSameMap()) {
            if (!teammate(owner, member)) continue;
            member.addHP(member.getCurrentMaxHp() * (10 + level / 5) / 100);
            var active = ANGEL.get(member);
            if (active == null || !active.valid(member) || active.caster.get() == owner || active.value < bonus) {
                ANGEL.put(member, new Aura(owner, bonus, 4));
            }
        }
    }

    static void mark(Character owner, Monster mob) {
        MARKS.put(mob, new Aura(owner, 10, 60));
    }

    static void elemental(Character owner, int impacts) {
        ELEMENTAL.put(owner, new Aura(owner, 5 * Math.clamp(impacts, 1, 4), 10));
    }

    /** 仅在施放成功后登记。防爆 time=2500 是毫秒，净化描述为 3 秒。 */
    public static void cannonSupport(Character owner, StatEffect effect) {
        switch (effect.getSourceId()) {
            case 5311016 -> BLAST_ARMOR.put(owner, new Aura(new WeakReference<>(owner), 1,
                    System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(effect.getDuration()),
                    SESSIONS.computeIfAbsent(owner, unused -> new Object())));
            case 5321006 -> HEROS_WILL.put(owner, new Aura(owner, 1, 3));
            case 5321053 -> {
                int seconds = effect.getDuration() / 1000;
                LEGEND.put(owner, new Aura(owner, 10, seconds));
                for (var member : owner.getPartyMembersOnSameMap()) {
                    if (!teammate(owner, member)) continue;
                    int job = member.getJob().getId();
                    if (job >= 0 && job < 600 && effect.inCannonPartyRange(owner, member)) {
                        LEGEND.put(member, new Aura(owner, 10, seconds));
                    }
                }
            }
            default -> { }
        }
    }

    public static boolean protectedByWill(Character owner) {
        var aura = HEROS_WILL.get(owner);
        return aura != null && aura.valid(owner);
    }

    static boolean protectedByBlast(Character owner) {
        var aura = BLAST_ARMOR.get(owner);
        return aura != null && aura.valid(owner);
    }

    static void bombardment(Character owner, int level) {
        // common.s2 / s3。仅施放时的本人增益，第一次投放的队伍补给为独立效果。
        BOMBARDMENT.put(owner, new Aura(owner, 15 + level / 2, 60));
    }

    static void peace(Character owner, Character ally, int amount) {
        PEACE.put(ally, new Aura(owner, amount, 12));
    }

    static void ember(Character owner, int stacks) {
        EMBER.put(owner, new Aura(owner, 15 + 2 * stacks, 20));
    }

    /** 同种祝福只取一份。天使标记仅在首次符合条件的圣属性攻击中消费。 */
    public static double multiplier(Character owner, Monster mob, Element element, boolean magic) {
        return multiplier(owner, mob, element, magic, 0);
    }

    public static double multiplier(Character owner, Monster mob, Element element, boolean magic, int skill) {
        double result = skillMultiplier(owner, mob, element, magic, skill);
        // 普通飞镖已结算面板无视，仅补本人的标记差值。VSkillHit 则在原防御项中直接相加。
        int extra = magic ? 0 : VSkillExpansion.markIgnore(owner, mob);
        if (extra == 0) return result;
        var profile = owner.getCombatStatProfile();
        int remaining = DefenseCalculator.effectiveDefenseRate(mob.getStats().getPdr(), profile == null ? 0 : profile.ignorePDR);
        return result * DefenseCalculator.ignoreDefenseCorrection(remaining, extra);
    }

    static double skillMultiplier(Character owner, Monster mob, Element element, boolean magic, int skill) {
        double result = VSkillExpansion.multiplier(owner, mob, element, magic, skill);
        Aura peace = PEACE.get(owner);
        if (peace != null && peace.valid(owner)) result *= 1 + peace.value / 100.0;
        Aura legend = LEGEND.get(owner);
        if (legend != null && legend.valid(owner)) result *= 1 + legend.value / 100.0;
        Aura bombardment = BOMBARDMENT.get(owner);
        if (bombardment != null && bombardment.valid(owner)) result *= 1 + bombardment.value / 100.0;
        Aura elements = ELEMENTAL.get(owner);
        if (elements != null && elements.valid(owner)) result *= 1 + elements.value / 100.0;
        Aura pray = PRAYER.get(owner);
        if (pray != null && pray.valid(owner)) result *= 1 + pray.value / 100.0;
        Aura angel = ANGEL.get(owner);
        if (angel != null && angel.valid(owner)) result *= 1 + angel.value / 100.0;
        if (magic) {
            Aura ember = EMBER.get(owner);
            if (ember != null && ember.valid(owner) && owner.getTotalMagic() > 0) {
                result *= 1 + (double) ember.value / owner.getTotalMagic();
            }
        }
        if (element == Element.HOLY) {
            Aura mark = MARKS.get(mob);
            if (mark != null && mark.valid(owner) && MARKS.remove(mob, mark)) result *= 1 + mark.value / 100.0;
        }
        return result;
    }
}
