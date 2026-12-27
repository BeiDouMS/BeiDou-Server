function enter(pi) {
    var source = pi.getMapId();
    var door = pi.getPortal();
    if ((source !== 741020100) || !door || !door.getPortalStatus()
            || String(door.getName()) !== "TWtown_boss" || !pi.getMap().containsNPC(9330028)) return false;
    pi.openNpc(9330028);
    return true;
}
