package org.gms.net.server.channel.handlers;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillMacro;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.processor.stat.AssignAPProcessor;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.packet.ByteBufInPacket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.gms.net.server.channel.handlers.UseCashItemHandler.supportsSkillReset;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CashPointResetTest {
    private static final short SLOT = 7;
    private static final int FROM = 1001004;
    private static final int TO = 1001005;
    private final Client client = mock(Client.class);
    private final Character player = mock(Character.class);
    private final Inventory cash = new Inventory(null, InventoryType.CASH, (short) 24);
    private final Map<Integer, Skill> templates = new HashMap<>();
    private final Map<Skill, SkillEntry> learned = new HashMap<>();

    @BeforeEach
    void setup() {
        when(client.getPlayer()).thenReturn(player);
        when(player.isAlive()).thenReturn(true);
        when(player.getJob()).thenReturn(Job.HERO);
        when(player.getSkills()).thenReturn(learned);
    }

    private Item stock(int id, short slot) {
        Item scroll = new Item(id, slot, (short) 2);
        cash.addItemFromDB(scroll);
        return scroll;
    }

    private Skill skill(int id, int level, int mastery, long expiration) {
        Skill skill = new Skill(id);
        for (int i = 0; i < 20; i++) skill.addLevelEffect(null);
        templates.put(id, skill);
        learned.put(skill, new SkillEntry((byte) level, mastery, expiration));
        return skill;
    }

    private InventoryTransfer submit(int id, int... fields) {
        ByteBuf body = Unpooled.buffer();
        try {
            for (int field : fields) body.writeIntLE(field);
            return UseCashItemHandler.resetPoints(client, new ByteBufInPacket(body), SLOT, id, cash, 1000L,
                    templates::get);
        } finally {
            body.release();
        }
    }

    @Test
    void bothApScrollIdsUseDestinationFirstAndChargeOnlySuccess() {
        for (int id : new int[]{5050000, 5050010}) {
            Item scroll = stock(id, SLOT);
            try (var ap = mockStatic(AssignAPProcessor.class)) {
                ap.when(() -> AssignAPProcessor.APResetAction(client, 64, 128)).thenReturn(false, true);
                assertNull(submit(id, 128, 64));
                assertEquals(2, scroll.getQuantity());
                assertNotNull(submit(id, 128, 64));
                assertEquals(1, scroll.getQuantity());
                assertNotNull(submit(id, 128, 64));
                assertNull(cash.getItem(SLOT));
            }
        }
    }

    @Test
    void staleSlotMalformedAndExpiredNeverConsumeAnotherScroll() {
        Item other = stock(5050001, (short) 1);
        assertNull(submit(5050001, TO, FROM));
        Item scroll = stock(5050001, SLOT);
        assertNull(submit(5050001, TO));
        assertNull(submit(5050001, TO, FROM, 0));
        assertNull(submit(5050001, TO, TO));
        scroll.setExpiration(1000L);
        assertNull(submit(5050001, TO, FROM));
        assertEquals(2, scroll.getQuantity());
        assertEquals(2, other.getQuantity());
        verify(player, never()).changeSkillLevel(any(), anyByte(), anyInt(), anyLong());
    }

    @Test
    void missingTemplateEmptySourceFullTargetAndMasteryCapReject() {
        Item scroll = stock(5050004, SLOT);
        skill(TO, 20, 0, -1);
        assertNull(submit(5050004, TO, FROM));
        Skill source = skill(FROM, 1, 0, -1);
        assertNull(submit(5050004, TO, FROM));
        int fourth = 1121008;
        Skill target = skill(fourth, 5, 5, -1);
        assertNull(submit(5050004, fourth, FROM));
        learned.get(target).skillLevel = 4;
        learned.get(source).skillLevel = 0;
        assertNull(submit(5050004, fourth, FROM));
        assertEquals(2, scroll.getQuantity());
        verify(player, never()).changeSkillLevel(any(), anyByte(), anyInt(), anyLong());
    }

    @Test
    void transferUsesBaseLevelsAndCleansUpOnlyRemovedSkill() {
        Item scroll = stock(5050001, SLOT);
        Skill from = skill(FROM, 1, 0, -1);
        Skill to = skill(TO, 3, 0, -1);
        SkillMacro macro = new SkillMacro(FROM, TO, FROM, "test", 0, 0);
        when(player.getSkillMacros()).thenReturn(new SkillMacro[]{macro, null});
        assertNotNull(submit(5050001, TO, FROM));
        verify(player).changeSkillLevel(from, (byte) 0, 0, -1);
        verify(player).changeSkillLevel(to, (byte) 4, 0, -1);
        assertEquals(0, macro.getSkill1());
        assertEquals(TO, macro.getSkill2());
        assertEquals(0, macro.getSkill3());
        verify(player).sendMacros();
        assertEquals(1, scroll.getQuantity());
    }

    @Test
    void scrollMatchesJobAndEvanStage() {
        assertTrue(supportsSkillReset(5050004, Job.HERO, FROM, 1121008));
        assertFalse(supportsSkillReset(5050004, Job.WARRIOR, FROM, TO));
        assertFalse(supportsSkillReset(5050001, Job.HERO, 1121008, TO));
        assertFalse(supportsSkillReset(5050001, Job.HERO, 2001001, TO));
        assertFalse(supportsSkillReset(5050001, Job.HERO, 1001, TO));
        assertFalse(supportsSkillReset(5050003, Job.ARAN4, 21110007, 21110002));
        assertTrue(supportsSkillReset(5050005, Job.EVAN2, 22001001, 22001002));
        assertTrue(supportsSkillReset(5050005, Job.EVAN2, 22101001, 22101002));
        assertFalse(supportsSkillReset(5050005, Job.EVAN2, 22001001, 22101002));
        assertFalse(supportsSkillReset(5050001, Job.EVAN2, 22001001, 22001002));
        assertTrue(supportsSkillReset(5050009, Job.EVAN10, 22181001, 22181002));
        assertFalse(supportsSkillReset(5050008, Job.EVAN10, 22181001, 22181002));
    }

    @Test
    void nightWalkerCannotTransferAwayTheLastPrerequisiteOrFundItsOwnUpgrade() {
        when(player.getJob()).thenReturn(Job.NIGHTWALKER2);
        Item scroll = stock(5050002, SLOT);
        Skill element = skill(14001021, 10, 0, -1);
        Skill passive = skill(14100026, 0, 0, -1);
        Skill other = skill(14100000, 0, 0, -1);
        when(player.learnedSkillRank(14001021)).thenReturn(10);
        assertNull(submit(5050002, 14100026, 14001021));
        learned.get(passive).skillLevel = 1;
        when(player.learnedSkillRank(14100026)).thenReturn(1);
        assertNull(submit(5050002, 14100000, 14001021));
        assertEquals(2, scroll.getQuantity());
        verify(player, never()).changeSkillLevel(any(), anyByte(), anyInt(), anyLong());
        when(player.learnedSkillRank(14100026)).thenReturn(0);
        learned.get(passive).skillLevel = 0;
        assertNotNull(submit(5050002, 14100000, 14001021));
        verify(player).changeSkillLevel(element, (byte) 9, 0, -1);
        verify(player).changeSkillLevel(other, (byte) 1, 0, -1);
        assertEquals(1, scroll.getQuantity());
    }

    @Test
    void nightWalkerFourthJobResetNeedsThirdJobAndUses282Mastery() {
        when(player.getJob()).thenReturn(Job.NIGHTWALKER4);
        Item scroll = stock(5050004, SLOT);
        skill(14121001, 2, 20, -1);
        Skill target = skill(14120007, 0, 0, -1);
        when(player.learnedSkillRank(14110028)).thenReturn(9, 10);
        assertNull(submit(5050004, 14120007, 14121001));
        assertEquals(2, scroll.getQuantity());
        assertNotNull(submit(5050004, 14120007, 14121001));
        verify(player).changeSkillLevel(target, (byte) 1, 10, -1);
        assertEquals(1, scroll.getQuantity());
    }
}
