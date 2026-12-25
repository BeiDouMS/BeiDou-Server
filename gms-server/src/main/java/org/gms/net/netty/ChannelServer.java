package org.gms.net.netty;

import io.netty.channel.ChannelHandler;

import java.util.concurrent.TimeUnit;

public class ChannelServer extends AbstractServer {
    private final int world;
    private final int channel;
    private final ChannelSessions sessions = new ChannelSessions();

    public ChannelServer(int port, int world, int channel) {
        super(port, false);
        this.world = world;
        this.channel = channel;
    }

    @Override
    ChannelHandler initializer() {
        return new ChannelServerInitializer(world, channel, sessions);
    }

    public void closeSessionsAndAwait() {
        sessions.closeAndAwait(60, TimeUnit.SECONDS);
    }
}
