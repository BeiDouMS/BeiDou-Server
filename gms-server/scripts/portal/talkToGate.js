function enter(pi) {
    var source = pi.getMapId();
    var door = pi.getPortal();
    if ((source !== 241020110) || !door || !door.getPortalStatus()
            || String(door.getName()) !== "goMaple" || !pi.getMap().containsNPC(2230212)) return false;
    pi.openNpc(2230212);
    return true;
}
