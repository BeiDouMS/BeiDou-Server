/*  NPC : 海倫
 盜賊 4轉 任務腳本
 地圖代碼 (240010501)
 */

var status = -1;
var pass = false;

function start() {
    action(1, 0, 0);
}

function action(mode, type, selection) {
    if (mode == 0 && status == 0) {
        cm.dispose();
        return;
    }
    if (mode == 1)
        status++;
    else
        status--;

    if (status == 0) {
        if (!(cm.getJob() == 411 || cm.getJob() == 421 || cm.getJob() == 433)) {
            cm.sendOk("为什么你要见我??还有你想要问我关于什么事情??");
            cm.dispose();
            return;
        } else if (cm.getPlayer().getLevel() < 120) {
            cm.sendOk("你等級尚未到达120级.");
            cm.dispose();
            return;
        } else {
            if (cm.getQuestStatus(6934) == 2) {
                pass = true;
            }
            if (cm.getJob() == 411) {
                cm.sendSimple("恭喜你有資格4转. \r\n请问你想4转嗎??\r\n#b#L0#我想成為夜使者.#l\r\n#b#L1#像我想一下...#l");
            } else if (cm.getJob() == 421) {
                cm.sendSimple("恭喜你有資格4转. \r\n请问你想4转嗎??\r\n#b#L0#我想成為暗影神偷.#l\r\n#b#L1#像我想一下...#l");
            } else {
                cm.sendOk("好吧假如你想要4转麻煩再來找我");
                cm.dispose();
                return;
            }
        }
    } else if (status == 1) {
        if (selection == 1) {
            cm.sendOk("好吧假如你想要4轉麻煩再來找我");
            cm.dispose();
            return;
        }
        if (cm.getPlayerStat("RSP") > (cm.getPlayerStat("LVL") - 120) * 3) {
            cm.sendOk("你的技能点數还沒点完..");
            cm.dispose();
            return;
        }
        if (pass) {
            cm.sendNext("即將四转。");
        } else {
            if (!cm.haveItem(4031860) || !cm.haveItem(4031861)) {
                cm.sendOk("我需要#t4031860# x1 #t4031861# x1。");
                cm.dispose();
                return;
            } else {
                cm.sendNext("即將四轉。");
            }
        }
    } else if (status == 2) {
        if (cm.canHold(2280003)) {
            cm.gainItem(2280003, 1);
            if (cm.getJob() == 411) {
                cm.changeJob(412);
                cm.teachSkill(4120002, 0, 10);
                cm.teachSkill(4121006, 0, 10);
                cm.teachSkill(4120005, 0, 10);
                cm.gainItem(4031860, -1);
                cm.gainItem(4031861, -1);
                cm.sendNext("恭喜你转职为 #b夜使者#k.我送你一些神秘小礼物^^");
            } else if (cm.getJob() == 421) {
                cm.changeJob(422);
                cm.teachSkill(4220002, 0, 10);
                cm.teachSkill(4221007, 0, 10);
                cm.teachSkill(4220005, 0, 10);
                cm.gainItem(4031860, -1);
                cm.gainItem(4031861, -1);
                cm.sendNext("恭喜你转职为 #b暗影神偷#k.我送你一些神秘小礼物^^");
            }
        } else {
            cm.sendOk("你沒有多的空位请清空再來尝试一次!");
            cm.dispose();
            return;
        }

    } else if (status == 3) {
        cm.sendNext("不要忘記了这一切都取决于你练了多少.");
    } else if (status == 4) {
        cm.sendNextPrev("我已你為榮.");
        cm.dispose();
    }
}