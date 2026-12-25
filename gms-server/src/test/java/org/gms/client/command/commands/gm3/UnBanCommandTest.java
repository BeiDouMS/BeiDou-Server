package org.gms.client.command.commands.gm3;

import org.gms.dao.JdbcStatements;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 仅使用 JDBC 替身，不读取账号或执行真实解封。 */
class UnBanCommandTest {
    private final Connection con = mock(Connection.class);
    private final PreparedStatement lookup = mock(PreparedStatement.class);
    private final PreparedStatement account = mock(PreparedStatement.class);
    private final PreparedStatement ip = mock(PreparedStatement.class);
    private final PreparedStatement mac = mock(PreparedStatement.class);
    private final ResultSet row = mock(ResultSet.class);

    @BeforeEach void prepare() throws SQLException {
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(JdbcStatements.sql(UnBanCommand.class, "lockAccount"))).thenReturn(lookup);
        when(con.prepareStatement("UPDATE accounts SET banned = 0 WHERE id = ?")).thenReturn(account);
        when(con.prepareStatement("DELETE FROM ipbans WHERE aid = ?")).thenReturn(ip);
        when(con.prepareStatement("DELETE FROM macbans WHERE aid = ?")).thenReturn(mac);
        when(lookup.executeQuery()).thenReturn(row);
        when(row.next()).thenReturn(true);
        when(row.getInt("id")).thenReturn(57);
    }

    @Test void onlyTheBoundCharacterOwnerIsUpdatedInOneTransaction() throws Exception {
        UnBanCommand.clearBan(con, "demo'name");
        var order = inOrder(con, lookup, account, ip, mac);
        order.verify(con).setAutoCommit(false);
        order.verify(lookup).setString(1, "demo'name");
        order.verify(lookup).executeQuery();
        for (var statement : new PreparedStatement[]{account, ip, mac}) {
            order.verify(statement).setInt(1, 57);
            order.verify(statement).executeUpdate();
        }
        order.verify(con).commit();
        order.verify(con).setAutoCommit(true);
        verify(con, never()).rollback();
    }

    @Test void missingCharacterHasNoMutation() throws Exception {
        when(row.next()).thenReturn(false);
        assertThrows(SQLException.class, () -> UnBanCommand.clearBan(con, "missing"));
        verifyNoInteractions(account, ip, mac);
        verify(con).rollback();
        verify(con, never()).commit();
    }

    @Test void lastWriteFailureRollsBackTheEarlierTwo() throws Exception {
        when(mac.executeUpdate()).thenThrow(new SQLException());
        assertThrows(SQLException.class, () -> UnBanCommand.clearBan(con, "demo"));
        verify(account).executeUpdate();
        verify(ip).executeUpdate();
        verify(con).rollback();
        verify(con, never()).commit();
    }
}
