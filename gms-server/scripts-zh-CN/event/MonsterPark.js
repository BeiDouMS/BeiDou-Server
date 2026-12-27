// The validated party enters through MonsterPark.start, never by an arbitrary setup(mapId).
var Park = Java.type('org.gms.server.events.park.MonsterPark');
function init() {}
function getMaxLobbies() { return 16; }
function afterSetup(eim) {}
function monsterValue(eim, mobId) { return 1; }
function monsterKilled(mob, eim, credited) { Park.killed(eim, mob, credited); }
function allMonstersDead(eim, credited) {} // The named exit, never an empty-map callback, advances the party.
function changedMap(eim, player, id) { Park.changed(eim, player, id); }
function scheduledTimeout(eim) { Park.end(eim, null); }
function playerExit(eim, player) { Park.end(eim, null); }
function leftParty(eim, player) { Park.end(eim, null); }
function disbandParty(eim) { Park.end(eim, null); }
function playerDisconnected(eim, player) { Park.end(eim, player); }
function playerDead(eim, player) { Park.end(eim, player); }
function playerRevive(eim, player) { Park.end(eim, player); return false; }
function playerUnregistered(eim, player) { Park.end(eim, player); }
function dispose(eim) { Park.disposed(eim); }
function cancelSchedule() {} // EIM owns and cancels its timer.
