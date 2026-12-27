function enter(pi) {
    var p = pi.getPlayer(), gate = pi.getPortal();
    if (p.getMapId() !== 951000000 || gate.getName() != "in01" ||
        gate.getScriptName() != "mPark_in01" || !gate.getPortalStatus()) return false;
    if (p.getLevel() < 100) {
        pi.playerMessage(5, "达到 100 级后再来咨询怪物公园。");
        return false;
    }
    pi.openNpc(9071004);
    return true;
}
