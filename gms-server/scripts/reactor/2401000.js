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

/* @Author Aexr, Ronan
 * 2401000.js: Horntail's Cave - Summons Horntail.
*/

function act() {
    var eim = rm.getEventInstance();
    var map = rm.getReactor().getMap();
    if (eim == null || map.getEventInstance() != eim || eim.isEventDisposed() || eim.isEventCleared() || eim.getTimeLeft() <= 0
            || map.getId() != 240060200 || map.getMonsterById(8810026) != null
            || map.getMonsterById(8810018) != null) return;
    // The introduction disappears while the actual fight is still running.
    if (eim.setProperty("horntailSummoned", "1", true) != null) return;

    map.spawnHorntailOnGroundBelow(new java.awt.Point(71, 260));
    rm.changeMusic("Bgm14/HonTale");
    eim.restartEventTimer(60 * 60000);
    rm.mapMessage(6, "From the depths of his cave, here comes Horntail!");
}
