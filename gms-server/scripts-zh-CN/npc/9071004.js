var pending = 0;
var routes = [954050000, 954060000];
// 083 的地图名表可能没有公园副本。菜单和确认页始终保留可辨别的线路编号。
function routeName(index) {
    return "高级线路 " + (index === 0 ? "A" : "B") + " (" + routes[index] + ")";
}
var reasons = {
    PENDING: "有成员尚未领取上次的奖励，请先补领。",
    SPACE: "请在消耗栏留出空间，奖励会为你保留。",
    NONE: "你没有待领取的奖励。",
    DELIVERED: "奖励已领取，请检查背包。",
    LEADER: "请先组队，由队长报名。",
    PARTY: "请让全队在同一频道的大厅集合，并结束其他活动或交易。",
    LEVEL: "队员都需要达到 200 级。",
    LIMIT: "有成员已达到今日通关上限。",
    BOX: "每日礼盒尚未备齐，线路暂未开放。",
    CONTRACT: "关卡与结算尚未配置完整，线路暂未开放。",
    BUSY: "队伍或场地正在使用中，请稍后再试。"
};
function start() {
    if (cm.getMapId() !== 951000000 || cm.getPlayer().getLevel() < 100) {
        cm.sendOk("请达到 100 级后到怪物公园大厅咨询。");
        cm.dispose();
        return;
    }
    var menu = "怪物公园有六关，限时 20 分钟。请由队长带队，全员需达到 200 级。每个账号每天最多通关 10 次。\r\n选择线路查看资格和开放情况，不扣次数。";
    var park = Java.type('org.gms.server.events.park.MonsterPark');
    for (var i = 0; i < routes.length; ++i) {
        var state = String(park.availability(routes[i]));
        var label = state === 'READY' ? "查看资格" : "暂未开放";
        menu += "\r\n#b#L" + i + "#" + routeName(i) + "    " + label + "#l#k";
    }
    menu += "\r\n#b#L2#补领当前角色的通关奖励#l#k";
    cm.sendSimple(menu);
}
function action(mode, type, selection) {
    var park = Java.type('org.gms.server.events.park.MonsterPark');
    if (mode !== 1 || cm.getMapId() !== 951000000) { cm.dispose(); return; }
    if (!pending) {
        if (type === 4 && selection === 2) {
            var state = String(park.claim(cm.getPlayer()));
            cm.sendOk(reasons[state] || "当前无法办理，请稍后再试。");
            cm.dispose();
            return;
        }
        if (type !== 4 || (selection !== 0 && selection !== 1)) { cm.dispose(); return; }
        var course = routes[selection];
        var check = String(park.availability(course));
        if (check === 'READY') check = String(park.status(cm.getPlayer(), course));
        if (check !== 'READY') {
            cm.sendOk("#b" + routeName(selection) + "#k\r\n" + (reasons[check] || "当前线路暂未开放。") + "\r\n本次未扣除次数。");
            cm.dispose();
            return;
        }
        pending = course;
        cm.sendYesNo("确认全队进入 #b" + routeName(selection) + "#k 吗？中途退队或离开将结束本场挑战。");
        return;
    }
    var leader = cm.getPlayer(), picked = pending;
    pending = 0;
    cm.dispose();
    if (type !== 1) return;
    var result = String(park.start(leader, picked));
    if (result !== 'STARTED') leader.dropMessage(5, reasons[result] || "入场失败，请稍后重试。");
}
