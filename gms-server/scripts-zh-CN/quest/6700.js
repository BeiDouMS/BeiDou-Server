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
        qm.sendNext("我已经为你准备好了必需的礼物，请挑选合适的礼品。");
        return;
    }
    if (qm.completeWithActions()) {
        qm.sendOk("希望你将来能成为一名优雅的弓箭手。那么请保重身体。");
    }
    qm.dispose();
}
