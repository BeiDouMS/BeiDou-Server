/*
 * Job Change
 * Made by Kent
 */
// 龙神旧任务只推进当前一段，与米勒的逐段等级相同。
var pending = false;
var quest = 22131;

function start(mode, type, selection) {
    var confirmed = pending;
    pending = false;
    if (mode != 1 || qm.getJobId() != 2210 || qm.getLevel() < 30
            || qm.isQuestStarted(quest) || qm.isQuestCompleted(quest)) {
        qm.dispose();
        return;
    }
    if (!confirmed && type == 0) {
        pending = true;
        qm.sendYesNo("主人，准备好进行龙神三转了吗？");
        return;
    }
    if (confirmed && type == 1 && qm.forceStartQuest()) {
        qm.changeJobById(2211);
        if (qm.getJobId() == 2211) qm.forceCompleteQuest();
    }
    qm.dispose();
}

function end(mode, type, selection) {
    qm.dispose();
}
