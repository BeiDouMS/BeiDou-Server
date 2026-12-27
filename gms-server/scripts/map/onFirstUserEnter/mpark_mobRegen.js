// The instance has already loaded its exact wave. Never duplicate map spawns.
function start(ms) {
    Java.type('org.gms.server.events.park.MonsterPark').firstEntry(ms.getPlayer());
}
