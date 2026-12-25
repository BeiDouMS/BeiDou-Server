/*
 * Mir — 龙神原生转职 NPC（2001→2200→2210…→2218）
 * 沿用本服十段等级门槛：10/20/30/40/50/60/80/100/120/160。
 * 教程对话任务脚本另见 quest/22000+；本 NPC 负责等级转职主路径。
 */
var pending = null;

var ADV = [
    { from: 2001, to: 2200, lv: 10, name: "龙神一转", gift: 1372005 },
    { from: 2200, to: 2210, lv: 20, name: "龙神二转" },
    { from: 2210, to: 2211, lv: 30, name: "龙神三转" },
    { from: 2211, to: 2212, lv: 40, name: "龙神四转" },
    { from: 2212, to: 2213, lv: 50, name: "龙神五转" },
    { from: 2213, to: 2214, lv: 60, name: "龙神六转" },
    { from: 2214, to: 2215, lv: 80, name: "龙神七转" },
    { from: 2215, to: 2216, lv: 100, name: "龙神八转" },
    { from: 2216, to: 2217, lv: 120, name: "龙神九转" },
    { from: 2217, to: 2218, lv: 160, name: "龙神十转" }
];

function start() {
    pending = null;
    var job = cm.getJobId();
    for (var i = 0; i < ADV.length; i++) {
        var step = ADV[i];
        if (job != step.from) {
            continue;
        }
        if (cm.getLevel() < step.lv) {
            cm.sendOk("主人，达到 #b" + step.lv + " 级#k后再来找我，就能进行" + step.name + "。");
            cm.dispose();
            return;
        }
        pending = step;
        var reward = step.gift && !cm.haveItemWithId(step.gift, true)
            ? "\r\n将获得#b#t1372005##k，请在装备栏留一个空位。" : "";
        cm.sendYesNo("主人，新的力量正在苏醒。现在进行#b" + step.name + "#k吗？" + reward);
        return;
    }
    cm.sendOk(job == 2218 ? "主人，你已经完成了龙神十转。" : "只有龙神一族才能在这里转职。");
    cm.dispose();
}

function action(mode, type, selection) {
    // 只消费本轮展示过的阶段。高等级角色要重新对话才能补下一转。
    var step = pending;
    pending = null;
    if (mode != 1 || type != 1 || !step) {
        cm.dispose();
        return;
    }
    if (cm.getJobId() != step.from || cm.getLevel() < step.lv) {
        cm.sendOk("转职条件已改变，请重新和我对话。");
    } else {
        if (step.gift && !cm.haveItemWithId(step.gift, true)) {
            if (!cm.canHold(step.gift, 1)) {
                cm.sendOk("请在#b装备栏#k留一个空位后再来转职。");
                cm.dispose();
                return;
            }
            cm.gainItem(step.gift, 1);
            if (!cm.haveItemWithId(step.gift, true)) {
                cm.sendOk("武器未放入背包，本次没有转职。请稍后再试。");
                cm.dispose();
                return;
            }
        }
        cm.changeJobById(step.to);
        cm.sendOk(cm.getJobId() == step.to ? "你已完成#b" + step.name + "#k。" : "转职未完成，请重新和我对话。");
    }
    cm.dispose();
}
