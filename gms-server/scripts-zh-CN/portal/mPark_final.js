function enter(pi) {
    var park = Java.type('org.gms.server.events.park.MonsterPark');
    var result = String(park.advance(pi.getPlayer(), pi.getPortal(), true));
    if (result === "CLEARED") {
        pi.playerMessage(5, "已登记全队通关。未收到奖励的成员可在大厅找向导补领。");
        return true;
    }
    if (result === "REJECTED") {
        pi.playerMessage(5, "本次未能登记通关，请核对队伍资格和当日剩余次数。");
        return false;
    }
    if (result === "MONSTERS") pi.playerMessage(5, "请先清除本关所有怪物。");
    else if (result === "BUSY") pi.playerMessage(5, "队伍正在转场，请稍候。");
    else if (result === "OUTSIDE") pi.playerMessage(5, "当前没有有效的怪物公园挑战。可找场内向导返回大厅。");
    else pi.playerMessage(5, "本次挑战未能继续，请核对队伍与场次状态。");
    return false;
}
