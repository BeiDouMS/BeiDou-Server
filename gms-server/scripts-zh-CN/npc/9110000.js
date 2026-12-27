// 西门町的佩里只负责世界旅游返程，不替其他场景发放通行资格。
var destination = -1;
var answered = false;
var saved = -1;

function start() {
    if (cm.getMapId() !== 740000000) {
        cm.sendOk("这里没有开放世界旅游返程。");
        cm.dispose();
        return;
    }
    saved = Number(cm.getPlayer().peekSavedLocation("WORLDTOUR"));
    destination = saved > 0 && saved < 999999999 ? saved : 100000000;
    var hint = saved === destination ? "你出发时的地点是" : "没有找到你的返程记录，可以送你去";
    cm.sendYesNo("西门町逛得怎么样？" + hint + " #b#m" + destination + "##k。\r\n要现在免费返程吗？");
}

function action(mode, type, selection) {
    if (answered) return;
    answered = true;
    if (mode === 1 && type === 1 && destination > 0 && cm.getMapId() === 740000000 &&
            Number(cm.getPlayer().peekSavedLocation("WORLDTOUR")) === saved &&
            !cm.getPlayer().travelWorldTour(740000000, destination, 0, 0, true)) {
        cm.sendOk("暂时无法返程，请稍后再试。你的返程记录已保留。");
    }
    cm.dispose();
}
