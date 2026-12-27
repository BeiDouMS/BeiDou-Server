package org.gms.server.hunt;

import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.opcodes.SendOpcode;
import org.gms.server.mobvac.MobVacSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.gms.server.hunt.HuntRules.*;
import static org.junit.jupiter.api.Assertions.*;

/** 纯规则与实际出站编码。无需数据库、游戏服、地图资源或网络。 */
public class HuntRulesTest {
    private static final int FIELD = 104040000;

    private static Request request(int op, int id, int session) {
        return new Request(VERSION, op, GATHER, 0, id, session, FIELD, 120);
    }

    @Test
    void validateAndMatchOnlyCurrentRequest() {
        Request start = request(START, 101, 0);
        assertTrue(start.valid());
        assertTrue(request(CHECK, 10, 0).valid());
        assertTrue(request(PULSE, 101, 30).valid());
        assertTrue(request(RELEASE, 101, 0).valid());
        assertFalse(request(START, 101, 30).valid());
        assertFalse(request(PULSE, 101, 0).valid());
        assertFalse(request(REVOKE, 101, 30).valid());
        assertFalse(request(START, 0, 0).valid());
        assertFalse(new Request(2, START, GATHER, 0, 1, 0, FIELD, 0).valid());
        assertFalse(new Request(1, START, FIXED, MANUAL, 1, 0, FIELD, 30).valid());
        assertFalse(new Request(1, START, GATHER, 4, 1, 0, FIELD, 30).valid());
        assertTrue(new Request(1, START, GATHER, RESUME, 1, 0, FIELD, 30).valid());
        assertTrue(new Request(1, CHECK, PATROL, RESUME, 1, 0, FIELD, 30).valid());
        assertFalse(new Request(1, CHECK, FIXED, MANUAL | RESUME, 1, 0, FIELD, 30).valid());
        Request resumed = new Request(1, START, PATROL, RESUME, 2, 0, FIELD, 30);
        assertTrue(new Request(1, PULSE, PATROL, RESUME, 2, 42, FIELD, 30).matches(resumed, 42));
        assertTrue(new Request(1, RELEASE, PATROL, RESUME, 2, 42, FIELD, 30).matches(resumed, 42));
        assertFalse(new Request(1, RELEASE, PATROL, 0, 2, 42, FIELD, 30).matches(resumed, 42));
        assertFalse(new Request(1, START, GATHER, 0, 1, 0, FIELD, 90).valid());
        assertTrue(start.matches(start, 30));
        assertTrue(request(RELEASE, 101, 0).matches(start, 30));
        assertTrue(request(RELEASE, 101, 30).matches(start, 30));
        assertFalse(request(RELEASE, 100, 0).matches(start, 30));
        assertFalse(request(RELEASE, 101, 29).matches(start, 30));
        assertFalse(request(PULSE, 101, 29).matches(start, 30));
        assertFalse(new Request(1, RELEASE, FIXED, 0, 101, 30, FIELD, 0).matches(start, 30));
        assertFalse(new Request(1, RELEASE, GATHER, 0, 101, 30, FIELD + 1, 0).matches(start, 30));
    }

    @Test
    void staleOwnerCallbackCannotCloseNewConnection() {
        Object leaving = new Object(), replacement = new Object();
        assertTrue(ownsVisit(42, 42, leaving, null));
        assertTrue(ownsVisit(42, 42, leaving, leaving));
        assertFalse(ownsVisit(42, 42, leaving, replacement));
        assertFalse(ownsVisit(42, 99, leaving, null));
        assertFalse(ownsVisit(42, 42, null, null));
    }

    @Test
    void cancellationAndReplay() {
        Requests ids = new Requests();
        ids.cancel(5);
        assertFalse(ids.accept(5));
        assertFalse(ids.accept(4));
        assertTrue(ids.accept(6));
        ids.cancel(5);
        assertFalse(ids.accept(6));
        assertTrue(ids.accept(7));
        assertTrue(new Requests().accept(1));
    }

    @Test
    void mutuallyExclusiveAndExplicitAssociation() {
        for (int mode : new int[]{FIXED, PATROL, GATHER}) {
            assertEquals(OK, orbConflict(mode, false, false));
            assertEquals(OTHER_ORB, orbConflict(mode, true, false));
            assertEquals(mode == GATHER ? OK : CLOSE_MANUAL, orbConflict(mode, true, true));
        }
        Requests ids = new Requests();
        // 值相同的对象仍代表不同场次。
        Object manual = new String("1"), replacement = new String("1");
        assertEquals(OK, association(false, false, false));
        assertEquals(ORB_ENDED, association(false, true, true));
        assertEquals(CONFIRM, association(true, false, false));
        assertEquals(CONFIRM, association(true, true, ids.confirmed(manual, 1)));
        ids.offer(manual, 1);
        assertEquals(OK, association(true, true, ids.confirmed(manual, 2)));
        assertEquals(CONFIRM, association(true, true, ids.confirmed(replacement, 3)));
        assertFalse(ids.confirmed(manual, 30001));
        ids.cancel(7);
        assertFalse(ids.confirmed(manual, 10));
    }

    @Test
    void pausedManualOrbMustSurviveUntilConfirmation() {
        Requests ids = new Requests();
        Request prior = new Request(1, START, GATHER, MANUAL, 30, 0, FIELD, 60);
        Request check = new Request(1, CHECK, GATHER, MANUAL | RESUME, 31, 0, FIELD, 60);
        Request start = new Request(1, START, GATHER, MANUAL | RESUME, 32, 0, FIELD, 60);
        Object original = new Object(), other = new Object();
        Object player = new Object(), map = new Object();
        Lease before = new Lease(100, 100, 60), next = new Lease(150, 150, 60);
        before.check(110, 110, 0, 4_000);
        assertTrue(check.valid());
        assertEquals(INVALID, ids.checkResume(check, player, map, original, next, 150));
        ids.rememberReleased(player, map, original, prior, before);
        assertEquals(ORB_ENDED, ids.checkResume(check, player, map, null, next, 150));
        assertEquals(ORB_ENDED, ids.checkResume(check, player, map, other, next, 150));
        assertEquals(INVALID, new Requests().checkResume(check, player, map, original, next, 150));
        assertEquals(OK, ids.checkResume(check, player, map, original, next, 150));
        assertEquals(4_000, next.end());
        assertEquals(CONFIRM, association(true, false, false));
        ids.offer(original, 10);
        assertEquals(OK, ids.checkResume(start, player, map, original, next, 151));
        assertEquals(OK, association(true, true, ids.confirmed(original, 11)));
        assertEquals(ORB_ENDED, ids.checkResume(start, player, map, other, next, 152));
        assertFalse(ids.confirmed(original, 12));
        assertEquals(ORB_ENDED, ids.checkResume(start, player, map, null, next, 153));
        assertEquals(EXPIRED, ids.checkResume(start, player, map, original, next, 4_000));
        assertEquals(OK, ids.checkResume(request(START, 35, 0), player, map, null, next, 4_000));
        ids.committed();
        assertEquals(INVALID, ids.checkResume(check, player, map, original, next, 4_000));
    }

    @Test
    void pausedLeaseCannotBeExtendedOrTransferred() {
        Object player = new Object(), map = new Object();
        for (int mode : new int[]{FIXED, PATROL, GATHER}) {
            Requests ids = new Requests();
            Request before = new Request(1, START, mode, 0, 2, 0, FIELD, 120);
            Request check = new Request(1, CHECK, mode, RESUME, 3, 0, FIELD, 120);
            Request start = new Request(1, START, mode, RESUME, 4, 0, FIELD, 0);
            Lease first = new Lease(1_000, 1_000, 120);
            assertEquals(OK, first.check(1_100, 1_100, 20, 0));
            ids.rememberReleased(player, map, null, before, first);
            Lease next = new Lease(61_000, 61_000, 0);
            assertEquals(INVALID, ids.checkResume(check, new Object(), map, null, next, 61_000));
            assertEquals(INVALID, ids.checkResume(check, player, new Object(), null, next, 61_000));
            Request changed = new Request(1, START, mode == PATROL ? FIXED : PATROL, RESUME, 5, 0, FIELD, 0);
            assertEquals(INVALID, ids.checkResume(changed, player, map, null, next, 61_000));
            assertEquals(OK, ids.checkResume(check, player, map, null, next, 61_000));
            assertEquals(1_201_000, next.end());
            assertEquals(OK, ids.checkResume(start, player, map, null, next, 61_100));
            assertEquals(OK, next.check(61_100, 61_100, 10, 0));
            assertEquals(601_000, next.end());
            ids.rememberReleased(player, map, null, start, next);
            assertEquals(EXPIRED, ids.checkResume(check, player, map, null, next, 601_000));
            if (mode == GATHER) {
                assertEquals(CLOSE_MANUAL, ids.checkResume(start, player, map, new Object(), next, 62_000));
                Request manual = new Request(1, START, mode, RESUME | MANUAL, 6, 0, FIELD, 0);
                assertEquals(INVALID, ids.checkResume(manual, player, map, new Object(), next, 62_000));
            }
            Lease fresh = new Lease(700_000, 700_000, 120);
            assertEquals(OK, ids.checkResume(before, player, map, null, fresh, 700_000));
            assertEquals(7_900_000, fresh.end());
        }
    }

    @Test
    void expiryAndLeaseAreIndependent() {
        Lease l = new Lease(10_000, 0, 120);
        assertEquals(7_210_000, l.end());
        assertEquals(OK, l.check(12_000, 2_000, 60, 0));
        assertEquals(3_610_000, l.end());
        l.pulse(2_000);
        assertEquals(OK, l.check(21_999, 11_999, 0, 0));
        assertEquals(3_610_000, l.end());
        assertEquals(TIMEOUT, l.check(22_000, 12_000, 0, 0));
        Lease manual = new Lease(100, 100, 0);
        assertEquals(OK, manual.check(101, 101, 0, 2_600));
        assertEquals(3, seconds(manual.end(), 101));
        assertEquals(OK, manual.check(2_599, 2_599, 0, 0));
        assertEquals(1, seconds(manual.end(), 2_599));
        assertEquals(EXPIRED, manual.check(2_600, 2_600, 0, 60_000));
        assertEquals(0, seconds(new Lease(100, 100, 0).end(), 101));
        assertEquals(EXPIRED, new Lease(0, 0, 30).check(1_800_000, 1, 0, 0));
    }

    @Test
    void policyDefaultsAndHotReload(@TempDir Path root) throws IOException {
        Path file = root.resolve("hunt.properties");
        HuntPolicy.Source source = new HuntPolicy.Source(file, false);
        assertEquals(OK, source.read().authorize(FIXED, 9, 1, FIELD + 1));
        assertEquals(OK, source.read().authorize(PATROL, 9, 1, FIELD));
        assertEquals(OK, source.read().authorize(GATHER, 9, 1, FIELD));
        assertEquals(MAP, source.read().authorize(GATHER, 9, 1, FIELD + 1));
        assertEquals(DISABLED, new HuntPolicy.Source(file, true).read().authorize(PATROL, 9, 1, FIELD));
        Files.writeString(file, "patrol=false\ncharacters=9,11\ngatherCharacters=11\nchannels=1,2\nmaxMinutes=8\n");
        HuntPolicy p = source.read();
        assertEquals(8, p.maxMinutes());
        assertEquals(DENIED, p.authorize(FIXED, 10, 1, FIELD));
        assertEquals(MODE, p.authorize(PATROL, 9, 1, FIELD));
        assertEquals(MAP, p.authorize(FIXED, 9, 3, FIELD));
        assertEquals(DENIED, p.authorize(GATHER, 9, 1, FIELD));
        assertEquals(OK, p.authorize(GATHER, 11, 1, FIELD));
        Files.writeString(file, "enabled=false\n");
        assertEquals(DISABLED, source.read().authorize(GATHER, 11, 1, FIELD));
        for (String bad : new String[]{"", "gather=maybe", "maps=1,", "characters=-1", "maxMinutes=1441",
                "enabeld=true", "characters=", "gatherMaps=*,1"}) {
            Files.writeString(file, bad);
            assertEquals(DISABLED, source.read().authorize(FIXED, 9, 1, FIELD));
        }
        Files.delete(file);
        assertEquals(DISABLED, source.read().authorize(FIXED, 9, 1, FIELD));
        assertEquals(OK, HuntPolicy.parse(new Properties()).authorize(FIXED, 9, 1, FIELD));
    }

    @Test
    void wireOrderAndSourceFlags() {
        assertEquals(0x37AC, RecvOpcode.HUNT_ASSIST.getValue());
        assertEquals(0x37AC, SendOpcode.HUNT_ASSIST.getValue());
        MobVacSession orb = MobVacSession.builder().anchorX(-33).anchorY(49).gatherRadius(80).build();
        byte[] packet = HuntPackets.state(request(START, 100, 0), START, OK, 300, 45, 180, orb, MANUAL).getBytes();
        assertEquals(34, packet.length);
        ByteBuffer in = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x37AC, in.getShort());
        assertEquals(VERSION, in.get());
        assertEquals(START, in.get());
        assertEquals(GATHER, in.get());
        assertEquals(OK, in.get());
        for (int value : new int[]{100, 300, 45, FIELD, 180}) assertEquals(value, in.getInt());
        for (int value : new int[]{-33, 49, 80, MANUAL}) assertEquals(value, in.getShort());
        assertFalse(in.hasRemaining());
    }

    public static void main(String[] args) throws IOException {
        HuntRulesTest tests = new HuntRulesTest();
        tests.validateAndMatchOnlyCurrentRequest();
        tests.staleOwnerCallbackCannotCloseNewConnection();
        tests.cancellationAndReplay();
        tests.mutuallyExclusiveAndExplicitAssociation();
        tests.pausedManualOrbMustSurviveUntilConfirmation();
        tests.pausedLeaseCannotBeExtendedOrTransferred();
        tests.expiryAndLeaseAreIndependent();
        tests.policyDefaultsAndHotReload(Files.createTempDirectory("hunt-rules-"));
        tests.wireOrderAndSourceFlags();
    }
}
