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

package org.gms.server.events.gm;

/**
 * @author kevintjuh93
 */
public class Event {
    private final int mapid;
    private final int capacity;
    private final java.util.Set<Integer> members = new java.util.HashSet<>();

    public Event(int mapid, int limit) {
        this.mapid = mapid;
        this.capacity = Math.max(0, limit);
    }

    /** 只在同一小游戏的多张场景之间保留名额。 */
    public boolean includes(int field) {
        return mapid == field
                || (mapid == 109060001 && field == 109060000)
                || (mapid >= 109030000 && mapid < 109050000 && field / 10000 == mapid / 10000);
    }

    public int getMapId() {
        return mapid;
    }

    public synchronized int getLimit() {
        return capacity - members.size();
    }

    /** 同一场次、同一角色只能占一个位置。返回剩余名额用于分队，-1 表示本次未获名额。 */
    public synchronized int reserve(int playerId) {
        if (playerId <= 0 || getLimit() <= 0 || !members.add(playerId)) return -1;
        return getLimit();
    }

    public synchronized boolean contains(int playerId) {
        return members.contains(playerId);
    }

    public synchronized boolean release(int playerId) {
        return members.remove(playerId);
    }
}
