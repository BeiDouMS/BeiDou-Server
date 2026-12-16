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
        qm.sendYesNo("想成为弓箭手吗？我可以送你去 #m100000000# 找转职教官。");
        return;
    }
    if (qm.startWithActions() && qm.completeWithActions()) {
        qm.warp(100000000, 0);
    }
    qm.dispose();
}
