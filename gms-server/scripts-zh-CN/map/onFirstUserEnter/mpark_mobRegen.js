// 副本已经按地图生成了完整的一波怪物，此处不重复生成。
function start(ms) {
    Java.type('org.gms.server.events.park.MonsterPark').firstEntry(ms.getPlayer());
}
