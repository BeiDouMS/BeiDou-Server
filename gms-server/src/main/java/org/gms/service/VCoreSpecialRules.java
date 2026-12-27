package org.gms.service;

import org.gms.client.inventory.VCoreSkillEntry;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.DoubleSupplier;

/**
 * TMS282.5 data/protocol/tms282.3/vmatrix-data.json CoreData.spCoreOption。
 * 时间均为毫秒，效果值与时长取同号技能 common。0 值表示未验证模板，不开放购买。
 */
final class VCoreSpecialRules {
    static final int COST = 14;
    static final long DAY = 86_400_000L;
    static final int OWNED = 4, SELECTED = 5, NOT_OPEN = 6;
    enum Trigger { ATTACK, SAME_MOB, CHANCE, HIT, KILL, COMBO, SKILL, DEATH, RUNE }
    enum Effect { DAMAGE, CRITICAL, IGNORE, IMMUNE, EXPERIENCE, BOSS, REDUCE, HEAL }
    record Rule(int id, Trigger trigger, int count, int cooldown, int valid, double chance, int skill,
                Effect effect, int magnitude, int seconds) {
        boolean verified() {
            return magnitude > 0 && (seconds > 0 || effect == Effect.HEAL || effect == Effect.REDUCE);
        }
    }

    private static final Map<Integer, Rule> RULES = new LinkedHashMap<>();
    static {
        add(30000000, Trigger.KILL, 120, 60000, 30000, 0, 400007002, Effect.DAMAGE, 20, 10);
        add(30000001, Trigger.ATTACK, 1000, 60000, 30000, 0, 400007003, Effect.CRITICAL, 100, 10);
        add(30000002, Trigger.SAME_MOB, 800, 60000, 30000, 0, 400007005, Effect.IGNORE, 100, 10);
        add(30000006, Trigger.HIT, 100, 30000, 30000, 0, 400007011, Effect.EXPERIENCE, 50, 20);
        add(30000008, Trigger.CHANCE, 0, 30000, 30000, 0.001, 400007008, Effect.BOSS, 50, 10);
        add(30000009, Trigger.SKILL, 0, 120000, 0, 0, 400007014, Effect.BOSS, 50, 10);
        add(30000010, Trigger.KILL, 30, 10000, 30000, 0, 400007015, Effect.BOSS, 50, 10);
        add(30000012, Trigger.SKILL, 0, 120000, 0, 0, 400007016, Effect.IGNORE, 100, 10);
        add(30000014, Trigger.DEATH, 0, 60000, 30000, 0, 400007102, Effect.REDUCE, 30, 0);
        add(30000015, Trigger.COMBO, 50, 75000, 30000, 0, 400007103, Effect.REDUCE, 20, 0);
        add(30000016, Trigger.SKILL, 0, 30000, 0, 0, 400007104, Effect.HEAL, 100, 0);
        add(30000017, Trigger.HIT, 100, 30000, 30000, 0, 400007006, Effect.IMMUNE, 1, 10);
        add(30000018, Trigger.HIT, 100, 60000, 60000, 0, 400007107, Effect.REDUCE, 20, 0);
        add(30000019, Trigger.SAME_MOB, 800, 60000, 30000, 0, 400007017, Effect.CRITICAL, 100, 10);
        add(30000021, Trigger.RUNE, 0, 30000, 0, 0, 400007007, Effect.EXPERIENCE, 50, 20);
        add(30000022, Trigger.HIT, 100, 30000, 30000, 0, 400007106, Effect.REDUCE, 25, 0);
        add(30000023, Trigger.SKILL, 0, 30000, 0, 0, 400007013, Effect.DAMAGE, 100, 4);
        add(30000024, Trigger.HIT, 20, 30000, 30000, 0, 400007010, Effect.DAMAGE, 100, 2);
    }

    private VCoreSpecialRules() {}

    private static void add(int id, Trigger trigger, int count, int cooldown, int valid, double chance,
                            int skill, Effect effect, int value, int seconds) {
        RULES.put(id, new Rule(id, trigger, count, cooldown, valid, chance, skill, effect, value, seconds));
    }

    static Rule get(int id) { return RULES.get(id); }
    static Map<Integer, Rule> all() { return Collections.unmodifiableMap(RULES); }

    static int extensionCost(long expires, long now) {
        long minutes = (now + 30 * DAY - Math.max(expires, now)) / 60_000L;
        return minutes < 60 ? 0 : (int) Math.ceil(minutes * 0.0011D);
    }

    // 专属行不使用第二、第三技能字段，将下次可触发时间按毫秒拆为两个 INT。
    static long readyAt(VCoreSkillEntry row) {
        return (long) row.getSkill3() << 32 | Integer.toUnsignedLong(row.getSkill2());
    }

    static void reserve(VCoreSkillEntry row, long ready) {
        row.setSkill2((int) ready);
        row.setSkill3((int) (ready >>> 32));
    }

    static final class Counter {
        private long selectedAt;
        private long last = -1;
        private int target, count;

        Counter(long now) { selectedAt = now; }

        private void clear() {
            last = -1;
            target = count = 0;
        }

        boolean matches(Rule rule, Trigger event, int amount, int oid, long now, long ready, DoubleSupplier random) {
            if (amount <= 0 || now < selectedAt || (event == Trigger.ATTACK && oid <= 0)) return false;
            boolean attack = event == Trigger.ATTACK
                    && (rule.trigger == Trigger.SAME_MOB || rule.trigger == Trigger.CHANCE);
            if (!attack && rule.trigger != event) return false;
            if (rule.count > 0) {
                if (last >= 0 && (now < last || rule.valid > 0 && now - last >= rule.valid)) clear();
                if (rule.trigger == Trigger.SAME_MOB && target != oid) {
                    count = 0;
                    target = oid;
                }
                count = (int) Math.min(rule.count, (long) count + amount);
                last = now;
            }
            if (now < ready || count < rule.count
                    || rule.trigger == Trigger.SKILL && now - selectedAt < rule.cooldown) return false;
            if (rule.trigger == Trigger.CHANCE) {
                double roll = random.getAsDouble();
                if (!Double.isFinite(roll) || roll < 0 || roll >= rule.chance) return false;
            }
            clear();
            return true;
        }
    }
}
