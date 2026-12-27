// The local shuttle has its own prices and portals. Only a world-tour
// return can consume a saved ticket, after arrival on the quoted map.
var origin = -1, ticket = -1, selected = null, finished = false;
var routes = [];

function finish(note) {
    finished = true;
    if (note) cm.sendOk(note);
    cm.dispose();
}

function saved() {
    return Number(cm.getPlayer().peekSavedLocation("WORLDTOUR"));
}

function start() {
    origin = cm.getMapId();
    ticket = saved();
    if (origin === 540000000) {
        routes = [{map: 550000000, portal: 0, fare: 42000}];
    } else if (origin === 550000000) {
        routes = [{map: 551000000, portal: 2, fare: 10000}];
        if (ticket === -1) {
            routes.push({map: 541000000, portal: 4, fare: 0});
        } else if (Number.isInteger(ticket) && ticket > 0 && ticket < 999999999 && ticket !== origin) {
            routes.push({map: ticket, portal: 0, fare: 0, returning: true});
        }
    } else if (origin === 551000000) {
        routes = [{map: 550000000, portal: 4, fare: 10000}];
    } else {
        finish("这里没有开往马来西亚的线路。");
        return;
    }
    var text = "你好，我是马来西亚旅游向导#b#p9201135##k。你想去哪里？";
    for (var i = 0; i < routes.length; ++i) {
        var r = routes[i];
        var cost = r.fare ? cm.numberWithCommas(r.fare) + " 金币" : (r.returning ? "凭票免费返程" : "免费接驳");
        text += "\r\n#b#L" + i + "##m" + r.map + "#  (" + cost + ")#l#k";
    }
    cm.sendSimple(text);
}

function action(mode, type, selection) {
    if (finished) return;
    if (mode !== 1 || origin !== cm.getMapId() || ticket !== saved()) {
        finish();
        return;
    }
    if (selected === null) {
        if (type !== 4 || !Number.isInteger(selection) || selection < 0 || selection >= routes.length) {
            finish();
            return;
        }
        selected = routes[selection];
        if (selected.fare > 0) {
            cm.sendYesNo("前往#b#m" + selected.map + "##k需要#r" + cm.numberWithCommas(selected.fare) + " 金币#k，现在要出发吗？");
        } else {
            cm.sendNext("这就送你回到#b#m" + selected.map + "##k，祝你一路平安！");
        }
        return;
    }
    if (type !== (selected.fare ? 1 : 0)) {
        finish();
        return;
    }
    if (selected.fare && cm.getMeso() < selected.fare) {
        finish("你的金币不足，暂时无法出发。");
        return;
    }
    finished = true;
    var p = cm.getPlayer();
    try {
        var arrived = selected.returning
            ? p.travelWorldTour(origin, selected.map, 0, 0, true)
            : p.travelMalaysia(origin, selected.map, selected.portal, selected.fare);
        if (!arrived) cm.sendOk("这趟车暂时无法出发。没有扣款，原有返程记录也会保留。");
    } finally {
        cm.dispose();
    }
}

