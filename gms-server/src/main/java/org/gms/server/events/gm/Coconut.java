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

import org.gms.client.Character;
import org.gms.provider.Data;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.DataTool;
import org.gms.provider.wz.WZFiles;
import org.gms.server.maps.MapleMap;
import org.gms.util.PacketCreator;

import java.awt.Point;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @author kevintjuh93
 */
public class Coconut extends Event {
    private record Fruit(int x, int y) {}
    private static Map<Integer, Fruit> scenery;
    private final MapleMap map;
    private int MapleScore = 0;
    private int StoryScore = 0;
    private int countBombing = 80;
    private int countFalling = 401;
    private int countStopped = 20;
    private final Map<Integer, Coconuts> coconuts = new HashMap<>();
    private final Map<Integer, Long> lastAttacks = new HashMap<>();
    private long attackFrom;

    public Coconut(MapleMap map) {
        super(map.getId(), 0);
        this.map = map;
    }

    /** Ground truth is the numbered scenery, not object order or the map's layer index. */
    private static Map<Integer, Fruit> loadCoconuts(Data scene) {
        Map<Integer, Fruit> result = new HashMap<>();
        for (int layer = 0; scene != null && layer < 8; layer++) {
            Data objects = scene.getChildByPath(layer + "/obj");
            if (objects == null) continue;
            for (Data object : objects.getChildren()) {
                if (!"event".equals(DataTool.getString("oS", object, ""))
                        || !"sandBeach".equals(DataTool.getString("l0", object, ""))
                        || !"coconut".equals(DataTool.getString("l1", object, ""))) continue;
                int variant = DataTool.getIntConvert(object.getChildByPath("l2"), -1);
                if (variant < 0 || variant > 6) continue;
                String name = DataTool.getString("name", object, "");
                if (!name.matches("[0-9]{3}")) continue;
                int id = Integer.parseInt(name);
                int x = DataTool.getInt("x", object, Integer.MIN_VALUE);
                int y = DataTool.getInt("y", object, Integer.MIN_VALUE);
                if (id < 1 || id > 501 || x == Integer.MIN_VALUE || y == Integer.MIN_VALUE) continue;
                if (result.putIfAbsent(id, new Fruit(x, y)) != null)
                    throw new IllegalStateException("Duplicate coconut " + id);
            }
        }
        if (result.isEmpty()) throw new IllegalStateException("Missing coconut coordinates");
        return Map.copyOf(result);
    }

    // Constructing the data provider scans the directory. Cache only successful, immutable locations,
    // never the per-round hit counts and cooldowns.
    private static synchronized Map<Integer, Fruit> scenery() {
        if (scenery != null) return scenery;
        var source = DataProviderFactory.getDataProvider(WZFiles.MAP);
        Data scene = source.getData("Map/Map1/109080000.img");
        if (scene == null) scene = source.getData("109080000.img");
        scenery = loadCoconuts(scene);
        return scenery;
    }

    public void startEvent() {
        Event round = map.getChannelServer().getEvent();
        if (round == null || round.phase() != Phase.PLAYING || map.getCoconut() != this || !coconuts.isEmpty()) return;
        scenery().forEach((id, fruit) -> coconuts.put(id, new Coconuts(id, fruit.x(), fruit.y())));
        attackFrom = System.currentTimeMillis() + 5000;
        map.broadcastMessage(PacketCreator.hitCoconut(true, 0, 0));
        setCoconutsHittable(true);
        map.broadcastMessage(PacketCreator.getClock(300));
        round.later(300000, () -> {
            if (MapleScore == StoryScore) {
                map.broadcastMessage(PacketCreator.getClock(120));
                round.later(120000, () -> result(round));
            } else result(round);
        });
    }

    private void result(Event round) {
        setCoconutsHittable(false);
        int winning = MapleScore == StoryScore ? -1 : MapleScore > StoryScore ? 0 : 1;
        for (Character p : round.players()) {
            if (!round.competing(p)) continue;
            boolean won = round.team(p.getId()) == winning;
            p.sendPacket(PacketCreator.showEffect(won ? "event/coconut/victory" : "event/coconut/lose"));
            p.sendPacket(PacketCreator.playSound(won ? "Coconut/Victory" : "Coconut/Failed"));
        }
        round.later(12000, () -> ChannelEvents.teamResult(map.getChannelServer(), round, winning));
    }

    void stop() {
        setCoconutsHittable(false);
        if (map.getCoconut() == this) map.setCoconut(null);
    }

    public void hit(Character player, int id, long now) {
        Event round = player.channelActivity();
        if (round == null) return;
        synchronized (round.lifecycle) {
            if (now < attackFrom || !round.competing(player) || map.getCoconut() != this || player.getMap() != map
                    || round.team(player.getId()) != player.getTeam()) return;
            Coconuts nut = coconuts.get(id);
            Point pos = player.getPosition();
            if (nut == null || !nut.isHittable() || now < nut.getHitTime() || !nut.inRange(pos)
                    || now - lastAttacks.getOrDefault(player.getId(), 0L) < 350) return;
            lastAttacks.put(player.getId(), now);
            if (nut.getHits() <= 2 || Math.random() >= 0.4) {
                nut.hit(now);
                map.broadcastMessage(PacketCreator.hitCoconut(false, id, 1));
                return;
            }
            nut.setHittable(false);
            if (countStopped > 0 && (Math.random() < 0.01 || countBombing + countFalling == 0)) {
                countStopped--;
                // Remove spent fruit from target selection even when it did not earn a point.
                map.broadcastMessage(PacketCreator.hitCoconut(false, id, 3));
            } else if (countBombing > 0 && (Math.random() < 0.05 || countFalling == 0)) {
                countBombing--;
                map.broadcastMessage(PacketCreator.hitCoconut(false, id, 2));
            } else if (countFalling > 0) {
                countFalling--;
                map.broadcastMessage(PacketCreator.hitCoconut(false, id, 3));
                if (player.getTeam() == 0) MapleScore++; else StoryScore++;
                map.broadcastMessage(PacketCreator.coconutScore(MapleScore, StoryScore));
            }
        }
    }

    public int getMapleScore() {
        return MapleScore;
    }

    public int getStoryScore() {
        return StoryScore;
    }

    public void addMapleScore() {
        this.MapleScore += 1;
    }

    public void addStoryScore() {
        this.StoryScore += 1;
    }

    public int getBombings() {
        return countBombing;
    }

    public void bombCoconut() {
        countBombing--;
    }

    public int getFalling() {
        return countFalling;
    }

    public void fallCoconut() {
        countFalling--;
    }

    public int getStopped() {
        return countStopped;
    }

    public void stopCoconut() {
        countStopped--;
    }

    public Coconuts getCoconut(int id) {
        return coconuts.get(id);
    }

    public List<Coconuts> getAllCoconuts() {
        return List.copyOf(coconuts.values());
    }

    public void setCoconutsHittable(boolean hittable) {
        for (Coconuts nut : coconuts.values()) {
            nut.setHittable(hittable);
        }
    }
}
