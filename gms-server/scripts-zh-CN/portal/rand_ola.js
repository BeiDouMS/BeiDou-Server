function enter(pi) {
    return Java.type('org.gms.server.events.gm.ChannelEvents').olaPortal(pi.getClient(), pi.getPortal());
}
