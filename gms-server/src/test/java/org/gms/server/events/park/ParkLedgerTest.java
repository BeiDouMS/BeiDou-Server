package org.gms.server.events.park;

import org.gms.server.events.park.ParkLedger.Member;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.gms.server.events.park.ParkCourse.SECOND;
import static org.gms.server.events.park.ParkCourse.box;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** JDBC contract only. Never connects to a game database. */
class ParkLedgerTest {
    private final Connection con = mock(Connection.class);
    private final PreparedStatement account = mock(PreparedStatement.class), character = mock(PreparedStatement.class);
    private final PreparedStatement runs = mock(PreparedStatement.class), awards = mock(PreparedStatement.class);
    private final PreparedStatement counts = mock(PreparedStatement.class), pending = mock(PreparedStatement.class);
    private final PreparedStatement claim = mock(PreparedStatement.class);
    private final UUID run = UUID.randomUUID();
    private final LocalDate sunday = LocalDate.of(2026,12,27);
    private final Member one = new Member(3,11,210,0), two = new Member(5,12,310,0);
    private final List<Member> team = List.of(two, one);
    private final DataSource db = mock(DataSource.class);
    private final ParkLedger ledger = new ParkLedger(db);

    @BeforeEach void prepare() throws Exception {
        when(db.getConnection()).thenReturn(con);
        when(con.prepareStatement(startsWith("SELECT id FROM accounts"))).thenReturn(account);
        when(con.prepareStatement(startsWith("SELECT accountid FROM characters"))).thenReturn(character);
        when(con.prepareStatement(startsWith("SELECT COUNT"))).thenReturn(counts);
        when(con.prepareStatement(startsWith("SELECT run_id,clear_day"))).thenReturn(pending);
        when(con.prepareStatement(startsWith("INSERT INTO monster_park_run"))).thenReturn(runs);
        when(con.prepareStatement(startsWith("INSERT INTO monster_park_reward"))).thenReturn(awards);
        when(con.prepareStatement(startsWith("UPDATE monster_park_reward"))).thenReturn(claim);
        when(account.executeQuery()).thenAnswer(i -> row(3)).thenAnswer(i -> row(5));
        when(character.executeQuery()).thenAnswer(i -> row(3)).thenAnswer(i -> row(5));
        when(counts.executeQuery()).thenAnswer(i -> row(9));
        when(pending.executeQuery()).thenAnswer(i -> mock(ResultSet.class));
        when(runs.executeUpdate()).thenReturn(1);
        when(awards.executeUpdate()).thenReturn(1);
    }

    private ResultSet row(int value) throws SQLException {
        var rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true);
        when(rs.getInt(1)).thenReturn(value);
        when(rs.getInt(2)).thenReturn(value);
        return rs;
    }

    @Test void tenthClearRegistersOneReceiptPerPlayerInAccountOrder() throws Exception {
        assertTrue(ledger.record(run, SECOND, sunday, team, () -> true));
        var sequence = inOrder(con, account, character, runs, awards);
        sequence.verify(con).setAutoCommit(false);
        sequence.verify(account).setInt(1,3);
        sequence.verify(character).setInt(1,11);
        sequence.verify(account).setInt(1,5);
        sequence.verify(character).setInt(1,12);
        sequence.verify(runs).setString(1,run.toString());
        sequence.verify(runs).executeUpdate();
        for (var player : List.of(one,two)) {
            sequence.verify(awards).setInt(2,player.account());
            sequence.verify(awards).setInt(3,player.player());
            sequence.verify(awards).setDate(4,Date.valueOf(sunday));
            sequence.verify(awards).setInt(5,10);
            sequence.verify(awards).setInt(8,2434745);
            sequence.verify(awards).setInt(9,2);
            sequence.verify(awards).executeUpdate();
        }
        sequence.verify(con).commit();
        verify(con,never()).rollback();
    }

    @Test void anotherCharacterOnAccountSharesDailyCounterAndQuotaRollsBackWholeParty() throws Exception {
        when(counts.executeQuery()).thenAnswer(i -> row(1)).thenAnswer(i -> row(10));
        assertFalse(ledger.record(run, SECOND, sunday, team, () -> true));
        verify(awards).executeUpdate();
        verify(counts).setInt(1,two.account());
        verify(counts,times(2)).setDate(2,Date.valueOf(sunday));
        verify(con).rollback();
        verify(con,never()).commit();
        when(counts.executeQuery()).thenAnswer(i -> row(0));
        assertEquals(0,ledger.count(two.account(),sunday.plusDays(1)));
        verify(counts).setDate(2,Date.valueOf(sunday.plusDays(1)));
    }

    @Test void duplicateRunOrPartialWriteCannotCommit() throws Exception {
        when(runs.executeUpdate()).thenThrow(new SQLException("duplicate"));
        assertThrows(SQLException.class, () -> ledger.record(run, SECOND, sunday, team, () -> true));
        verify(con).rollback();
        verify(awards,never()).executeUpdate();
        verify(con,never()).commit();
    }

    @Test void failureOfSecondReceiptRollsBackFirst() throws Exception {
        when(awards.executeUpdate()).thenReturn(1,0);
        assertThrows(SQLException.class, () -> ledger.record(run, SECOND, sunday, team, () -> true));
        verify(con).rollback();
        verify(con,never()).commit();
    }

    @Test void changedPartyAfterLockOrLostSessionAtCommitNeverConsumesQuota() throws Exception {
        var calls = new AtomicInteger();
        assertFalse(ledger.record(run, SECOND, sunday, team, () -> calls.incrementAndGet() < 3));
        verify(awards,times(2)).executeUpdate();
        verify(con).rollback();
        verify(con,never()).commit();
    }

    @Test void duplicateOwnersWrongCharacterAndWrongWaveDoNotGetTickets() throws Exception {
        assertFalse(ledger.record(run,SECOND,sunday,List.of(one,new Member(3,12,300,0)),()->true));
        assertFalse(ledger.record(run,SECOND,sunday,List.of(one,new Member(5,11,300,0)),()->true));
        assertFalse(ledger.record(run,ParkCourse.FIRST,sunday,team,()->true));
        assertFalse(ledger.record(run,SECOND,sunday,team,()->false));
        assertFalse(ledger.record(run,SECOND,sunday,List.of(new Member(3,11,280,0)),()->true));
        verifyNoInteractions(db);
        when(character.executeQuery()).thenAnswer(i -> row(1234));
        assertFalse(ledger.record(run,SECOND,sunday,team,()->true));
        verify(con).rollback();
        verify(con,never()).commit();
    }

    @Test void noFallbackOnReadFailureAndNoSecondRedemption() throws Exception {
        when(counts.executeQuery()).thenThrow(new SQLException());
        assertThrows(SQLException.class, () -> ledger.count(5,sunday));
        var ticket = new ParkLedger.Ticket(run,sunday,one,box(sunday),2);
        when(claim.executeUpdate()).thenReturn(1,0);
        ParkLedger.redeem(con,ticket);
        verify(claim).setString(1,run.toString());
        verify(claim).setInt(2,one.account());
        verify(claim).setInt(3,one.player());
        assertThrows(SQLException.class, () -> ParkLedger.redeem(con,ticket));
        when(con.getAutoCommit()).thenReturn(true);
        assertThrows(SQLException.class, () -> ParkLedger.redeem(con,ticket));
        verify(con,never()).commit();
    }
}
