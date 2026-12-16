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
        qm.sendYesNo("想成为海盗吗？我可以送你去 #m120000000# 找转职教官。");
        return;
    }
    if (qm.startWithActions() && qm.completeWithActions()) {
        qm.warp(120000000, 0);
    }
    qm.dispose();
}
