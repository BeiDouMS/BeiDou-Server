package org.gms.service;

import org.gms.constants.id.ItemId;
import org.gms.dao.mapper.SlotPurchaseMapper.Card;
import org.gms.dao.mapper.SlotPurchaseMapper.Charge;
import org.gms.dao.mapper.SlotPurchaseMapper.Increase;
import org.gms.dao.mapper.SlotPurchaseMapper.Owner;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import static org.gms.service.SlotPurchaseStore.*;
import static org.gms.service.SlotPurchaseStore.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SlotPurchaseStoreTest {
    private static final Owner OWNER = new Owner(17, 33, 2, 5);
    private static final Increase SLOT = new Increase(CHARACTER, 5, 1, 127);

    @Test
    void invalidChargesCapacitiesAndCardsNeverReachMapper() {
        var con = mock(Connection.class);
        for (Charge charge : List.of(new Charge(4, 3999, 4000), new Charge(3, 200, 1),
                new Charge(0, 1000, 1), new Charge(1, 2, 0), new Charge(2, 5, -1))) {
            assertThrows(SQLException.class, () -> pay(con, OWNER, charge, List.of(SLOT)));
        }
        var charge = new Charge(1, 4000, 4000);
        for (Increase change : List.of(new Increase(0, 5, 2, 127), new Increase(1, 94, 4, 96),
                new Increase(2, 4, Integer.MAX_VALUE, 96), new Increase(3, 1, 1, 96),
                new Increase(4, 1, -4, 96), new Increase(5, 47, 4, 48), new Increase(6, 24, 4, 96))) {
            assertThrows(SQLException.class, () -> pay(con, OWNER, charge, List.of(change)));
        }
        var same = new Increase(1, 24, 4, 96);
        assertThrows(SQLException.class, () -> pay(con, OWNER, charge, List.of(same, same)));
        assertThrows(SQLException.class, () -> useCard(con, OWNER, new Card(1, EXTRA_SLOT, 1, 1), 0, false));
        assertThrows(SQLException.class, () -> useCard(con, OWNER, new Card(1, ItemId.MAPLE_LIFE_B, 1, -1), 0, false));
        assertThrows(SQLException.class, () -> useCard(con, OWNER, new Card(1, LIFE_A, 1, -1), 33, true));
        assertThrows(SQLException.class, () -> useCard(con, OWNER, new Card(1, 5439999, 1, -1), 42, false));
        verifyNoInteractions(con);
    }

    @Test
    void writingFailureRollsBackWithoutCommittingOrReplaying() throws Exception {
        var con = mock(Connection.class);
        when(con.getAutoCommit()).thenReturn(true);
        assertEquals(REJECTED, transact(() -> con, current -> {
            assertSame(con, current);
            throw new SQLException();
        }));
        var sequence = inOrder(con);
        sequence.verify(con).setAutoCommit(false);
        sequence.verify(con).rollback();
        sequence.verify(con).setAutoCommit(true);
        sequence.verify(con).close();
        verify(con, never()).commit();
    }

    @Test
    void lostCommitReplyCannotBeReportedAsRollback() throws Exception {
        var con = mock(Connection.class);
        when(con.getAutoCommit()).thenReturn(true);
        doThrow(new SQLException()).when(con).commit();
        assertEquals(UNKNOWN, transact(() -> con, current -> {}));
        verify(con).commit();
        verify(con).rollback();
        verify(con).close();
    }

    @Test
    void closeFailureAfterSuccessfulCommitKeepsPublishedOutcome() throws Exception {
        var con = mock(Connection.class);
        when(con.getAutoCommit()).thenReturn(true);
        doThrow(new SQLException()).when(con).close();
        assertEquals(APPLIED, transact(() -> con, current -> {}));
        verify(con).commit();
        verify(con, never()).rollback();
    }
}
