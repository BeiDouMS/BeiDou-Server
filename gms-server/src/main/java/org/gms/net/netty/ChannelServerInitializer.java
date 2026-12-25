package org.gms.net.netty;

import org.gms.client.Client;
import org.gms.net.PacketProcessor;
import org.gms.net.server.Server;
import org.gms.util.I18nUtil;
import org.gms.util.RateLimitUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ChannelServerInitializer extends ServerChannelInitializer {
    private static final Logger log = LoggerFactory.getLogger(ChannelServerInitializer.class);

    private final int world;
    private final int channel;

    private final ChannelSessions sessions;

    public ChannelServerInitializer(int world, int channel) {
        this(world, channel, new ChannelSessions());
    }

    ChannelServerInitializer(int world, int channel, ChannelSessions sessions) {
        this.world = world;
        this.channel = channel;
        this.sessions = sessions;
    }

    @Override ChannelSessions sessions() {
        return sessions;
    }

    @Override
    Client admit(String remoteAddress) {
        log.info(I18nUtil.getLogMessage("ChannelServerInitializer.initChannel.info1"), remoteAddress, world, channel);

        PacketProcessor packetProcessor = PacketProcessor.getChannelServerProcessor(world, channel);
        final long clientSessionId = sessionId.getAndIncrement();
        if (!RateLimitUtil.getInstance().check(remoteAddress)) {
            log.warn(I18nUtil.getLogMessage("LoginServerInitializer.initChannel.warn1"), remoteAddress);
            return null;
        }
        final Client client = Client.createChannelClient(clientSessionId, remoteAddress, packetProcessor, world, channel);

        if (Server.getInstance().getChannel(world, channel) == null) {
            return null;
        }

        return client;
    }
}
