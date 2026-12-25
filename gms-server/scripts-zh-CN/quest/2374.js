// 职业入口按阶段逐次确认。任务条件由 QuestActionHandler 核验，交付时再核职业和持有物。
var pending = -1;
var quest = 2374;
var reward = 1132021;

function eligible() {
    return qm.getLevel() >= 30 && qm.getJobId() == 431;
}

function start(mode, type, selection) {
    if (mode != 1 || type != 0 || !eligible() || qm.isQuestStarted(quest) || qm.isQuestCompleted(quest)) {
        qm.dispose();
        return;
    }
    qm.forceStartQuest();
    qm.dispose();
}

function end(mode, type, selection) {
    var previous = pending;
    pending = -1;
    if (mode != 1 || !eligible() || !qm.isQuestStarted(quest) || qm.isQuestCompleted(quest)) {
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
    var target = 432;
    qm.changeJobById(target);
    if (qm.getJobId() == target) {
        qm.forceCompleteQuest();
    }
    qm.dispose();
}
