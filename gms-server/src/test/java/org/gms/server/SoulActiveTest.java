package org.gms.server;

import org.gms.client.Character;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.net.server.PlayerCoolDownValueHolder;
import org.gms.net.server.channel.handlers.SoulRequest;
import org.gms.util.I18nUtil;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SoulActiveTest {
    private static Equip attach(int id) {
        Equip eq = new Equip(1302248,(short)-11);
        eq.setExpiration(-1L);
        eq.setSoulEnchanter(2590004);
        assertTrue(SoulRules.attach(eq,id,new Random(282)));
        return eq;
    }

    @Test void statusReportsPassiveChargeCooldownAndInvalidBinding() {
        var chr = mock(Character.class);
        var inv = mock(Inventory.class);
        var passive = attach(2591001);
        var active = attach(2591000);
        when(chr.getInventory(InventoryType.EQUIPPED)).thenReturn(inv);
        when(inv.getItem((short)-11)).thenReturn(passive, active);
        when(chr.getSoulCharge()).thenReturn(120, 120, 200, 200);
        try (var items = mockStatic(ItemInformationProvider.class);
             var i18n = mockStatic(I18nUtil.class, call -> call.getArgument(0))) {
            var templates = mock(ItemInformationProvider.class);
            items.when(ItemInformationProvider::getInstance).thenReturn(templates);
            when(templates.getEquipStats(active.getItemId())).thenReturn(Map.of("reqLevel", 75));
            SoulRequest.status(chr);
            verify(chr).dropMessage(5, "soul.status.passive");
            SoulRequest.status(chr);
            verify(chr).dropMessage(5, "soul.status.cost soul.status.short");
            SoulRequest.status(chr);
            verify(chr).dropMessage(5, "soul.status.cost soul.status.ready");
            when(chr.getAllCooldowns()).thenReturn(java.util.List.of(
                    new PlayerCoolDownValueHolder(active.getSoulSkill(), System.currentTimeMillis(), 60000)));
            SoulRequest.status(chr);
            verify(chr).dropMessage(5, "soul.status.cost soul.status.remaining");
            active.setSoulSkill(80001805);
            SoulRequest.status(chr);
            verify(chr).dropMessage(5, "soul.status.invalid");
        }
    }

    @Test void passiveAndSocketCannotSpendAndOldWireSurvivesReload() {
        var e = attach(2591001);
        assertEquals(2, SoulRules.wire(e));
        assertEquals(0, e.getSoulSkill());
        assertTrue(SoulRules.equippedSocket(e, 1));
        assertNotNull(SoulRules.binding(e));
        assertNull(SoulActive.equipped(e, 1));
        e.setSoulSkill(80001805);
        assertFalse(SoulRules.equippedSocket(e, 1));
        e.setSoulSkill(0);
        e.setSoulOption(163);
        assertFalse(SoulRules.equippedSocket(e, 1));
        e.setSoul(0);
        assertFalse(SoulRules.equippedSocket(e, 1));
        e.setSoulOption(0);
        assertTrue(SoulRules.equippedSocket(e, 1));
        assertNull(SoulActive.equipped(e, 1));

        var first = attach(2591155);
        var copy = new Equip(first.getItemId(), (short)-11);
        copy.setSoul(2591155);
        copy.setSoulSkill(first.getSoulSkill());
        copy.setSoulOption(first.getSoulOption());
        copy.setSoulEnchanter(first.getSoulEnchanter());
        assertSame(SoulActive.equipped(first, 1), SoulActive.equipped(copy, 1));
        copy.setSoulOption(32001);
        assertNull(SoulActive.equipped(copy, 1));
        copy.setSoulOption(first.getSoulOption());
        copy.setPosition((short)-111);
        assertNull(SoulActive.equipped(copy, 1));
        copy.setPosition((short)-11);
        copy.setSoulEnchanter(2590016);
        assertNull(SoulActive.equipped(copy, 1));
        copy.setSoulEnchanter(1);
        assertNull(SoulActive.equipped(copy, 1));
    }

    @Test void onlyEligibleMainWeaponCanChargeAndOldApiCannotSpendNewCharges() {
        var chr = mock(Character.class);
        var inventory = mock(Inventory.class);
        var mob = mock(Monster.class);
        var stats = mock(MonsterStats.class);
        var weapon = attach(2591001);
        var active = attach(2591000);
        when(chr.isAlive()).thenReturn(true);
        when(chr.getInventory(InventoryType.EQUIPPED)).thenReturn(inventory);
        when(inventory.getItem((short)-11)).thenReturn(weapon);
        when(mob.getStats()).thenReturn(stats);
        when(chr.getSoulCharge()).thenReturn(40, 50, 50, 70, 1000);
        try (var items = mockStatic(ItemInformationProvider.class)) {
            var templates = mock(ItemInformationProvider.class);
            items.when(ItemInformationProvider::getInstance).thenReturn(templates);
            when(templates.getEquipStats(weapon.getItemId())).thenReturn(Map.of("reqLevel", 75));
            SoulWeaponService.chargeOnMobKill(chr, mob);
            when(stats.isBoss()).thenReturn(true);
            SoulWeaponService.chargeOnMobKill(chr, mob);
            SoulWeaponService.chargeOnMobKill(chr, mob);
            verify(chr).gainSoulCharge(10);
            verify(chr).gainSoulCharge(20);
            verify(chr).reapplyLocalStats();
            when(templates.getEquipStats(weapon.getItemId())).thenReturn(Map.of("reqLevel", 75, "cash", 1));
            assertFalse(SoulRules.usable(weapon, 1));
            when(templates.getEquipStats(weapon.getItemId())).thenReturn(Map.of("reqLevel", 74));
            assertFalse(SoulRules.usable(weapon, 1));
            when(templates.getEquipStats(weapon.getItemId())).thenReturn(Map.of("reqLevel", 75));
            weapon.setExpiration(1L);
            when(chr.getSoulCharge()).thenReturn(100);
            SoulWeaponService.chargeOnMobKill(chr, mob);
            when(inventory.getItem((short)-11)).thenReturn(active, weapon);
            SoulWeaponService.chargeOnMobKill(chr, mob);
            verify(chr, times(2)).gainSoulCharge(anyInt());
            when(chr.getSoulCharge()).thenReturn(1000);
            when(inventory.getItem((short)-11)).thenReturn(active);
            assertEquals(0, SoulWeaponService.castSoulSkill(chr));
            verify(chr, never()).tryConsumeSoul(anyInt());
        }
    }

    @Test void everyGrantedSkillIsBackedByAnActiveRule() {
        int mapped=0, passive=0;
        Set<Integer> ids = new HashSet<>(), summons = new HashSet<>();
        for (int id=2591000;id<2592000;id++) {
            var marble = SoulRules.marble(id);
            if (marble == null) continue;
            var rule = SoulActive.equipped(attach(id),1);
            if (marble.skill()==0) {
                assertNull(rule);
                passive++;
                continue;
            }
            assertNotNull(rule, Integer.toString(id));
            assertEquals(marble.skill(),rule.id());
            assertTrue(rule.cost()>0 && rule.cost()<=1000 && rule.cooldown()>0);
            ids.add(rule.id());
            if (rule.summon()) summons.add(rule.id());
            mapped++;
        }
        assertEquals(457,mapped);
        assertEquals(1,passive);
        assertEquals(22,ids.size());
        assertEquals(Set.of(80001269,80001696,80001697,80001804,80011338),summons);
    }

    @Test void fixedMarbleStatsTakePrecedenceOverTheSharedPotentialBand() {
        int[] ids = {2591050,2591053,2591054,2591187,2591192,2591301,2591308,2591352};
        String[] keys = {"watk","ignorePdr","bossDamage","str","mp","all","int","int"};
        int[] values = {3,5,5,4,180,10,20,20};
        for (int i = 0; i < ids.length; i++) {
            var eq = attach(ids[i]);
            for (int roll : new int[]{32001,32042,32052}) {
                if (SoulRules.marble(ids[i]).option() == 0) eq.setSoulOption(roll);
                var stat = SoulRules.option(eq);
                assertEquals(keys[i], stat.key());
                assertEquals(values[i], stat.value());
                assertEquals(eq.getSoulOption(), stat.id());
            }
        }
        assertEquals("damage", SoulRules.option(60009,100).key());
    }

    @Test void everyMarbleSurvivesCopyAndReloadButRejectsMixedFields() {
        int total = 0, fixed = 0, random = 0;
        var rng = new Random(282);
        for (int id = 2591000; id < 2592000; ++id) {
            var entry = SoulRules.marble(id);
            var inventory = new Equip(1302248, (short) 3);
            inventory.setExpiration(-1);
            String label = Integer.toString(id);
            assertFalse(SoulRules.attach(inventory, id, rng), label);
            assertEquals(SoulWeaponService.RESULT_OK, SoulWeaponService.applyScroll(inventory, 2590008), label);
            assertEquals(SoulRules.SOCKET_ONLY, SoulRules.wire(inventory), label);
            if (entry == null) {
                assertFalse(SoulRules.attach(inventory, id, rng), label);
                assertEquals(SoulRules.SOCKET_ONLY, SoulRules.wire(inventory), label);
                continue;
            }
            assertTrue(SoulRules.attach(inventory, id, rng), label);
            assertEquals(id - 2590999, SoulRules.wire(inventory), label);
            assertEquals(entry.skill(), inventory.getSoulSkill(), label);
            assertNull(SoulActive.equipped(inventory, 0), label);
            int option = inventory.getSoulOption();
            if (entry.option() == 0) {
                assertTrue(option > 0, label);
                random++;
            } else {
                assertEquals(entry.option(), option, label);
                fixed++;
            }
            for (int band = 1; band <= 25; ++band) {
                var low = SoulRules.option(option, (band - 1) * 10 + 1);
                assertNotNull(low, label);
                assertEquals(low, SoulRules.option(option, band * 10), label);
            }
            Equip copy = (Equip) inventory.copy();
            var main = new Equip(copy.getItemId(), (short) -11);
            main.setExpiration(-1);
            main.setSoul(copy.getSoul());
            main.setSoulEnchanter(copy.getSoulEnchanter());
            main.setSoulOption(copy.getSoulOption());
            main.setSoulSkill(copy.getSoulSkill());
            assertSame(entry, SoulRules.binding(main), label);
            assertTrue(SoulRules.equippedSocket(main, 0), label);
            assertSame(SoulActive.rule(entry.skill()), SoulActive.equipped(main, 0), label);
            main.setSoulSkill(1);
            assertFalse(SoulRules.equippedSocket(main, 0), label);
            main.setSoulSkill(entry.skill());
            main.setSoulOption(0);
            assertFalse(SoulRules.equippedSocket(main, 0), label);
            main.setSoulOption(option);
            main.setSoul(id); // the old database stored a truncated item id
            assertSame(entry, SoulRules.binding(main), label);
            assertEquals(id - 2590999, SoulRules.wire(main), label);
            main.setPosition((short) -111);
            assertFalse(SoulRules.equippedSocket(main, 0), label);
            ++total;
        }
        assertEquals(458, total);
        assertEquals(397, fixed);
        assertEquals(61, random);
    }

    @Test void costAndCooldownComeFromThisMarble() {
        var mu=SoulActive.equipped(attach(2591008),100);
        assertEquals(250,mu.cost());
        assertEquals(120,mu.cooldown());
        assertEquals(10,mu.seconds());
        var rock=SoulActive.rule(80001804);
        assertEquals(30,rock.seconds());
        assertEquals(1200,rock.summonDelay());
        assertEquals(300,rock.damage());
        assertEquals(5,rock.targets());
        assertEquals(840,SoulActive.rule(80011338).summonDelay());
        assertEquals(100,SoulActive.rule(80001684).cost());
    }

    @Test void expiredSocketOnlyOrMismatchedWeaponsCannotCast() {
        Equip eq=attach(2591008);
        eq.setExpiration(500);
        assertNotNull(SoulActive.equipped(eq,499));
        assertNull(SoulActive.equipped(eq,500));
        eq.setSoulSkill(80001804);
        assertNull(SoulActive.equipped(eq,499));
        eq.setSoulSkill(80001805);
        eq.setSoulEnchanter(0);
        assertNull(SoulActive.equipped(eq,499));
        assertNull(SoulActive.equipped(null,499));
    }

    @Test void areaIsMirroredOnlyOnTheHorizontalAxis() {
        var r=SoulActive.rule(80001800);
        assertTrue(r.contains(-316,-145,true));
        assertTrue(r.contains(134,3,false));
        assertFalse(r.contains(-316,-145,false));
        assertFalse(r.contains(-317,-145,true));
        assertFalse(r.contains(134,4,false));
        assertEquals(500,SoulActive.rule(80001274).dot());
        assertEquals(100,SoulActive.rule(80001799).ignoreDefense());
    }

    @Test void lotusChecksBothLegacyRangesWithoutTrustingForeignSkills() {
        for (int id : new int[]{2591419,2591426,2591427,2591460,2591467}) {
            var e=attach(id);
            int skill = id == 2591427 ? 80001697 : 80001696;
            assertEquals(skill,e.getSoulSkill());
            var rule=SoulActive.equipped(e,1);
            assertEquals(120,rule.seconds());
            assertEquals(250,rule.cost());
            assertEquals(180,rule.cooldown());
            assertEquals(skill==80001697 ? 10 : 8,rule.targets());
            assertEquals(skill==80001697 ? 1800 : 1500,rule.damage());
            e.setSoulSkill(id<2591460 ? 80001684 : 80011173);
            assertSame(rule,SoulActive.equipped(e,1));
            e.setSoulSkill(id<2591460 ? 80011173 : 80001684);
            assertNull(SoulActive.equipped(e,1));
        }
    }
}
