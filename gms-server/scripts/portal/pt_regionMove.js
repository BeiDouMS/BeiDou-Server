function enter(pi) {
    var source = pi.getMapId();
    var door = pi.getPortal();
    if ((source !== 741000000 && source !== 410007520) || !door || !door.getPortalStatus()
            || String(door.getName()) !== "pt_regionMove" || !pi.getMap().containsNPC(9010113)) return false;
    pi.openNpc(9010113);
    return true;
}
