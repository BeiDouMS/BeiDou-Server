function enter(pi) {
    var park = Java.type('org.gms.server.events.park.MonsterPark');
    var result = String(park.advance(pi.getPlayer(), pi.getPortal(), true));
    if (result === "CLEARED") return true;
    if (result === "MONSTERS") pi.playerMessage(5, "请先清除本关所有怪物。");
    else if (result === "BUSY") pi.playerMessage(5, "队伍正在转场，请稍候。");
    else if (result === "OUTSIDE") pi.playerMessage(5, "当前没有有效的怪物公园挑战。可找场内向导返回大厅。");
    else pi.playerMessage(5, "本次挑战未能继续，请核对队伍与场次状态。");
    return false;
}
