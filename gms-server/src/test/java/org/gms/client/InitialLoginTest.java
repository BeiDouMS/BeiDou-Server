package org.gms.client;

import org.apache.ibatis.session.Configuration;
import org.gms.dao.mapper.GameLoginMapper;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InitialLoginTest {
    private static String sql(String id) {
        var configuration = new Configuration();
        configuration.addMapper(GameLoginMapper.class);
        return configuration.getMappedStatement(GameLoginMapper.class.getName() + "." + id)
                .getBoundSql(null).getSql();
    }

    private final Connection con = mock(Connection.class);
    private final InitialLogin proof = new InitialLogin(41, "old-fixture", "profile-version");

    @Test void changedOrMissingAccountNeverClaimsAndOnlyOneRowCounts() throws Exception {
        var ps = mock(PreparedStatement.class);
        when(con.prepareStatement(sql("claim"))).thenReturn(ps);
        when(ps.getUpdateCount()).thenReturn(0, 2, 1);
        assertFalse(proof.claim(con, 42, 10));
        verify(con, never()).prepareStatement(anyString());
        assertFalse(proof.claim(con, 41, 11));
        assertFalse(proof.claim(con, 41, 12));
        assertTrue(proof.claim(con, 41, 13));
        verify(ps, times(3)).setInt(2, 41);
        verify(ps, times(3)).setString(4, "profile-version");
        verify(ps, never()).setString(anyInt(), eq("old-fixture"));
        verify(ps).setTimestamp(1, new Timestamp(13));
        for (String sql : new String[]{sql("claim"), sql("migrate"), sql("acceptTerms")}) {
            assertTrue(sql.contains("WHERE id = ? AND loggedin = 0 AND banned = 0"));
            assertTrue(sql.contains("tempban <= CURRENT_TIMESTAMP"));
            assertTrue(sql.contains("SHA2(CONVERT(password USING utf8mb4), 256) = ?"));
            assertTrue(sql.contains("JSON_ARRAY(name, pin, pic, birthday"));
        }
    }

    @Test void passwordUpgradeRequiresOldVersionThenClaimsWithNewVersion() throws Exception {
        var migrate = mock(PreparedStatement.class);
        var claim = mock(PreparedStatement.class);
        var terms = mock(PreparedStatement.class);
        when(con.prepareStatement(sql("migrate"))).thenReturn(migrate);
        when(con.prepareStatement(sql("claim"))).thenReturn(claim);
        when(con.prepareStatement(sql("acceptTerms"))).thenReturn(terms);
        when(migrate.getUpdateCount()).thenReturn(0, 1);
        assertNull(proof.migrate(con, 41, "upgraded-fixture"));
        var upgraded = proof.migrate(con, 41, "upgraded-fixture");
        assertNotNull(upgraded);
        var oldDigest = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(migrate, times(2)).setString(eq(3), oldDigest.capture());
        when(terms.getUpdateCount()).thenReturn(0, 1);
        assertFalse(upgraded.acceptTerms(con, 41));
        assertTrue(upgraded.acceptTerms(con, 41));
        when(claim.getUpdateCount()).thenReturn(1);
        assertTrue(upgraded.claim(con, 41, 14));
        var newDigest = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(claim).setString(eq(3), newDigest.capture());
        assertNotEquals(oldDigest.getValue(), newDigest.getValue());
        verify(terms, times(2)).setString(2, newDigest.getValue());
        verify(claim).setString(4, "profile-version");
        when(claim.execute()).thenThrow(new SQLException());
        assertThrows(SQLException.class, () -> upgraded.claim(con, 41, 15));
    }

    @Test void staleRecoveryDoesNotConsumeFreshTransferOrOverwriteConcurrentState() throws Exception {
        var ps = mock(PreparedStatement.class);
        when(con.prepareStatement(contains("loggedin = ? AND lastlogin <=> ?"))).thenReturn(ps);
        var observed = new Timestamp(15);
        assertFalse(InitialLogin.releaseStale(con, 41, Client.LOGIN_SERVER_TRANSITION, observed, 20));
        assertFalse(InitialLogin.releaseStale(con, 41, Client.LOGIN_LOGGEDIN, observed, 20));
        verify(con, never()).prepareStatement(anyString());
        when(ps.getUpdateCount()).thenReturn(0, 1);
        assertFalse(InitialLogin.releaseStale(con, 41, Client.LOGIN_SERVER_TRANSITION, observed, 40000));
        assertTrue(InitialLogin.releaseStale(con, 41, Client.LOGIN_LOGGEDIN, observed, 40000));
        verify(ps, times(2)).setTimestamp(4, observed);
        verify(ps).setInt(3, Client.LOGIN_SERVER_TRANSITION);
        verify(ps).setInt(3, Client.LOGIN_LOGGEDIN);
    }

    @Test void competingLoginCannotEvictOrClearAnExistingReservation() {
        var coordinator = SessionCoordinator.getInstance();
        Client first = Client.createLoginClient(1001, "test", null, 0, 0);
        Client second = Client.createLoginClient(1002, "test", null, 0, 0);
        first.setAccID(2000000041);
        second.setAccID(first.getAccID());
        try {
            assertTrue(coordinator.reserveInitialLogin(first));
            assertFalse(coordinator.reserveInitialLogin(second));
            coordinator.releaseOnlineClient(second);
            assertFalse(coordinator.reserveInitialLogin(second));
            coordinator.releaseOnlineClient(first);
            assertTrue(coordinator.reserveInitialLogin(second));
        } finally {
            coordinator.releaseOnlineClient(first);
            coordinator.releaseOnlineClient(second);
        }
    }

    @Test void disconnectKeepsAccountReservedUntilDatabaseLogoutCompletes() {
        var coordinator = SessionCoordinator.getInstance();
        Client old = mock(Client.class);
        Client next = Client.createLoginClient(1102, "test", null, 0, 0);
        next.setAccID(2000000042);
        when(old.getAccID()).thenReturn(next.getAccID());
        when(old.isLoggedIn()).thenReturn(true);
        try {
            assertTrue(coordinator.reserveInitialLogin(old));
            coordinator.closeSession(old, null);
            coordinator.closeSession(old, false);
            assertTrue(coordinator.ownsOnlineClient(old));
            assertFalse(coordinator.reserveInitialLogin(next));
            coordinator.releaseOnlineClient(old);
            assertTrue(coordinator.reserveInitialLogin(next));
            coordinator.releaseOnlineClient(old);
            assertTrue(coordinator.ownsOnlineClient(next));
        } finally {
            coordinator.releaseOnlineClient(old);
            coordinator.releaseOnlineClient(next);
        }
    }
}
