//Author: Ronan

function enter(pi) {
    if (pi.hasItem(4031495)) {
        // Record the successful exit without stopping the timer for the remaining party.
        var eim = pi.getEventInstance();
        if (pi.getMapId() == 921100300 && eim != null && !eim.isEventCleared()
                && String(eim.getEm().getName()) == "ElnathPQ") {
            eim.recordPartyQuestCompletion();
        }
        pi.playPortalSound();
        pi.warp(921100301);
    } else {
        pi.playPortalSound();
        pi.warp(211040100);
    }

    return true;
}
