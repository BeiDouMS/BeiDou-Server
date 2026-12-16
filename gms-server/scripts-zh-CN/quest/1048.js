// Copyright (C) 2026 BeiDou contributors
// SPDX-License-Identifier: AGPL-3.0-only

var choosing = false;

function start(mode, type, selection) {
    if (mode !== 1) {
        qm.dispose();
        return;
    }
    if (!choosing) {
        choosing = true;
        qm.sendSimple("你想了解哪个职业？\r\n#L100#战士#l\r\n#L200#魔法师#l\r\n#L300#弓箭手#l\r\n#L400#飞侠#l\r\n#L500#海盗#l");
        return;
    }
    if ([100, 200, 300, 400, 500].includes(selection) && qm.startWithActions()) {
        qm.setQuestProgress(7631, String(selection));
        qm.completeWithActions();
    }
    qm.dispose();
}
