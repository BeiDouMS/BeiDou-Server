package org.gms.net.server.channel.handlers;

import io.netty.buffer.Unpooled;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.service.VCoreRune;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

class VCoreRuneHandlerTest {
    @Test
    void fifteenByteRequestDecodesLittleEndianAndReleasesClientOnAllPaths() {
        var client = mock(Client.class);
        var chr = mock(Character.class);
        when(client.getPlayer()).thenReturn(chr);
        when(client.tryacquireClient()).thenReturn(true);
        var input = Unpooled.buffer(16);
        try (var runes = mockStatic(VCoreRune.class)) {
            var handler = new VCoreRuneHandler();
            input.writeByte(2).writeIntLE(100000001).writeIntLE(450).writeIntLE(782).writeByte(3).writeByte(2);
            handler.handlePacket(new ByteBufInPacket(input), client);
            runes.verify(() -> VCoreRune.handle(chr, new VCoreRune.Request(2, 100000001, 450, 782, 3, 2)));
            for (int n : new int[]{0, 14, 16}) {
                input.clear().writeZero(n);
                handler.handlePacket(new ByteBufInPacket(input), client);
            }
            runes.verify(() -> VCoreRune.handle(chr, null), times(3));
            verify(client, times(4)).releaseClient();
        } finally {
            input.release();
        }
    }
}
