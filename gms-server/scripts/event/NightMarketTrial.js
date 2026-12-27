var Trial = Java.type("org.gms.server.maps.NightMarketTrial");
function init() {}
function getMaxLobbies() { return 1; }
function setup(difficulty, lobby) {
    return em.newInstance("NightMarketTrial_" + lobby);
}
function playerEntry(run, player) { Trial.enter(run, player); }
function afterSetup(run) { Trial.started(run); }
function scheduledTimeout(run) { Trial.finish(run, run.getLeader(), true); }
function monsterKilled(mob, run, hasKiller) { Trial.killed(mob, run, hasKiller); }
function monsterValue(run, id) { return 0; }
function changedMap(run, player, id) {
    if (id !== 741020101) Trial.finish(run, player, false);
}
function playerDisconnected(run, player) { Trial.finish(run, player, false); }
function playerExit(run, player) { Trial.detached(run, player); }
function playerDead(run, player) { Trial.finish(run, player, true); }
function playerRevive(run, player) {
    Trial.finish(run, player, true);
    return false;
}
function playerUnregistered(run, player) {}
function allMonstersDead(run) {}
function changedLeader(run, leader) {}
function leftParty(run, player) {}
function disbandParty(run) {}
function cancelSchedule() {}
function dispose() {}
