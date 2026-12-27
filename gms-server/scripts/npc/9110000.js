var destination = -1;
var answered = false;
var saved = -1;

function start() {
    if (cm.getMapId() !== 740000000) {
        cm.sendOk("The return desk is only available in Ximending.");
        cm.dispose();
        return;
    }
    saved = Number(cm.getPlayer().peekSavedLocation("WORLDTOUR"));
    destination = saved > 0 && saved < 999999999 ? saved : 100000000;
    var hint = saved === destination ? "Your return ticket is for " : "There is no return ticket. I can take you to ";
    cm.sendYesNo(hint + "#b#m" + destination + "##k.\r\nWould you like to leave now? The trip is free.");
}

function action(mode, type, selection) {
    if (answered) return;
    answered = true;
    if (mode === 1 && type === 1 && destination > 0 && cm.getMapId() === 740000000 &&
            Number(cm.getPlayer().peekSavedLocation("WORLDTOUR")) === saved &&
            !cm.getPlayer().travelWorldTour(740000000, destination, 0, 0, true)) {
        cm.sendOk("The ride is unavailable. Your return record has been kept.");
    }
    cm.dispose();
}
