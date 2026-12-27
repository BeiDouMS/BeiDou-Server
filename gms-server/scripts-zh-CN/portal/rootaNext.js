function enter(pi) {
    var mapId = pi.getPlayer().getMapId();

    var story = {
        105200100: [30009, 105200110],
        105200500: [30009, 105200110],
        105200600: [30010, 105200210],
        105200700: [30011, 105200310],
        105200800: [30012, 105200410]
    }[mapId];
    if (story && pi.isQuestActive(story[0])) {
        pi.playPortalSound();
        pi.warp(story[1], "sp");
        return true;
    } else if (pi.isQuestStarted(30027) || pi.isQuestCompleted(30027)) {
        // 任务30027已开始或已完成：按地图弹出NPC对话
        var npcs = {
            105200500: { id: 1064005, script: "bbbattle" },
            105200600: { id: 1064006, script: "paebattle" },
            105200700: { id: 1064007, script: "nwbattle" },
            105200800: { id: 1064008, script: "blbattle" }
        };
        if (npcs[mapId]) {
            pi.openNpc(npcs[mapId].id, npcs[mapId].script);
            return false;
        } else {
            pi.playerMessage(5, "无法进入该地区");
            return false;
        }
    } else {
        pi.playerMessage(5, "无法进入");
        return false;
    }
}
