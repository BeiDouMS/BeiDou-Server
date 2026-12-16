// Copyright (C) 2026 BeiDou contributors
// SPDX-License-Identifier: AGPL-3.0-only

var offered = false;

function start(mode, type, selection) {
    if (mode !== 1) {
        qm.dispose();
        return;
    }
    if (!offered) {
        offered = true;
        qm.sendYesNo("Interested in becoming a Magician? Shall I take you to #m101000000# to meet the job instructor?");
        return;
    }
    if (qm.startWithActions() && qm.completeWithActions()) {
        qm.warp(101000000, 0);
    }
    qm.dispose();
}
