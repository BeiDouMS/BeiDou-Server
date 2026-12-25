package org.gms.net.netty;

import io.netty.channel.ChannelHandler;

import java.util.concurrent.TimeUnit;

public class LoginServer extends AbstractServer {
    public static final int WORLD_ID = -1;
    public static final int CHANNEL_ID = -1;
    private final ChannelSessions sessions = new ChannelSessions();

    public LoginServer(int port) {
        super(port, true);
    }

    @Override
    ChannelHandler initializer() {
        return new LoginServerInitializer(sessions);
    }

    public void closeSessionsAndAwait() {
        sessions.closeAndAwait(60, TimeUnit.SECONDS);
    }
}
