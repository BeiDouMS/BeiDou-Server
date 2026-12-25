function enter(pi) {
    var chr=pi.getPlayer();
    if (chr.getMapId()===910001000 && chr.isAlive() && chr.getEventInstance()==null)
        pi.openNpc(9031002,"ArtisanStreet");
    return false;
}
