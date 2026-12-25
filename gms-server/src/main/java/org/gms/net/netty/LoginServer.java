package org.gms.net.netty;

import io.netty.channel.ChannelHandler;

public class LoginServer extends AbstractServer {
    public static final int WORLD_ID = -1;
    public static final int CHANNEL_ID = -1;

    public LoginServer(int port) {
        super(port, true);
    }

    @Override
    ChannelHandler initializer() {
        return new LoginServerInitializer();
    }
}
