package org.gms.net.netty;

import org.gms.client.Client;
import org.gms.net.PacketProcessor;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.util.I18nUtil;
import org.gms.util.RateLimitUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LoginServerInitializer extends ServerChannelInitializer {
    private static final Logger log = LoggerFactory.getLogger(LoginServerInitializer.class);

    private final ChannelSessions sessions;

    public LoginServerInitializer() {
        this(new ChannelSessions());
    }

    LoginServerInitializer(ChannelSessions sessions) {
        this.sessions = sessions;
    }

    @Override ChannelSessions sessions() {
        return sessions;
    }

    @Override
    Client admit(String remoteAddress) {
        log.info(I18nUtil.getLogMessage("LoginServerInitializer.initChannel.info1"), remoteAddress);

        PacketProcessor packetProcessor = PacketProcessor.getLoginServerProcessor();
        final long clientSessionId = sessionId.getAndIncrement();
        if (!RateLimitUtil.getInstance().check(remoteAddress)) {
            log.warn(I18nUtil.getLogMessage("LoginServerInitializer.initChannel.warn1"), remoteAddress);
            return null;
        }
        final Client client = Client.createLoginClient(clientSessionId, remoteAddress, packetProcessor, LoginServer.WORLD_ID, LoginServer.CHANNEL_ID);

        if (!SessionCoordinator.getInstance().canStartLoginSession(client)) {
            return null;
        }

        return client;
    }
}
