function start(ms) {
    var park = Java.type('org.gms.server.events.park.MonsterPark');
    var p = ms.getPlayer();
    var stage = park.stage(p);
    if (stage > 0) ms.playerMessage(5, "怪物公园　第 " + stage + " / 6 关。清除所有怪物后，全队从出口前进。");
    else ms.playerMessage(5, "不在有效场次中。请找场内向导返回怪物公园。");
}
