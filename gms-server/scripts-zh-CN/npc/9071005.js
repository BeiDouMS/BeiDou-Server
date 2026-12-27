var offered = 0;
function start() {
    if (!Java.type('org.gms.server.events.park.ParkCourse').isField(cm.getMapId())) { cm.dispose(); return; }
    offered = cm.getMapId();
    cm.sendYesNo("要返回怪物公园大厅吗？如果还在挑战中，全队将一同退场。");
}
function action(mode, type, selection) {
    var p = cm.getPlayer(), field = offered;
    offered = 0;
    cm.dispose();
    if (mode === 1 && type === 1 && field && p.getMapId() === field &&
        !Java.type('org.gms.server.events.park.MonsterPark').exit(p))
        p.dropMessage(5, "暂时无法离开，请稍后再试。");
}
