var pending = 0;
var routes = [954050000, 954060000];
// Some 083 clients lack the Park map names. Keep the same labels on all pages.
function routeName(index) {
    return "Advanced " + (index === 0 ? "A" : "B") + " (" + routes[index] + ")";
}
var reasons = {
    PENDING: "A party member has a pending reward. Claim it before starting another run.",
    SPACE: "Make room in your Use inventory. Your reward will remain here.",
    NONE: "You have no unclaimed rewards.",
    DELIVERED: "Your reward has been delivered.",
    LEADER: "Form a party and have the leader register.",
    PARTY: "Gather the whole party in this lobby on the same channel. Finish any other events or trades first.",
    LEVEL: "All members must be at least level 200.",
    LIMIT: "A party member has reached the daily limit.",
    BOX: "The daily gift boxes are unavailable. The route is closed.",
    CONTRACT: "The stage and reward settings are incomplete. The route is closed.",
    BUSY: "The party or course is busy. Please try later."
};
function start() {
    if (cm.getMapId() !== 951000000 || cm.getPlayer().getLevel() < 100) {
        cm.sendOk("Visit the Monster Park lobby at level 100 or higher.");
        cm.dispose();
        return;
    }
    var menu = "Six stages, 20 minutes. The leader registers a party of level 200 or higher. Up to 10 clears per account each day.\r\nChecking eligibility does not use a daily clear.";
    var park = Java.type('org.gms.server.events.park.MonsterPark');
    for (var i = 0; i < routes.length; ++i) {
        var state = String(park.availability(routes[i]));
        var label = state === 'READY' ? "Check eligibility" : "Closed";
        menu += "\r\n#b#L" + i + "#" + routeName(i) + "    " + label + "#l#k";
    }
    menu += "\r\n#b#L2#Claim a pending reward on this character#l#k";
    cm.sendSimple(menu);
}
function action(mode, type, selection) {
    var park = Java.type('org.gms.server.events.park.MonsterPark');
    if (mode !== 1 || cm.getMapId() !== 951000000) { cm.dispose(); return; }
    if (!pending) {
        if (type === 4 && selection === 2) {
            var state = String(park.claim(cm.getPlayer()));
            cm.sendOk(reasons[state] || "The desk is unavailable. Please try again later.");
            cm.dispose();
            return;
        }
        if (type !== 4 || (selection !== 0 && selection !== 1)) { cm.dispose(); return; }
        var course = routes[selection];
        var check = String(park.availability(course));
        if (check === 'READY') check = String(park.status(cm.getPlayer(), course));
        if (check !== 'READY') {
            cm.sendOk("#b" + routeName(selection) + "#k\r\n" + (reasons[check] || "This route is unavailable.") + "\r\nNo daily clear was used.");
            cm.dispose();
            return;
        }
        pending = course;
        cm.sendYesNo("Take the party into #b" + routeName(selection) + "#k? Leaving the party or course will end the run.");
        return;
    }
    var leader = cm.getPlayer(), picked = pending;
    pending = 0;
    cm.dispose();
    if (type !== 1) return;
    var result = String(park.start(leader, picked));
    if (result !== 'STARTED') leader.dropMessage(5, reasons[result] || "Entry failed. Please try again later.");
}
