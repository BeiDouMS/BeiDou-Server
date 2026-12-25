package org.gms.server.artisan;

import org.gms.client.Character;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.server.artisan.ArtisanLedger.Hunt;
import org.gms.server.life.Monster;

import java.time.Instant;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** 每场独立计时，不依赖可关的伤害排行。只在原事件确认胜利后记一次个人结算。 */
public final class ArtisanRun {
    private static final long HALF_MINUTE = 30_000_000_000L;
    private final Hunt hunt;
    private final Map<Integer,Participation> party = new HashMap<>();
    private long start;
    private boolean started, finished;

    private static final class Participation {
        long entered, online, first, last;
        boolean present, active;
    }

    public ArtisanRun(String name) { hunt=Hunt.forScript(name); }

    // 首入时锁定，退出换目标再进也不能临时追货。只有五场读取材料账本。
    private final Map<Integer,Boolean> targets = new HashMap<>();

    public void capture(Character chr) {
        if (hunt==null || !ArtisanWorkshop.enabled()) return;
        int id=chr.getId();
        synchronized (this) {
            if (targets.containsKey(id)) return;
        }
        boolean chosen=ArtisanWorkshop.selected(chr,hunt);
        synchronized (this) { targets.putIfAbsent(id,chosen); }
    }

    synchronized boolean lockedFor(int id) { return Boolean.TRUE.equals(targets.get(id)); }

    public void enter(int id) {
        if (hunt!=null) join(id,System.nanoTime());
    }

    synchronized void join(int id, long now) {
        if (finished || (started && !party.containsKey(id))) return;
        Participation p=party.computeIfAbsent(id, ignored->new Participation());
        if (!p.present) {
            p.present=true;
            p.entered=now;
        }
    }

    public void exit(int id) {
        if (hunt!=null) leave(id,System.nanoTime());
    }

    synchronized void leave(int id,long now) {
        var p=party.get(id);
        if (p==null || !p.present) return;
        if (started) p.online+=now-p.entered;
        p.present=false;
    }

    public void hit(Character chr, int mapId, int mobId, long amount) {
        if (hunt==null || chr==null || mapId!=hunt.map || amount<=0) return;
        boolean form=(hunt==Hunt.H12 && (mobId==8900101 || mobId==8900102))
                || (hunt==Hunt.H13 && mobId>=8920101 && mobId<=8920103);
        if (mobId==hunt.monster || form) contribute(chr.getId(),System.nanoTime());
    }

    public synchronized void support(int id,int mapId) {
        if (hunt!=null && hunt.map==mapId && started) contribute(id,System.nanoTime());
    }

    synchronized void contribute(int id,long now) {
        var p=party.get(id);
        if (finished || p==null || !p.present) return;
        if (!started) {
            started=true;
            start=now;
            party.values().removeIf(x->!x.present);
            for (var q:party.values()) q.entered=now;
        }
        if (!p.active) {
            p.first=now;
            p.active=true;
        }
        p.last=now;
    }

    synchronized Set<Integer> close(int map,int mob,boolean killed,boolean clearTransition,long now) {
        Set<Integer> qualified=new HashSet<>();
        if (finished || !started || hunt==null || !killed || !clearTransition
                || hunt.map!=map || hunt.monster!=mob) return qualified;
        finished=true;
        long length=now-start;
        for (var entry:party.entrySet()) {
            var p=entry.getValue();
            if (!p.present || !p.active || (p.online+now-p.entered)*5<length*3) continue;
            if (length>=HALF_MINUTE && (p.first-start>=length/2 || p.last-start<length/2)) continue;
            qualified.add(entry.getKey());
        }
        return qualified;
    }

    public void settle(EventInstanceManager event,Monster mob,boolean killed,boolean justCleared) {
        if (hunt==null || !justCleared || !killed || mob.getMap()==null || event.isEventDisposed()) return;
        long now=System.nanoTime();
        Instant at=Instant.now();
        var ids=close(mob.getMap().getId(),mob.getId(),true,true,now);
        if (ids.isEmpty()) return;
        // 先冻结整队资格，后续队员不因前一位的数据库延迟而被判离场。
        var team=new ArrayList<ArtisanWorkshop.Winner>();
        for (var chr:event.getPlayers()) {
            if (ids.remove(chr.getId()) && chr.isLoggedInWorld() && chr.getEventInstance()==event
                    && chr.getMap()==mob.getMap())
                team.add(new ArtisanWorkshop.Winner(chr,lockedFor(chr.getId())));
        }
        if (!team.isEmpty()) ArtisanWorkshop.clearTeam(team,hunt,at);
    }
}
