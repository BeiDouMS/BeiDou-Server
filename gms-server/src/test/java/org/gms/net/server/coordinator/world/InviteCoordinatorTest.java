package org.gms.net.server.coordinator.world;

import org.gms.client.Character;
import org.gms.net.server.coordinator.partysearch.PartySearchCharacter;
import org.gms.net.server.coordinator.world.InviteCoordinator.InviteResultType;
import org.gms.net.server.coordinator.world.InviteCoordinator.InviteType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InviteCoordinatorTest {
    private static final int CANDIDATE = 74123;
    private static final int PARTY_ID = 312;
    private final Character sender = mock(Character.class);

    @AfterEach
    void clear() {
        InviteCoordinator.removePlayerIncomingInvites(CANDIDATE);
    }

    private void tick(int count) {
        for (int i = 0; i < count; i++) {
            InviteCoordinator.runTimeoutSchedule();
        }
    }

    @Test
    void ordinaryInvitationsKeepTheirSenderParametersAndTypeIsolation() {
        when(sender.isLoggedInWorld()).thenReturn(true);
        Object param = new Object();
        for (InviteType type : InviteType.values()) {
            assertTrue(InviteCoordinator.createInvite(type, sender, PARTY_ID, CANDIDATE, param));
            assertFalse(InviteCoordinator.createInvite(type, sender, PARTY_ID + 1, CANDIDATE));
            assertEquals(InviteResultType.NOT_FOUND,
                    InviteCoordinator.answerInvite(type, CANDIDATE, PARTY_ID + 1, true).result);
        }
        for (InviteType type : InviteType.values()) {
            var reply = InviteCoordinator.answerInvite(type, CANDIDATE, PARTY_ID, true);
            assertEquals(InviteResultType.ACCEPTED, reply.result);
            assertSame(sender, reply.from);
            assertArrayEquals(new Object[]{param}, reply.params);
            assertFalse(InviteCoordinator.hasInvite(type, CANDIDATE));
        }
        assertTrue(InviteCoordinator.createInvite(InviteType.PARTY, sender, PARTY_ID, CANDIDATE));
        assertEquals(0, InviteCoordinator.answerInvite(InviteType.PARTY, CANDIDATE, PARTY_ID, true).params.length);
    }

    @Test
    void ordinaryPartyInviteDoesNotConsumeASearchCandidate() {
        Character target = mock(Character.class);
        when(target.getId()).thenReturn(CANDIDATE);
        when(target.isLoggedInWorld()).thenReturn(true);
        PartySearchCharacter entry = new PartySearchCharacter(target);
        assertTrue(InviteCoordinator.createInvite(InviteType.PARTY, sender, PARTY_ID, CANDIDATE));
        assertFalse(InviteCoordinator.hasPartySearchInvite(CANDIDATE));
        assertNull(entry.callPlayer(42, 100000000));
        assertTrue(entry.isQueued());
        tick(7);
        assertFalse(InviteCoordinator.hasInvite(InviteType.PARTY, CANDIDATE));
        assertTrue(entry.isQueued());
        assertTrue(InviteCoordinator.createPartySearchInvite(sender, PARTY_ID, CANDIDATE, new Object(), () -> {}));
        assertTrue(InviteCoordinator.hasPartySearchInvite(CANDIDATE));
        assertNull(entry.callPlayer(42, 100000000));
        assertTrue(entry.isQueued());
    }

    @Test
    void onlyNaturalSearchExpiryRestoresTheCandidate() {
        AtomicInteger expired = new AtomicInteger();
        Object token = new Object();
        for (boolean accept : new boolean[]{true, false}) {
            assertTrue(InviteCoordinator.createPartySearchInvite(sender, PARTY_ID, CANDIDATE, token, expired::incrementAndGet));
            var result = InviteCoordinator.answerInvite(InviteType.PARTY, CANDIDATE, PARTY_ID, accept);
            assertEquals(accept ? InviteResultType.ACCEPTED : InviteResultType.DENIED, result.result);
            assertSame(token, result.params[0]);
        }
        assertTrue(InviteCoordinator.createPartySearchInvite(sender, PARTY_ID, CANDIDATE, token, expired::incrementAndGet));
        tick(6);
        InviteCoordinator.removePlayerIncomingInvites(CANDIDATE);
        assertTrue(InviteCoordinator.createPartySearchInvite(sender, PARTY_ID, CANDIDATE, token, expired::incrementAndGet));
        tick(6);
        assertEquals(0, expired.get());
        assertTrue(InviteCoordinator.hasInvite(InviteType.PARTY, CANDIDATE));
        tick(2);
        assertEquals(1, expired.get());
        assertFalse(InviteCoordinator.hasInvite(InviteType.PARTY, CANDIDATE));
    }

    @Test
    void cancelAndReplaceDuringTimeoutKeepsTheNewInvitation() throws Exception {
        try (var workers = Executors.newFixedThreadPool(2)) {
            for (int attempt = 0; attempt < 32; attempt++) {
                AtomicInteger expired = new AtomicInteger();
                assertTrue(InviteCoordinator.createPartySearchInvite(sender, PARTY_ID, CANDIDATE, new Object(), expired::incrementAndGet));
                tick(6);
                CountDownLatch start = new CountDownLatch(1);
                var timer = workers.submit(() -> {
                    start.await();
                    InviteCoordinator.runTimeoutSchedule();
                    return null;
                });
                var replace = workers.submit(() -> {
                    start.await();
                    InviteCoordinator.removeInvite(InviteType.PARTY, CANDIDATE);
                    return InviteCoordinator.createInvite(InviteType.PARTY, sender, PARTY_ID, CANDIDATE);
                });
                start.countDown();
                timer.get(5, TimeUnit.SECONDS);
                assertTrue(replace.get(5, TimeUnit.SECONDS));
                var reply = InviteCoordinator.answerInvite(InviteType.PARTY, CANDIDATE, PARTY_ID, true);
                assertEquals(InviteResultType.ACCEPTED, reply.result);
                assertEquals(0, reply.params.length);
                assertTrue(expired.get() <= 1);
            }
        }
    }

    @Test
    void replyAndNaturalTimeoutHaveOnlyOneWinner() throws Exception {
        try (var workers = Executors.newFixedThreadPool(2)) {
            for (int attempt = 0; attempt < 32; attempt++) {
                AtomicInteger expired = new AtomicInteger();
                assertTrue(InviteCoordinator.createPartySearchInvite(sender, PARTY_ID, CANDIDATE, new Object(), expired::incrementAndGet));
                tick(6);
                CountDownLatch start = new CountDownLatch(1);
                var timer = workers.submit(() -> {
                    start.await();
                    InviteCoordinator.runTimeoutSchedule();
                    return null;
                });
                var answer = workers.submit(() -> {
                    start.await();
                    return InviteCoordinator.answerInvite(InviteType.PARTY, CANDIDATE, PARTY_ID, true).result;
                });
                start.countDown();
                timer.get(5, TimeUnit.SECONDS);
                assertEquals(expired.get() == 1 ? InviteResultType.NOT_FOUND : InviteResultType.ACCEPTED,
                        answer.get(5, TimeUnit.SECONDS));
                assertFalse(InviteCoordinator.hasInvite(InviteType.PARTY, CANDIDATE));
            }
        }
    }
}
