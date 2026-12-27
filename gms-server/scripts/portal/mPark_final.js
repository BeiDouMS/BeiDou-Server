function enter(pi) {
    var park = Java.type('org.gms.server.events.park.MonsterPark');
    var result = String(park.advance(pi.getPlayer(), pi.getPortal(), true));
    if (result === "CLEARED") return true;
    if (result === "MONSTERS") pi.playerMessage(5, "Defeat all the monsters on this stage first.");
    else if (result === "BUSY") pi.playerMessage(5, "The party is moving. Please wait.");
    else if (result === "OUTSIDE") pi.playerMessage(5, "No active Monster Park run here. Talk to the guide to return to the lobby.");
    else pi.playerMessage(5, "This run could not continue. Please check your party and session.");
    return false;
}
