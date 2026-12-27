var offered = 0;
function start() {
    if (!Java.type('org.gms.server.events.park.ParkCourse').isField(cm.getMapId())) { cm.dispose(); return; }
    offered = cm.getMapId();
    cm.sendYesNo("Return to the Monster Park lobby? This will end any active run for your whole party.");
}
function action(mode, type, selection) {
    var p = cm.getPlayer(), field = offered;
    offered = 0;
    cm.dispose();
    if (mode === 1 && type === 1 && field && p.getMapId() === field &&
        !Java.type('org.gms.server.events.park.MonsterPark').exit(p))
        p.dropMessage(5, "Unable to leave right now. Please try again.");
}
