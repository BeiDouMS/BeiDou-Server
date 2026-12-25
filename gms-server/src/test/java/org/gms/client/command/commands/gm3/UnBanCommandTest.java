package org.gms.client.command.commands.gm3;

import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.UnBanMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 仅使用 Mapper 与连接替身，不读取账号或执行真实解封。 */
class UnBanCommandTest {
    private final Connection con = mock(Connection.class);
    private final UnBanMapper mapper = mock(UnBanMapper.class);

    @BeforeEach void prepare() throws SQLException {
        when(con.getAutoCommit()).thenReturn(true);
        when(mapper.lockAccount("demo'name")).thenReturn(57);
    }

    private void execute(String name) throws SQLException {
        try (var borrowed = mockStatic(BorrowedMapper.class, call -> {
            assertEquals("call", call.getMethod().getName());
            assertSame(con, call.getArgument(0));
            assertSame(UnBanMapper.class, call.getArgument(1));
            Function<UnBanMapper, ?> operation = call.getArgument(2);
            return operation.apply(mapper);
        })) {
            UnBanCommand.clearBan(con, name);
        }
    }

    @Test void onlyTheBoundCharacterOwnerIsUpdatedInOneTransaction() throws Exception {
        execute("demo'name");
        var order = inOrder(con, mapper);
        order.verify(con).setAutoCommit(false);
        order.verify(mapper).lockAccount("demo'name");
        order.verify(mapper).clearBan(57);
        order.verify(mapper).clearIp(57);
        order.verify(mapper).clearMac(57);
        order.verify(con).commit();
        order.verify(con).setAutoCommit(true);
        verify(con, never()).rollback();
    }

    @Test void missingCharacterHasNoMutation() throws Exception {
        assertThrows(SQLException.class, () -> execute("missing"));
        verify(mapper).lockAccount("missing");
        verifyNoMoreInteractions(mapper);
        verify(con).rollback();
        verify(con, never()).commit();
    }

    @Test void lastWriteFailureRollsBackTheEarlierTwo() throws Exception {
        when(mapper.clearMac(57)).thenThrow(new IllegalStateException("write"));
        assertThrows(IllegalStateException.class, () -> execute("demo'name"));
        verify(mapper).clearBan(57);
        verify(mapper).clearIp(57);
        verify(con).rollback();
        verify(con, never()).commit();
    }

    @Test void doesNotTakeOverAnExistingTransaction() throws Exception {
        when(con.getAutoCommit()).thenReturn(false);
        assertThrows(SQLException.class, () -> execute("demo'name"));
        verifyNoInteractions(mapper);
        verify(con, never()).commit();
        verify(con, never()).rollback();
    }
}
