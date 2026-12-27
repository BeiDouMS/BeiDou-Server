package org.gms.service.skill;

import org.gms.client.Skill;
import org.gms.client.BuffStat;
import org.gms.constants.skills.Spearman;
import org.gms.provider.Data;

import static org.mockito.Mockito.mock;
import org.gms.exception.BizException;
import org.gms.server.StatEffect;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class SkillSchemePublishTest {
    private final SkillSchemeManager manager = new SkillSchemeManager(null, null);

    private static Skill sample() {
        var skill = new Skill(23001000);
        var base = new StatEffect();
        base.applySchemeFields(Map.of("damage", 105, "mpCon", 8, "attackCount", 3, "mobCount", 3));
        skill.addLevelEffect(base);
        return skill;
    }

    private static Map<Integer, Map<Integer, Map<String, Object[]>>> row(String field, int before, int after) {
        return Map.of(23001000, Map.of(1, Map.of(field, new Object[]{before, after})));
    }

    @AfterEach
    void reset() {
        Skill.publishEffects(Map.of());
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.clear();
    }

    @Test
    void publishesCompleteSnapshotsAndRestoresBaseWithoutMutatingOldCasts() {
        Skill skill = sample();
        var base = skill.getBaseEffect(1);
        var first = manager.compile(row("damage", 105, 180), ignored -> skill);
        var second = manager.compile(row("mpCon", 8, 20), ignored -> skill);
        assertSame(base, skill.getEffect(1));
        manager.install(first, false);
        var ongoing = skill.getEffect(1);
        assertEquals(180, ongoing.getDamage());
        assertEquals(105, base.getDamage());
        manager.install(second, false);
        assertEquals(105, skill.getEffect(1).getDamage());
        assertEquals(20, skill.getEffect(1).getMpCon());
        assertEquals(180, ongoing.getDamage());
        manager.install(first, false);
        assertEquals(20, skill.getEffect(1).getMpCon());
        manager.install(manager.compile(Map.of(), ignored -> skill), false);
        assertSame(base, skill.getEffect(1));
        assertEquals(8, base.getMpCon());
    }

    @Test
    void failedDatabaseCommitDoesNotApplyOrBroadcast() {
        Skill skill = sample();
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        var next = manager.compile(row("mobCount", 3, 5), ignored -> skill);
        assertEquals(1, manager.publishAfterCommit(next));
        assertEquals(1, TransactionSynchronizationManager.getSynchronizations().size());
        TransactionSynchronizationManager.getSynchronizations().forEach(it ->
                it.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        assertSame(skill.getBaseEffect(1), skill.getEffect(1));
    }

    @Test
    void invalidEntriesCannotReplaceAnActiveVersion() {
        Skill skill = sample();
        manager.install(manager.compile(row("attackCount", 3, 7), ignored -> skill), false);
        assertThrows(BizException.class, () -> manager.compile(row("attackCount", 3, 16), ignored -> skill));
        assertThrows(BizException.class, () -> manager.compile(row("hpCon", 0, -5), ignored -> skill));
        assertThrows(BizException.class, () -> manager.compile(row("damage", 1, 0), ignored -> null));
        assertThrows(BizException.class, () -> manager.compile(row("other", 1, 2), ignored -> skill));
        assertEquals(7, skill.getEffect(1).getAttackCount());
    }

    @Test
    void changesRebuildBothHyperBodyStatsButLeaveExistingCastsAlone() {
        var base = StatEffect.loadSkillEffectFromData(mock(Data.class), Spearman.HYPER_BODY, true);
        var changed = base.withSchemeFields(Map.of("x", 77, "y", 38));
        assertNotSame(base.getStatups(), changed.getStatups());
        assertEquals(77, changed.getStatups().stream()
                .filter(p -> p.getLeft() == BuffStat.HYPERBODYHP).findFirst().orElseThrow().getRight().intValue());
        assertEquals(38, changed.getStatups().stream()
                .filter(p -> p.getLeft() == BuffStat.HYPERBODYMP).findFirst().orElseThrow().getRight().intValue());
        assertEquals(0, base.getStatups().stream()
                .filter(p -> p.getLeft() == BuffStat.HYPERBODYHP).findFirst().orElseThrow().getRight().intValue());
    }

    @Test
    void attackBuffsCanCrossZeroWithoutChangingPassiveOrDerivedSlots() {
        var base = StatEffect.loadSkillEffectFromData(mock(Data.class), Spearman.HYPER_BODY, true);
        var plus = base.withSchemeFields(Map.of("watk", 10, "matk", 12, "x", 42));
        assertEquals(base.getStatups().size() + 2, plus.getStatups().size());
        assertTrue(plus.getStatups().stream().anyMatch(p -> p.getLeft() == BuffStat.WATK && p.getRight() == 10));
        assertTrue(plus.getStatups().stream().anyMatch(p -> p.getLeft() == BuffStat.MATK && p.getRight() == 12));
        var zero = plus.withSchemeFields(Map.of("watk", 0, "matk", 0, "x", 65));
        assertEquals(base.getStatups().size(), zero.getStatups().size());
        assertFalse(zero.getStatups().stream().anyMatch(p -> p.getLeft() == BuffStat.MATK || p.getLeft() == BuffStat.WATK));
        assertTrue(zero.getStatups().stream().anyMatch(p -> p.getLeft() == BuffStat.HYPERBODYHP && p.getRight() == 65));
        var shot = StatEffect.loadSkillEffectFromData(mock(Data.class), 23001000, false);
        assertEquals(shot.getStatups().size(), shot.withSchemeFields(Map.of("watk", 10)).getStatups().size());
    }

    @Test
    void projectilesDriveHitCountForDerivedSkills() {
        for (int id : new int[]{23001000, 23101000, 5321012}) {
            var base = StatEffect.loadSkillEffectFromData(mock(Data.class), id, false);
            var next = base.withSchemeFields(Map.of("bulletCount", 5));
            assertEquals(5, next.getAttackCount());
            assertEquals(5, next.getBulletCount());
            assertEquals(1, base.getAttackCount());
        }
    }

    @Test
    void packetAndPublishedNumbersAreBuiltTogether() {
        Skill skill = sample();
        var next = manager.compile(row("mpCon", 8, 12), ignored -> skill);
        assertArrayEquals(new byte[]{0x45,0x37,1,0, (byte)168,(byte)247,(byte)94,(byte)1,1,1,1,3,12,0,0,0},
                next.packet().getBytes());
        assertEquals(12, next.effects().get(23001000).get(1).getMpCon());
    }
}
