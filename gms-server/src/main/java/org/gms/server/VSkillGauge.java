package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.status.MonsterStatus;
import org.gms.server.life.Monster;

import java.util.EnumMap;
import java.util.Map;

import static org.gms.server.VSkillRule.*;

/** 同一角色的资源与短触发窗口。由 VSkillExpansion.Session 串行访问，不保存怪物或角色引用。 */
final class VSkillGauge {
    private static final class Stock {
        final int maximum;
        final long period;
        int count;
        long refill;

        Stock(int maximum, long period) {
            count = this.maximum = maximum;
            this.period = period;
        }

        int available(long now) {
            if (count < maximum && now >= refill) {
                long gained = 1 + (now - refill) / period;
                count = (int) Math.min(maximum, count + gained);
                refill += gained * period;
            }
            return count;
        }

        void spend(int amount, long now) {
            if (count == maximum) refill = now + period;
            count -= amount;
        }
    }

    private final Map<VSkillRule, Stock> stock = new EnumMap<>(VSkillRule.class);
    int arrows;
    long talismanAt;
    long windAt;
    private long chainAt;
    private long passiveChainAt;
    int beyond;
    long beyondUntil;
    int electricity;
    int spearChain;
    int wounds;
    int wounded;
    long woundDeadline;
    long thunderUntil;
    long protectedUntil;

    VSkillGauge() {
        stock.put(THOR, new Stock(3, 12000));
        stock.put(DASH, new Stock(6, 8000));
        stock.put(GALE, new Stock(3, 20000));
        stock.put(SILHOUETTE, new Stock(2, 50000));
    }

    // 400051007/013 共用子技能冷却 y；冷却期的被动闪电另受 z 限制。
    boolean lightningReady(long now, boolean passive) {
        return now >= chainAt && (!passive || now >= passiveChainAt);
    }

    void lightningFired(long now, boolean passive) {
        chainAt = now + 3000;
        if (passive) passiveChainAt = now + 6000;
    }

    int charges(VSkillRule rule, long now) {
        if (rule == SHARK) {
            if (now >= thunderUntil) electricity = 0;
            return electricity;
        }
        return stock.get(rule).available(now);
    }

    int required(VSkillRule rule, int vertical) {
        return switch (rule) {
            case GALE -> vertical < 0 ? 3 : vertical > 0 ? 2 : 1;
            case THOR, DASH -> 1;
            case SHARK -> 2;
            default -> 0;
        };
    }

    void spend(VSkillRule rule, int count, long now) {
        if (rule == SHARK) electricity -= count;
        else if (count > 0) stock.get(rule).spend(count, now);
    }

    void linkedAttack(long now) {
        electricity = Math.min(5, charges(SHARK, now) + 1);
        thunderUntil = now + 30000;
        spearChain = Math.min(9, spearChain + 1);
    }

    void wound(int oid, long now) {
        wounds = wounded == oid && now < woundDeadline ? Math.min(3, wounds + 1) : 1;
        wounded = oid;
        woundDeadline = now + 10000;
    }

    static boolean burning(Monster mob) {
        return mob.isBuffed(MonsterStatus.POISON) || mob.isBuffed(MonsterStatus.VENOMOUS_WEAPON);
    }

    static boolean validHit(Character player, int id) {
        if (id <= 0) return false;
        if (player.getJob() == Job.THUNDERBREAKER4) return id >= 15000000 && id < 15130000;
        return true;
    }
}
