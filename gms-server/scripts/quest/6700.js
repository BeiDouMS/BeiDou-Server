// Copyright (C) 2026 BeiDou contributors
// SPDX-License-Identifier: AGPL-3.0-only

var confirmed = false;

function end(mode, type, selection) {
    if (mode !== 1 || !qm.isQuestStarted(6700)) {
        qm.dispose();
        return;
    }
    if (!confirmed) {
        confirmed = true;
        qm.sendNext("These are for you. Choose anything you need.");
        return;
    }
    if (qm.completeWithActions()) {
        qm.sendOk("Please be a excellent bowman. Take care.");
    }
    qm.dispose();
}
