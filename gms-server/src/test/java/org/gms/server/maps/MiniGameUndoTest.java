package org.gms.server.maps;

import org.gms.net.packet.Packet;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class MiniGameUndoTest {
    @Test
    void singleAndDoubleRollbackRestoreApplicantsTurn() {
        var r = new MiniGameRoundTest.Room(0);
        r.start();
        r.game.setPiece(0, 0, 1, r.visitor);
        r.game.requestUndo(r.visitor);
        assertArrayEquals(new byte[]{0x36}, r.last());
        r.game.answerUndo(r.visitor, 1);
        assertArrayEquals(new byte[]{0x36}, r.last());
        r.game.answerUndo(r.owner, 1);
        assertArrayEquals(new byte[]{0x37, 1, 1, 1}, r.last());
        r.game.setPiece(0, 0, 1, r.visitor);
        r.game.setPiece(1, 1, 2, r.owner);
        r.game.requestUndo(r.visitor);
        r.game.answerUndo(r.owner, 1);
        assertArrayEquals(new byte[]{0x37, 1, 2, 1}, r.last());
        r.game.setPiece(0, 0, 1, r.visitor);
        assertEquals(0x40, r.last()[0]);
    }

    @Test
    void skipsNeverCountAsMovesAndLateAnswersDoNothing() {
        var r = new MiniGameRoundTest.Room(0);
        r.start();
        r.game.skipTurn(r.visitor);
        r.game.setPiece(1, 0, 2, r.owner);
        r.game.requestUndo(r.owner);
        r.game.skipTurn(r.visitor);
        int count = r.sent.size();
        r.game.answerUndo(r.visitor, 1);
        assertEquals(count, r.sent.size());
        r.game.requestUndo(r.owner);
        r.game.answerUndo(r.visitor, 1);
        assertArrayEquals(new byte[]{0x37, 1, 1, 0}, r.last());
    }

    @Test
    void deniedAndEmptyHistorySendFailureOnlyToRequester() {
        var r = new MiniGameRoundTest.Room(0);
        r.start();
        clearInvocations(r.owner);
        int count = r.sent.size();
        r.game.requestUndo(r.owner);
        assertEquals(count, r.sent.size());
        r.game.setPiece(5, 5, 1, r.visitor);
        r.game.setPiece(6, 6, 2, r.owner);
        r.game.requestUndo(r.owner);
        r.game.answerUndo(r.visitor, 0);
        r.game.answerUndo(r.visitor, 1);
        var rejected = ArgumentCaptor.forClass(Packet.class);
        verify(r.owner, times(2)).sendPacket(rejected.capture());
        for (Packet response : rejected.getAllValues()) {
            assertEquals(4, response.getBytes().length);
            assertEquals(0x37, response.getBytes()[2]);
            assertEquals(0, response.getBytes()[3]);
        }
        r.game.setPiece(6, 6, 1, r.visitor);
        assertEquals(0x40, r.last()[0]);
    }
}
