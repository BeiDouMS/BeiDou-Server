package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.client.status.MonsterStatus;
import org.gms.client.status.MonsterStatusEffect;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.server.life.Element;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;

import java.awt.Point;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** One runtime per character. Only the equipped marble grants a level-one skill.
 * A delayed hit is bound to a specific field visit, weapon instance and living owner. */
public final class SoulActive {
    public record Rule(int id, int cost, int cooldown, int damage, int targets, int seconds,
                       int dot, int interval, int ticksFor, int left, int top, int right, int bottom,
                       int summonDelay, int critical, int ignoreDefense) {
        public boolean contains(int dx, int dy, boolean facingLeft) {
            int x = facingLeft ? dx : -dx;
            return x >= left && x <= right && dy >= top && dy <= bottom;
        }
        public boolean summon() { return summonDelay > 0; }
    }
    private static final Map<Integer,Rule> RULES = read();
    public static Rule rule(int id) { return RULES.get(id); }

    private static Map<Integer,Rule> read() {
        Map<Integer,Rule> all = new HashMap<>();
        try (var in = new BufferedReader(new InputStreamReader(
                SoulActive.class.getResourceAsStream("/soul282/active.tsv"), StandardCharsets.UTF_8))) {
            for (String s : in.lines().toList()) {
                if (s.isBlank() || s.startsWith("#")) continue;
                String[] f = s.split("\t");
                int[] a = new int[16];
                for (int i=0;i<a.length;i++) a[i] = Integer.parseInt(f[i]);
                var r = new Rule(a[0],a[1],a[2],a[3],a[4],a[5],a[6],a[7],a[8],a[9],a[10],a[11],a[12],a[13],a[14],a[15]);
                if (r.cost <= 0 || r.cooldown <= 0 || r.targets > 15 || all.put(r.id,r) != null)
                    throw new IllegalArgumentException(s);
            }
        } catch (Exception ex) { throw new ExceptionInInitializerError(ex); }
        return Map.copyOf(all);
    }

    public enum Payment { OK, INVALID, COOLING, INSUFFICIENT }

    private record Cast(Character owner, MapleMap field, Equip weapon, Rule rule, long epoch, long end) {}
    private final AtomicLong epoch = new AtomicLong();
    private final Consumer<Character> onActivation;
    private volatile long mugongUntil;
    private final AtomicReference<Cast> companion = new AtomicReference<>();

    public SoulActive() {
        this(owner -> {});
    }

    /** Notify optional skill listeners only after the cast has been committed and installed. */
    public SoulActive(Consumer<Character> onActivation) {
        this.onActivation = onActivation;
    }

    public int attackPercent() { return System.currentTimeMillis() < mugongUntil ? 25 : 0; }

    public boolean current(long token) { return epoch.get() == token; }

    public void clear(Character chr) {
        Cast prior;
        boolean buff;
        synchronized (this) {
            epoch.incrementAndGet();
            prior = companion.getAndSet(null);
            buff = mugongUntil != 0;
            mugongUntil = 0;
        }
        if (prior != null && chr.getMap() == prior.field)
            visual(chr, prior.field, prior.rule, 3, List.of());
        if (buff) {
            if (chr.getMap() != null) visual(chr,chr.getMap(),RULES.get(80001805),3,List.of());
            chr.reapplyLocalStats();
        }
    }

    public void unequipped(Character chr) {
        boolean buff;
        synchronized (this) {
            epoch.incrementAndGet();
            buff = mugongUntil != 0;
            mugongUntil = 0;
        }
        if (buff) {
            TimerManager.getInstance().schedule(() -> {
                if (chr.getMap() != null && mugongUntil == 0)
                    visual(chr,chr.getMap(),RULES.get(80001805),3,List.of());
            },1);
        }
        // The next scheduled pulse dismisses the old companion outside the stat lock.
    }

    public static Rule equipped(Equip weapon, long now) {
        if (!SoulRules.equippedSocket(weapon, now)) return null;
        var marble = SoulRules.binding(weapon);
        return marble == null || marble.skill() == 0 ? null : RULES.get(marble.skill());
    }

    private boolean valid(Cast cast) {
        return (!cast.rule.summon() || companion.get() == cast) && validOwner(cast);
    }

    private synchronized boolean install(Cast cast) {
        if (!current(cast.epoch)) return false;
        if (cast.rule.summon()) companion.set(cast);
        if (cast.rule.id == 80001805) mugongUntil = cast.end;
        return true;
    }

    private boolean validOwner(Cast cast) {
        Character c = cast.owner;
        return current(cast.epoch) && c.isAlive() && !c.isChangingMaps()
                && c.getMap() == cast.field && c.getClient() != null
                && cast.field.getCharacterById(c.getId()) == c
                && c.getInventory(InventoryType.EQUIPPED).getItem((short)-11) == cast.weapon
                && equipped(cast.weapon,System.currentTimeMillis()) == cast.rule;
    }

    /** Called under the existing per-client operation lock. The packet supplies no skill, cost or damage. */
    public void use(Character c) {
        long token = epoch.get();
        var field = c.getMap();
        if (field == null || !c.isAlive() || c.isChangingMaps() || field.getCharacterById(c.getId()) != c) return;
        if (!(c.getInventory(InventoryType.EQUIPPED).getItem((short)-11) instanceof Equip e)) return;
        long now = System.currentTimeMillis();
        Rule r = SoulRules.usable(e, now) ? equipped(e, now) : null;
        Payment paid = r == null ? Payment.INVALID : c.payForSoul(field,e,r,token);
        if (paid != Payment.OK) {
            switch (paid) {
                case COOLING -> c.dropMessage(5,I18nUtil.getMessage("soul.active.cooling"));
                case INSUFFICIENT -> c.dropMessage(5,I18nUtil.getMessage("soul.active.charge",r.cost,c.getSoulCharge()));
                default -> c.dropMessage(5,I18nUtil.getMessage("soul.active.unavailable"));
            }
            return;
        }
        Cast cast = new Cast(c,field,e,r,token,System.currentTimeMillis()+r.seconds*1000L);
        // A committed cooldown and charge belong to the character, even if a
        // concurrent warp invalidates the field effects immediately afterwards.
        c.sendPacket(PacketCreator.skillCooldown(r.id,r.cooldown));
        boolean installed = validOwner(cast) && install(cast);
        if (installed && r.id == 80001805) {
            TimerManager.getInstance().schedule(() -> {
                if (mugongUntil == cast.end) {
                    mugongUntil = 0;
                    c.reapplyLocalStats();
                }
            },r.seconds*1000L);
        }
        c.reapplyLocalStats();
        if (!installed || !valid(cast)) {
            if (r.summon()) companion.compareAndSet(cast, null);
            return;
        }
        onActivation.accept(c);
        if (r.summon()) {
            visual(c,cast.field,r,1,List.of());
            later(cast);
        } else if (r.targets > 0) strike(cast);
        else visual(c,cast.field,r,0,List.of());
    }

    private void later(Cast cast) {
        TimerManager.getInstance().schedule(() -> {
            if (!valid(cast) || System.currentTimeMillis() >= cast.end) {
                // A delayed pulse must not cancel a newer cast of the same skill.
                if (companion.compareAndSet(cast, null)) {
                    if (cast.owner.getMap() == cast.field) visual(cast.owner,cast.field,cast.rule,3,List.of());
                }
                return;
            }
            strike(cast);
            later(cast);
        },cast.rule.summonDelay);
    }

    private void strike(Cast cast) {
        if (!valid(cast)) return;
        var c = cast.owner;
        var r = cast.rule;
        Point origin = new Point(c.getPosition());
        boolean left = c.isFacingLeft();
        var hits = new ArrayList<Point>();
        boolean statusOnly = r.damage == 0;
        // These imported skills do not have 083 Skill templates. The regular monster
        // status service needs only the source id and element for SPEED and STUN.
        Skill source = null;
        if (r.id == 80001321 || r.id == 80001282 || r.id == 80001684) {
            source = new Skill(r.id);
            source.setElement(Element.NEUTRAL);
        }
        var mobs = cast.field.getAllMonsters().stream()
                .filter(m -> m.isAlive() && !m.isFake() && !m.isSealedForDamage() && !m.getStats().isFriendly())
                .filter(m -> !statusOnly || !m.isBoss())
                .filter(m -> cast.field.getMonsterByOid(m.getObjectId()) == m)
                .filter(m -> r.contains(m.getPosition().x-origin.x,m.getPosition().y-origin.y,left))
                .sorted(Comparator.comparingDouble(m -> m.getPosition().distanceSq(origin)))
                .limit(r.targets).toList();
        for (var m : mobs) {
            if (!valid(cast)) break;
            Point at = new Point(m.getPosition());
            if (!statusOnly) {
                if (!hit(cast,m,r.damage)) continue;
                hits.add(at);
            }
            // A kill can remove the target or move its owner to the next field.
            if (!valid(cast)) return;
            if (!m.isAlive() || cast.field.getMonsterByOid(m.getObjectId()) != m) continue;
            if (r.dot > 0) dot(cast,m,r.ticksFor);
            if (source != null && !m.isBoss()) {
                Map<MonsterStatus,Integer> debuff = r.id == 80001321
                        ? Map.of(MonsterStatus.SPEED,-80) : Map.of(MonsterStatus.STUN,1);
                boolean applied = m.applyStatus(c, new MonsterStatusEffect(debuff, source, null, false),
                        false, r.seconds * 1000L);
                if (statusOnly && applied) hits.add(at);
            }
        }
        if (valid(cast) && (!r.summon() || !hits.isEmpty())) {
            visual(c, cast.field, r, r.summon() ? 2 : 0, hits, left, origin);
        }
    }

    private void dot(Cast cast, Monster m, int remaining) {
        Rule r = cast.rule;
        if (r.interval <= 0 || remaining < r.interval) return;
        TimerManager.getInstance().schedule(() -> {
            if (!valid(cast) || !m.isAlive() || cast.field.getMonsterByOid(m.getObjectId()) != m) return;
            hit(cast,m,r.dot);
            dot(cast,m,remaining-r.interval);
        },r.interval*1000L);
    }

    private boolean hit(Cast cast, Monster m, int percent) {
        Character c = cast.owner;
        boolean magic = c.getJobStyle() == Job.MAGICIAN;
        if (m.isBuffed(magic ? MonsterStatus.MAGIC_IMMUNITY : MonsterStatus.WEAPON_IMMUNITY)
                || m.isBuffed(magic ? MonsterStatus.MAGIC_REFLECT : MonsterStatus.WEAPON_REFLECT)) return false;
        int base = magic ? c.calculateMaxBaseMagicDamage(c.getTotalMagic()) : c.calculateMaxBaseDamage(c.getTotalWatk());
        int defense = magic ? m.getStats().getMDDamage() : m.getStats().getPDDamage();
        long raw = Math.max(1L,base) * percent / 100;
        if (cast.rule.critical > 0 && ThreadLocalRandom.current().nextInt(100) < cast.rule.critical) raw += raw/2;
        long damage = Math.max(1L,raw - Math.max(0,defense) * (100L-cast.rule.ignoreDefense)/100);
        if (!valid(cast) || !m.isAlive() || m.isSealedForDamage()) return false;
        // The field handles boss protection and caps damage to remaining HP.
        // Emit only the committed amount, before a lethal hit removes the monster.
        var result = cast.field.hitMonsterWithFeedback(c, m, damage, applied ->
                cast.field.broadcastMessage(PacketCreator.damageMonster(m.getObjectId(), applied, c.getDamageSkin())));
        return result.damage() > 0;
    }

    // 0 cast, 1 summon, 2 attack, 3 dismiss. Position snapshots also cover lethal hits.
    private static void visual(Character c, MapleMap field, Rule r, int kind, List<Point> hits) {
        visual(c, field, r, kind, hits, c.isFacingLeft(), c.getPosition());
    }

    private static void visual(Character c, MapleMap field, Rule r, int kind, List<Point> hits,
                               boolean left, Point origin) {
        OutPacket out = OutPacket.create(SendOpcode.SOUL_VISUAL);
        out.writeInt(c.getId());
        out.writeInt(r.id);
        out.writeByte(kind);
        out.writeBool(left);
        out.writePos(origin);
        out.writeShort(r.seconds);
        out.writeByte(hits.size());
        for (Point p : hits) out.writePos(p);
        field.broadcastMessage(out);
    }
}
