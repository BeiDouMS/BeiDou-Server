function start(ms) {
    var park = Java.type('org.gms.server.events.park.MonsterPark');
    var p = ms.getPlayer();
    var stage = park.stage(p);
    if (stage > 0) ms.playerMessage(5, "Monster Park   Stage " + stage + " / 6. Defeat all monsters before taking the exit together.");
    else ms.playerMessage(5, "You are outside an active run. Talk to the field guide to leave.");
}
