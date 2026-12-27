function enter(pi) {
    var p = pi.getPlayer(), gate = pi.getPortal();
    if (p.getMapId() !== 951000000 || gate.getName() != "in02" ||
        gate.getScriptName() != "mPark_in02" || !gate.getPortalStatus()) return false;
    if (p.getLevel() < 100) {
        pi.playerMessage(5, "You can consult the Monster Park guide at level 100.");
        return false;
    }
    pi.openNpc(9071004);
    return true;
}
