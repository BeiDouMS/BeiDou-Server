// Copyright (C) 2026 BeiDou contributors
// SPDX-License-Identifier: AGPL-3.0-only

var confirmed = false;

function end(mode, type, selection) {
    if (mode !== 1 || !qm.isQuestStarted(6410)) {
        qm.dispose();
        return;
    }
    if (qm.getQuestProgress(6411) !== "p2" && qm.getMapId() !== 925010400) {
        qm.sendOk("请先找 #p1092008#，帮忙救出红粉天书。");
        qm.dispose();
        return;
    }
    if (!confirmed) {
        confirmed = true;
        qm.sendNext("很谢谢你又找了一次。不知该如何报道这份恩情。不管是秀林茨大人还是你都非常的亲切。以和现在一样的心情去靠近怪兽的话，也许能成为朋友。不论什么时候都请不要忘记那份心情。");
        return;
    }
    if (qm.completeWithActions()) {
        qm.sendOk("怪兽和朋友一起，一定不要忘记现在的心情。");
    }
    qm.dispose();
}
