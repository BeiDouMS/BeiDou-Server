function enter(pi) {
    // 首次剧情按各自任务进入，之后以 30027 记录识别永久资格。
    if (!pi.isQuestActive(30009) && !pi.isQuestStarted(30027) && !pi.isQuestCompleted(30027)) {
        pi.playerMessage(5, "请先完成对应的鲁塔比斯剧情，125 级后接取古树钥匙任务。");
        return false;
    }
    pi.playPortalSound();
    pi.warp(105200500, "sp");
    return true;
}
