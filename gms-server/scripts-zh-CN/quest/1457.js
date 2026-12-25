/* Hellin
	Leafre : Forest of the Priest (240010501)
	4th Job Advancer/Quests.
        Made by TheGM
*/
// 职业入口按阶段逐次确认。任务条件由 QuestActionHandler 核验，交付时再核职业和持有物。
var pending = -1;
var quest = 1457;
var reward = 1142110;

function eligible() {
    return qm.getLevel() >= 120 && (qm.getJobId() == 411 || qm.getJobId() == 421 || qm.getJobId() == 433);
}

var accepting = false;

function start(mode, type, selection) {
    var confirmed = accepting;
    accepting = false;
    if (mode != 1 || !eligible() || qm.isQuestStarted(quest) || qm.isQuestCompleted(quest)) {
        qm.dispose();
        return;
    }
    if (!confirmed && type == 0) {
        accepting = true;
        qm.sendYesNo("准备好参加四转试炼了吗？带回#b#t4031517##k或#b#t4031518##k其中之一，就能交付试炼。");
        return;
    }
    if (confirmed && type == 1) qm.forceStartQuest();
    qm.dispose();
}

function end(mode, type, selection) {
    var previous = pending;
    pending = -1;
    if (mode != 1 || !eligible() || !qm.isQuestStarted(quest) || qm.isQuestCompleted(quest)) {
        qm.dispose();
        return;
    }
    var required = qm.haveItem(4031517) ? 4031517 : 4031518;
    if (!qm.haveItem(required)) {
        qm.sendOk("请先带回#t4031517#或#t4031518#。");
        qm.dispose();
        return;
    }
    if (previous == -1 && type == 0) {
        pending = qm.getJobId();
        var gift = qm.haveItemWithId(reward, true) ? "" : "\r\n可领取#t" + reward + "#。";
        qm.sendYesNo("确认完成试炼并晋升吗？" + gift);
        return;
    }
    if (type != 1 || previous != qm.getJobId()) {
        qm.dispose();
        return;
    }
    if (!qm.haveItemWithId(reward, true)) {
        if (qm.canHold(reward, 1)) qm.gainItem(reward, 1);
        if (!qm.haveItemWithId(reward, true)) {
            qm.sendOk("请在装备栏留出一个空位，再来完成任务。");
            qm.dispose();
            return;
        }
    }
    var target = previous + 1;
    qm.changeJobById(target);
    if (qm.getJobId() == target) {
        qm.gainItem(required, -1);
        qm.forceCompleteQuest();
    }
    qm.dispose();
}
