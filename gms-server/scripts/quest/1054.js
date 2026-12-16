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
        qm.sendYesNo("Have you heard of the Cygnus Knights? Would you like to learn about us?");
        return;
    }
    if (qm.startWithActions() && qm.completeWithActions()) {
        qm.sendOk("We protect the Empress and Maple World. Come see me in Ereve to learn more.");
    }
    qm.dispose();
}
