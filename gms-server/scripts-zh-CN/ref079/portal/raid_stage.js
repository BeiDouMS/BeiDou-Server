function enter(pi) {
    if (!pi.dojoAgent_NextMap(false, false)) {
	pi.playerMessage("Boss还没击败,不能进入下一个地图!");
    }
}