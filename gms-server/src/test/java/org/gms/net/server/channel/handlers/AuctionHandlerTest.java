package org.gms.net.server.channel.handlers;

import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.service.AuctionService;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

class AuctionHandlerTest {
    @Test
    void replayWrongCharacterAndClosedSessionsAreRejected() {
        var session = new AuctionHandler.Session();
        assertFalse(session.reserve(5, 1));
        session.character = 5;
        assertTrue(session.reserve(5, 1));
        assertFalse(session.reserve(5, 1));
        assertFalse(session.reserve(5, 0));
        assertFalse(session.reserve(6, 2));
        assertTrue(session.reserve(5, 2));
        session.character = 0;
        assertFalse(session.reserve(5, 3));
        session.character = 5;
        assertFalse(session.reserve(5, 2));
        assertTrue(session.reserve(5, 3));
    }

    @Test
    void auctionDetailMatchesClientShortAndLongLayout() {
        var row = new AuctionService.AuctionItem();
        row.setInventoryType(1);
        row.setItemId(1302248);
        row.setQuantity(1);
        var equip = new AuctionService.EquipSnapshot();
        row.setEquipSnapshot(equip);
        equip.flag = (short) 0xa000;
        row.setFlag(equip.flag);
        equip.potential1 = 40203;
        equip.bonusPotential3 = 61234;
        equip.anvilItemId = 1302001;
        equip.limitBreak = 8_000_000_000L;
        var out = OutPacket.create(SendOpcode.AUCTION_MESSAGE);
        AuctionHandler.writeDetail(out, row);
        ByteBuffer data = ByteBuffer.wrap(out.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(139, data.remaining());
        assertEquals(-1, data.getLong(4));
        assertEquals(0xa000, Short.toUnsignedInt(data.getShort(2)));
        assertEquals(1, data.get(12));
        assertEquals(40203, Short.toUnsignedInt(data.getShort(57)));
        assertEquals(61234, Short.toUnsignedInt(data.getShort(67)));
        assertEquals(1302001, data.getInt(107));
        assertEquals(8_000_000_000L, data.getLong(123));
    }
}
