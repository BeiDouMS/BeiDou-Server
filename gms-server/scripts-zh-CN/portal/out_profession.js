function enter(pi) {
    var chr=pi.getPlayer();
    if (chr.getMapId()!==910001000 || !chr.isAlive() || chr.getEventInstance()!=null) return false;
    pi.playPortalSound();
    pi.warp(chr.getArtisan().streetReturn(),0);
    return true;
}
