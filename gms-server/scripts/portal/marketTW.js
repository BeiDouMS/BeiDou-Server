function enter(pi) {
    if (pi.getMapId() !== 741000000 || !pi.getPlayer().crossNightMarket(pi.getPortal())) return false;
    pi.playPortalSound();
    return true;
}
