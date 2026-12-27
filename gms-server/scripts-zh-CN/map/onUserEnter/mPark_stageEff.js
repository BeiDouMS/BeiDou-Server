function start(ms) {
    var park = Java.type('org.gms.server.events.park.MonsterPark');
    var p = ms.getPlayer();
    // 同一玩家第二次进入同编号地图时，S9 会略过首次进入脚本。
    park.firstEntry(p);
    var stage = park.stage(p);
    if (stage > 0) ms.playerMessage(5, "怪物公园　第 " + stage + " / 6 关。清除所有怪物后，全队从出口前进。");
    else ms.playerMessage(5, "不在有效场次中。请找场内向导返回怪物公园。");
}
