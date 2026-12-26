package org.gms.net.encryption;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import org.gms.constants.net.ServerConstants;
import org.gms.net.encryption.protocol.ProtocolFactory;
import org.gms.net.netty.ChannelOutbox;
import org.gms.net.packet.Packet;

public class PacketEncoder extends MessageToByteEncoder<Object> {
    private final ProtocolFactory protocolFactory;

    public PacketEncoder(ProtocolFactory protocolFactory) {
        this.protocolFactory = protocolFactory;
    }

    @Override
    public boolean acceptOutboundMessage(Object message) {
        return message instanceof Packet || message instanceof ChannelOutbox.Batch;
    }

    @Override
    protected ByteBuf allocateBuffer(ChannelHandlerContext ctx, Object msg, boolean direct) throws Exception {
        if (msg instanceof ChannelOutbox.Batch batch) {
            return direct ? ctx.alloc().ioBuffer(batch.bytes()) : ctx.alloc().heapBuffer(batch.bytes());
        }
        return super.allocateBuffer(ctx, msg, direct);
    }

    @Override
    protected void encode(ChannelHandlerContext ctx, Object in, ByteBuf out) {
        var protocol = protocolFactory.getProtocol(ServerConstants.VERSION);
        if (in instanceof ChannelOutbox.Batch batch) {
            // 每一帧都经过完整编码，握手、密钥状态和原协议包边界不变。
            for (int i = 0; i < batch.count(); i++) protocol.encode(ctx, batch.packet(i), out);
        } else {
            protocol.encode(ctx, (Packet) in, out);
        }
    }
}
