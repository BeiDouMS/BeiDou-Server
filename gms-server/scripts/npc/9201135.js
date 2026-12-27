/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc> 
                       Matthias Butz <matze@odinms.de>
                       Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License version 3
    as published by the Free Software Foundation. You may not use, modify
    or distribute this program under any other version of the
    GNU Affero General Public License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

// The local shuttle has its own prices and portals. Only a world-tour
// return can consume a saved ticket, after arrival on the quoted map.
var origin = -1, ticket = -1, selected = null, finished = false;
var routes = [];

function finish(note) {
    finished = true;
    if (note) cm.sendOk(note);
    cm.dispose();
}

function saved() {
    return Number(cm.getPlayer().peekSavedLocation("WORLDTOUR"));
}

function start() {
    origin = cm.getMapId();
    ticket = saved();
    if (origin === 540000000) {
        routes = [{map: 550000000, portal: 0, fare: 42000}];
    } else if (origin === 550000000) {
        routes = [{map: 551000000, portal: 2, fare: 10000}];
        if (ticket === -1) {
            routes.push({map: 541000000, portal: 4, fare: 0});
        } else if (Number.isInteger(ticket) && ticket > 0 && ticket < 999999999 && ticket !== origin) {
            routes.push({map: ticket, portal: 0, fare: 0, returning: true});
        }
    } else if (origin === 551000000) {
        routes = [{map: 550000000, portal: 4, fare: 10000}];
    } else {
        finish("There are no Malaysia tours from this map.");
        return;
    }
    var text = "Hello! I'm #b#p9201135##k, your guide to Malaysia. Where would you like to go?";
    for (var i = 0; i < routes.length; ++i) {
        var r = routes[i];
        var cost = r.fare ? cm.numberWithCommas(r.fare) + " mesos" : (r.returning ? "Free return with your ticket" : "Free transfer");
        text += "\r\n#b#L" + i + "##m" + r.map + "#  (" + cost + ")#l#k";
    }
    cm.sendSimple(text);
}

function action(mode, type, selection) {
    if (finished) return;
    if (mode !== 1 || origin !== cm.getMapId() || ticket !== saved()) {
        finish();
        return;
    }
    if (selected === null) {
        if (type !== 4 || !Number.isInteger(selection) || selection < 0 || selection >= routes.length) {
            finish();
            return;
        }
        selected = routes[selection];
        if (selected.fare > 0) {
            cm.sendYesNo("Travel to #b#m" + selected.map + "##k for #r" + cm.numberWithCommas(selected.fare) + " mesos#k now?");
        } else {
            cm.sendNext("Have a safe trip back to #b#m" + selected.map + "##k!");
        }
        return;
    }
    if (type !== (selected.fare ? 1 : 0)) {
        finish();
        return;
    }
    if (selected.fare && cm.getMeso() < selected.fare) {
        finish("You don't have enough mesos for this trip.");
        return;
    }
    finished = true;
    var p = cm.getPlayer();
    try {
        var arrived = selected.returning
            ? p.travelWorldTour(origin, selected.map, 0, 0, true)
            : p.travelMalaysia(origin, selected.map, selected.portal, selected.fare);
        if (!arrived) cm.sendOk("Travel is unavailable right now. Your balance and return ticket are unchanged.");
    } finally {
        cm.dispose();
    }
}
