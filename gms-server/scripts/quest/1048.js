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
        qm.sendSimple("Which job would you like to learn about?\r\n#L100#Warrior#l\r\n#L200#Magician#l\r\n#L300#Bowman#l\r\n#L400#Thief#l\r\n#L500#Pirate#l");
        return;
    }
    if ([100, 200, 300, 400, 500].includes(selection) && qm.startWithActions()) {
        qm.setQuestProgress(7631, String(selection));
        qm.completeWithActions();
    }
    qm.dispose();
}
