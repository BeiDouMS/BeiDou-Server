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
import org.gms.server.TimerManager;
import org.gms.server.maps.MapleMap;
import org.gms.util.PacketCreator;

import java.util.concurrent.ScheduledFuture;

/** Both lanes share the same session and finish at exactly the same instant. */
public class Snowball {
    private final MapleMap map;
    private final int team;
    private final Event round;
    // The three flags and finish line in 109060000.img, in server progress units and map pixels.
    private static final int[] PROGRESS = {0, 45, 290, 560, 900};
    private static final int[] FLAGS = {400, 610, 1350, 2430, 3425};
    private int position;
    private int hits = 3;
    private int snowmanhp = 7500;
    private boolean hittable;
    private ScheduledFuture<?> revive;

    public Snowball(int team, MapleMap map) {
        this.map = map;
        this.team = team;
        this.round = map.getChannelServer().getEvent();
    }

    public void startEvent() {
        if (round == null || round.phase() != Event.Phase.PLAYING || hittable) return;
        Snowball zero = map.getSnowball(0);
        Snowball one = map.getSnowball(1);
        if (zero == null || one == null) throw new IllegalStateException("Missing snowball");
        zero.hittable = one.hittable = true;
        map.broadcastMessage(PacketCreator.rollSnowBall(false, 1, zero, one));
        map.broadcastMessage(PacketCreator.getClock(600));
        round.later(600000, this::finishRace);
    }

    private void finishRace() {
        if (!hittable) return;
        Snowball zero = map.getSnowball(0);
        Snowball one = map.getSnowball(1);
        zero.hittable = one.hittable = false;
        int winning = zero.position == one.position ? -1 : zero.position > one.position ? 0 : 1;
        if (winning >= 0) map.broadcastMessage(PacketCreator.rollSnowBall(false, winning == 0 ? 3 : 4, zero, one));
        round.later(10000, () -> ChannelEvents.teamResult(map.getChannelServer(), round, winning));
    }

    static int ballX(int progress) {
        if (progress <= 0) return FLAGS[0];
        for (int i = 1; i < PROGRESS.length; i++) {
            if (progress <= PROGRESS[i]) {
                int delta = (progress - PROGRESS[i - 1]) * (FLAGS[i] - FLAGS[i - 1]);
                return FLAGS[i - 1] + delta / (PROGRESS[i] - PROGRESS[i - 1]);
            }
        }
        return FLAGS[FLAGS.length - 1];
    }

    private boolean inRange(Character p, int what) {
        var foot = p.getPosition();
        int x = what < 2 ? ballX(position) : -440;
        int y = team == 0 ? 155 : -84;
        // Allow a small margin over the client's 190 x 140 range for movement between packets.
        return foot != null && Math.abs((long) foot.x - x) <= 215 && Math.abs((long) foot.y - y) <= 165;
    }

    void stop() {
        hittable = false;
        if (revive != null) revive.cancel(false);
        if (map.getSnowball(team) == this) map.setSnowball(team, null);
    }

    public boolean isHittable() { return hittable; }
    public int getPosition() { return position; }
    public int getSnowmanHP() { return snowmanhp; }

    public void hit(Character player, int what, long now) {
        if (round == null || what < 0 || what > 3 || what % 2 != team) return;
        synchronized (round.lifecycle) {
            Snowball other = map.getSnowball(1 - team);
            if (!hittable || other == null || player.getMap() != map || map.getSnowball(team) != this
                    || !round.competing(player) || round.team(player.getId()) != team
                    || now - player.getLastSnowballAttack() < 500 || !inRange(player, what)) return;
            if (what < 2 && snowmanhp <= 0 || what >= 2 && other.snowmanhp <= 0) return;
            player.setLastSnowballAttack(now);
            int damage = what < 2 ? 10 : Math.random() < 0.03 ? 45 : 15;
            if (what < 2) {
                if (--hits == 0) {
                    hits = 3;
                    position = Math.min(900, position + 1);
                    if (position == 45) other.message(1);
                    if (position == 290) other.message(2);
                    if (position == 560) other.message(3);
                    roll(0);
                    roll(1);
                }
            } else {
                other.snowmanhp = Math.max(0, other.snowmanhp - damage);
                if (other.snowmanhp == 0) {
                    other.message(4);
                    other.revive = TimerManager.getInstance().schedule(() -> {
                        synchronized (round.lifecycle) {
                            if (other.hittable && map.getSnowball(other.team) == other && round.phase() == Event.Phase.PLAYING) {
                                other.snowmanhp = 7500;
                                other.message(5);
                                roll(1);
                            }
                        }
                    }, 10000);
                }
                roll(1);
            }
            map.broadcastMessage(PacketCreator.hitSnowBall(what, damage));
            if (position >= 900) finishRace();
        }
    }

    private void roll(int state) {
        map.broadcastMessage(PacketCreator.rollSnowBall(false, state, map.getSnowball(0), map.getSnowball(1)));
    }

    private void message(int message) {
        for (Character p : round.players()) {
            if (round.competing(p) && p.getTeam() == team) p.sendPacket(PacketCreator.snowballMessage(team, message));
        }
    }
}
