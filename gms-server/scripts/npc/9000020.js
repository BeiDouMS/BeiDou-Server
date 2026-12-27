/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/
status = -1;


var travelFrom = [777777777, 541000000];
var travelFee = [3000, 10000];

var travelMap = [800000000, 550000000];
var travelPlace = ["Mushroom Shrine of Japan", "Trend Zone of Malaysia"];
var travelPlaceShort = ["Mushroom Shrine", "Metropolis"];
var travelPlaceCountry = ["Japan", "Malaysia"];
var travelAgent = ["I", "#r#p9201135##k"];

var travelDescription = ["If you desire to feel the essence of Japan, there's nothing like visiting the Shrine, a Japanese cultural melting pot. Mushroom Shrine is a mythical place that serves the incomparable Mushroom God from ancient times.",
    "If you desire to feel the heat of the tropics on an upbeat environment, the residents of Malaysia are eager to welcome you. Also, the metropolis itself is the heart of the local economy, that place is known to always offer something to do or to visit around."];

var travelDescription2 = ["Check out the female shaman serving the Mushroom God, and I strongly recommend trying Takoyaki, Yakisoba, and other delocious food sold in the streets of Japan. Now, let's head over to #bMushroom Shrine#k, a mythical place if there ever was one.",
    "Once there, I strongly suggest you to schedule a visit to Kampung Village. Why? Surely you've come to know about the fantasy theme park Spooky World? No? It's simply put the greatest theme park around there, it's worth a visit! Now, let's head over to the #bTrend Zone of Malaysia#k."];

var travelType;
var travelStatus, departure;
var returnOrigin, returnTicket, returnDestination;
var closed = false;

function start() {
    departure = Number(cm.getMapId());
    travelStatus = getTravelingStatus(departure);
    action(1, 0, 0);
}

function getTravelingStatus(mapid) {
    for (var i = 0; i < travelMap.length; i++) {
        if (mapid == travelMap[i]) {
            return i;
        }
    }

    return -1;
}

function getTravelType(mapid) {
    for (var i = 0; i < travelFrom.length; i++) {
        if (mapid == travelFrom[i]) {
            return i;
        }
    }

    return 0;
}

function action(mode, type, selection) {
    if (closed) return;
    status++;
    if (travelStatus !== -1) {
        offerReturn(mode, type, selection);
        return;
    }
    if (departure !== Number(cm.getMapId()) || (status === 2 && (type !== 4 || selection !== 0)) ||
            (status !== 2 && type !== 0)) {
        closed = true;
        cm.dispose();
        return;
    }
    if (mode != 1) {
        if (mode == 0 && status == 4) {
            status -= 2;
        } else {
            closed = true;
            cm.dispose();
            return;
        }
    }

    if (status == 0) {
        travelType = getTravelType(cm.getPlayer().getMapId());
        cm.sendNext("If you're tired of the monotonous daily life, how about getting out for a change? there's nothing quite like soaking up a new culture, learning something new by the minute! It's time for you to get out and travel. We, at the Maple Travel Agency recommend you going on a #bWorld Tour#k! Are you worried about the travel expense? You shouldn't be! We, the #bMaple Travel Agency#k, have carefully come up with a plan to let you travel for ONLY #b" + cm.numberWithCommas(travelFee[travelType]) + " mesos#k!");
    } else if (status == 1) {
        cm.sendSimple("We currently offer this place for you traveling pleasure: #b" + travelPlace[travelType] + "#k. " + travelAgent[travelType] + "'ll be there serving you as the travel guide. Rest assured, the number of destinations will be increase over time. Now, would you like to head over to the " + travelPlaceShort[travelType] + "?#b\r\n#L0#Yes, take me to " + travelPlaceShort[travelType] + " (" + travelPlaceCountry[travelType] + ")");
    } else if (status == 2) {
        cm.sendNext("Would you like to travel to #b" + travelPlace[travelType] + "#k? " + travelDescription[travelType]);
    } else if (status == 3) {
        if (cm.getMeso() < travelFee[travelType]) {
            closed = true;
            cm.sendNext("You don't have enough mesos to take the travel.");
            cm.dispose();
            return;
        }
        cm.sendNextPrev(travelDescription2[travelType]);
    } else if (status == 4) {
        closed = true;
        if (!cm.getPlayer().travelClassicTour(departure, travelMap[travelType], travelFee[travelType])) {
            cm.sendOk("The trip could not start. No mesos were charged.");
        }
        cm.dispose();
    }
}

function offerReturn(mode, type, selection) {
    var p = cm.getPlayer();
    var origin = Number(cm.getMapId());
    var ticket = Number(p.peekSavedLocation("WORLDTOUR"));
    if (status === 0) {
        returnOrigin = origin;
        returnTicket = ticket;
        returnDestination = ticket > 0 && ticket < 999999999 ? ticket : 100000000;
        cm.sendSimple("Ready to head back?\r\n#b#L0#Return to #m" + returnDestination + "# for free.#l\r\n#L1#Keep exploring.#l#k");
        return;
    }
    if (mode === 1 && origin === returnOrigin && ticket === returnTicket) {
        if (status === 1 && type === 4 && selection === 0) {
            cm.sendNext("I'll take you to #b#m" + returnDestination + "##k. Enjoy the trip!");
            return;
        }
        if (status === 2 && type === 0) {
            closed = true;
            if (!p.travelWorldTour(origin, returnDestination, 0, 0, true)) {
                cm.sendOk("The ride is unavailable. Your return record has been kept.");
            }
        }
    }
    closed = true;
    cm.dispose();
}
