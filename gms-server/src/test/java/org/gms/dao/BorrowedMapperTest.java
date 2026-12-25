package org.gms.dao;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.gms.service.persistence.MapperService;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BorrowedMapperTest {
    interface Write {
        @Update("UPDATE demo SET amount = #{amount} WHERE id = #{id}")
        int change(@Param("id") int id, @Param("amount") int amount);
    }

    static class ScopedService extends MapperService<Write> {
        ScopedService(Connection connection, boolean owned) {
            super(Write.class, connection, owned);
        }
    }

    @Test void springClassProxyDelegatesCleanupToTheConnectionOwner() throws SQLException {
        for (boolean owned : new boolean[] {false, true}) {
            var connection = mock(Connection.class);
            var factory = new ProxyFactory(new ScopedService(connection, owned));
            factory.setProxyTargetClass(true);
            try (var service = (ScopedService) factory.getProxy()) {
                assertSame(connection, service.connection());
            }
            verify(connection, times(owned ? 1 : 0)).close();
            verifyNoMoreInteractions(connection);
        }
    }

    @Test void leavesCommitRollbackAndCloseToOriginalOwner() throws Exception {
        var c = mock(Connection.class);
        var statement = mock(PreparedStatement.class);
        when(c.prepareStatement("UPDATE demo SET amount = ? WHERE id = ?")).thenReturn(statement);
        when(statement.getUpdateCount()).thenReturn(1);
        int rows = BorrowedMapper.call(c, Write.class, m -> m.change(21, 500));
        assertEquals(1, rows);
        verify(statement).setInt(1, 500);
        verify(statement).setInt(2, 21);
        var failure = new SQLException("test", "40001", 1213);
        when(statement.execute()).thenThrow(failure);
        assertSame(failure, assertThrows(SQLException.class, () ->
                BorrowedMapper.call(c, Write.class, m -> m.change(21, 500))));
        verify(statement, times(2)).close();
        verify(c, never()).commit();
        verify(c, never()).rollback();
        verify(c, never()).close();
        verify(c, never()).setAutoCommit(anyBoolean());
    }
}
