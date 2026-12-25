package org.gms.net.netty;

import io.netty.channel.ChannelHandler;

public class ChannelServer extends AbstractServer {
    private final int world;
    private final int channel;

    public ChannelServer(int port, int world, int channel) {
        super(port, false);
        this.world = world;
        this.channel = channel;
    }

    @Override
    ChannelHandler initializer() {
        return new ChannelServerInitializer(world, channel);
    }
}
