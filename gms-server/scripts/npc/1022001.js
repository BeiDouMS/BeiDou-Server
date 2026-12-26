var status = 0;
var maps = [104000000, 100000000, 101000000, 103000000, 120000000];
var cost = [1000, 1000, 800, 1000, 800];
var selectedMap = -1;
var mesos;

var branchOffered = false;

// Recheck on confirmation so a local side trip cannot pull a player out of an event.
function canVisitBranch() {
    return cm.getMapId() == 102000000 && cm.getPlayer().isAlive() && cm.getEventInstance() == null;
}

function start() {
    cm.sendNext("Hello, I drive the Regular Cab. If you want to go from town to town safely and fast, then ride our cab. We'll glady take you to your destination with an affordable price.");
}

function action(mode, type, selection) {
    if (mode == -1) {
        cm.dispose();
    } else {
        if (status == 1 && mode == 0) {
            cm.dispose();
            return;
        } else if (status >= 2 && mode == 0) {
            cm.sendNext("There's a lot to see in this town, too. Come back and find us when you need to go to a different town.");
            cm.dispose();
            return;
        }
        if (mode == 1) {
            status++;
        } else {
            status--;
        }
        if (status == 1) {
            var selStr = "";
            if (cm.getJobId() == 0) {
                selStr += "We have a special 90% discount for beginners.";
            }
            selStr += "Choose your destination, for fees will change from place to place.#b";
            for (var i = 0; i < maps.length; i++) {
                selStr += "\r\n#L" + i + "##m" + maps[i] + "# (" + (cm.getJobId() == 0 ? cost[i] / 10 : cost[i]) + " mesos)#l";
            }
            branchOffered = canVisitBranch();
            if (branchOffered) {
                selStr += "\r\n#L" + maps.length + "#Side trip to Excavation Site (free)#l";
            }
            cm.sendSimple(selStr);
        } else if (status == 2) {
            if (!Number.isInteger(selection) || selection < 0 || selection > maps.length) {
                cm.dispose();
                return;
            }
            if (selection == maps.length) {
                if (!branchOffered || !canVisitBranch()) {
                    cm.dispose();
                    return;
                }
                selectedMap = selection;
                cm.sendYesNo("I can take you to #bExcavation Site#k for free. Shall we go?");
                return;
            }
            cm.sendYesNo("You don't have anything else to do here, huh? Do you really want to go to #b#m" + maps[selection] + "##k? It'll cost you #b" + (cm.getJobId() == 0 ? cost[selection] / 10 : cost[selection]) + " mesos#k.");
            selectedMap = selection;
        } else if (status == 3) {
            if (selectedMap == maps.length) {
                if (mode == 1 && branchOffered && canVisitBranch()) {
                    cm.warp(102040100, 0);
                }
                cm.dispose();
                return;
            }
            if (cm.getJobId() == 0) {
                mesos = cost[selectedMap] / 10;
            } else {
                mesos = cost[selectedMap];
            }

            if (cm.getMeso() < mesos) {
                cm.sendNext("You don't have enough mesos. Sorry to say this, but without them, you won't be able to ride the cab.");
                cm.dispose();
                return;
            }

            cm.gainMeso(-mesos);
            cm.warp(maps[selectedMap], 0);
            cm.dispose();
        }
    }
}