// Copyright (C) 2026 BeiDou contributors
// SPDX-License-Identifier: AGPL-3.0-only

var confirmed = false;

function end(mode, type, selection) {
    if (mode !== 1 || !qm.isQuestStarted(6410)) {
        qm.dispose();
        return;
    }
    if (qm.getQuestProgress(6411) !== "p2" && qm.getMapId() !== 925010400) {
        qm.sendOk("Please speak to #p1092008# and rescue Delli first.");
        qm.dispose();
        return;
    }
    if (!confirmed) {
        confirmed = true;
        qm.sendNext("Again, thank you so much for rescuing me. I don't know how to repay you for all this... both Shulynch and you are the nicest people I have encountered. If you approach the monsters the same way you approached me, they may all end up becoming friends with you, as well. Please never lose the kindness you have in you.");
        return;
    }
    if (qm.completeWithActions()) {
        qm.sendOk("(Friends with the monsters... never lose the kindness.)");
    }
    qm.dispose();
}
