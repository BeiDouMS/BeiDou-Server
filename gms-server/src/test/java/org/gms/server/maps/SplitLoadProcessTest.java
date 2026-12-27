package org.gms.server.maps;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SplitLoadProcessTest {
    @Test void decoderCountRejectsInvalidOrUnboundedLoops() {
        assertEquals(1, SplitLoadProcess.decoderCount("1"));
        assertEquals(32, SplitLoadProcess.decoderCount("32"));
        for (String value : List.of("0", "-1", "33", "", "4 5", "999999999999999")) {
            assertThrows(IllegalArgumentException.class, () -> SplitLoadProcess.decoderCount(value));
        }
    }

    @Test void remoteForwardsOnlyFixtureListenersAndKeepsLocalClasspathPrivate() {
        var command = SplitLoadProcess.command(45451, 45452, Path.of("local.args"), true,
                List.of("45451", "1000", "true"), "lab-083", "");
        assertEquals("ssh", command.getFirst());
        assertTrue(command.contains("StrictHostKeyChecking=yes"));
        assertTrue(command.contains("ExitOnForwardFailure=yes"));
        assertTrue(command.contains("BatchMode=yes"));
        assertTrue(command.contains("ControlPath=none"));
        assertTrue(command.contains("ControlMaster=no"));
        assertTrue(command.contains("ControlPersist=no"));
        assertEquals(List.of("127.0.0.1:45451:127.0.0.1:45451", "127.0.0.1:45452:127.0.0.1:45452"),
                command.stream().filter(s -> s.startsWith("127.")).toList());
        assertTrue(command.contains("cold083-client.jar"));
        assertTrue(command.contains("-Dmaple.login=true"));
        assertFalse(command.toString().contains("local.args"));
    }

    @Test void stripsDatabaseEnvironmentOnWindowsAndUnix() {
        assertTrue(SplitLoadProcess.databaseVariable("bd_scratch_mysql_password"));
        assertTrue(SplitLoadProcess.databaseVariable("Bd_DataDIR"));
        assertTrue(SplitLoadProcess.databaseVariable("Mysql_pwd"));
        assertFalse(SplitLoadProcess.databaseVariable("JAVA_HOME"));
    }

    @Test void rejectsShellInputAndUnconfiguredLogin() {
        for (var name : List.of("-Fconfig", "host x", "user@host", "a;b", "x$()")) {
            assertThrows(IllegalArgumentException.class, () ->
                    SplitLoadProcess.command(3001, 3002, null, false, List.of(), name, ""));
        }
        assertThrows(IllegalArgumentException.class, () ->
                SplitLoadProcess.command(3001, 3002, null, true, List.of("1 x"), "lab", ""));
        assertThrows(IllegalArgumentException.class, () ->
                SplitLoadProcess.command(3001, 0, null, true, List.of("1"), "lab", ""));
        assertThrows(IllegalArgumentException.class, () ->
                SplitLoadProcess.command(3001, 3002, null, true, List.of("1"), "lab", "local.jar"));
    }
}
