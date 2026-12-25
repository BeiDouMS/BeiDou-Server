/*
 * 双刀创角落在教程图时是新手 0。前三级由希尔引导，后两级走雪域与神木村。
 * 旧版在 10 级就送了 20 级副刀，兼容背包中或已装备的旧奖励。
 */
var STEPS = [
    { from: 0, to: 430, lv: 10, name: "见习刀客", gift: 1332000 },
    { from: 430, to: 431, lv: 20, name: "双刀客", gift: 1342000 },
    { from: 431, to: 432, lv: 30, name: "双刀侠", gift: 1132021 }
];
var pending = null;
var daggerTip = "#t1332000#需要飞侠 12 级、敏捷 25、运气 25。20 级装备副刀前请先穿上短刀。";

function guide(job) {
    if (job == 432) {
        return "达到 #b70 级#k后去冰峰雪域找#b#p2020011##k，晋升为血刀。";
    }
    if (job == 433) {
        return "达到 #b120 级#k后去神木村找#b#p2081400##k，晋升为暗影双刀。";
    }
    if (job == 434) {
        return "你已经完成了暗影双刀的晋升。";
    }
    return "我只为准备走上双刀之路的新手和双刀门下弟子指引方向。";
}

function start() {
    pending = null;
    var job = cm.getJobId();
    for (var i = 0; i < STEPS.length; i++) {
        var step = STEPS[i];
        if (job != step.from) {
            continue;
        }
        if (cm.getLevel() < step.lv) {
            cm.sendOk("达到 #b" + step.lv + " 级#k后，我就能帮你晋升为" + step.name + "。");
            cm.dispose();
            return;
        }
        var reward = "";
        if (step.gift) {
            reward = cm.haveItemWithId(step.gift, true)
                ? "\r\n你已经拥有#t" + step.gift + "#，本次不重复发放。"
                : "\r\n将获得#b#t" + step.gift + "##k，请在装备栏留一个空位。";
        }
        if (step.to == 430) reward += "\r\n" + daggerTip;
        pending = step;
        cm.sendYesNo("你愿意晋升为#b" + step.name + "#k吗？" + reward);
        return;
    }
    cm.sendOk(guide(job));
    cm.dispose();
}

function action(mode, type, selection) {
    var step = pending;
    pending = null;
    if (mode != 1 || type != 1 || !step) {
        cm.dispose();
        return;
    }
    if (cm.getJobId() != step.from || cm.getLevel() < step.lv) {
        cm.sendOk("转职条件已改变，请重新和我对话。");
        cm.dispose();
        return;
    }

    // 转职会扩充背包。先验证原有空间和实收，避免物品未入包却推进了职业。
    if (step.gift && !cm.haveItemWithId(step.gift, true)) {
        if (!cm.canHold(step.gift, 1)) {
            cm.sendOk("请在#b装备栏#k留一个空位后再来转职。");
            cm.dispose();
            return;
        }
        cm.gainItem(step.gift, 1);
        if (!cm.haveItemWithId(step.gift, true)) {
            cm.sendOk("装备未放入背包，本次没有转职。请稍后再试。");
            cm.dispose();
            return;
        }
    }

    // S9 的无参 resetStats 未覆盖 430，不能借用普通飞侠的重置逻辑。
    cm.changeJobById(step.to);
    var next = step.to == 432 ? guide(432) : "达到 #b" + (step.to == 430 ? 20 : 30) + " 级#k后再来找我。";
    if (step.to == 430) next = daggerTip + "\r\n" + next;
    cm.sendOk(cm.getJobId() == step.to ? "你已成为#b" + step.name + "#k。\r\n" + next : "转职未完成，请重新和我对话。");
    cm.dispose();
}
