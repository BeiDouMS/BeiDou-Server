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

function hit() {
    var mapObj = rm.getReactor().getMap();
    if (mapObj == null || mapObj.getId() != 270050100) return;
    var eim = mapObj.getEventInstance();
    if (eim == null || eim.isEventDisposed() || eim.isEventCleared() || eim.getTimeLeft() <= 0
            || eim.getIntProperty("stage") != 5 || eim.getProperty("pbDone5") == null
            || mapObj.countMonster(8820002, 8820006) != 0 || mapObj.getMonsterById(8820000) == null) return;
    if (eim.setProperty("pbReleased", "1", true) == null) mapObj.killMonster(8820000);
}

function act() {}