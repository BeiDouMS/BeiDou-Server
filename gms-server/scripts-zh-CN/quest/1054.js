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
        qm.sendYesNo("听说过希纳斯骑士团吗？你有兴趣了解我们吗？");
        return;
    }
    if (qm.startWithActions() && qm.completeWithActions()) {
        qm.sendOk("我们守护着女皇和冒险岛世界。想了解更多，就来圣地找我吧。");
    }
    qm.dispose();
}
