package org.gms.server;

import org.gms.client.inventory.Equip;
import org.gms.constants.inventory.ItemConstants;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

/** 282 的宝珠、灵魂技能和潜能是三种独立编号。只收录 XY 与 S9 均有实物模板的项目。 */
public final class SoulRules {
    private SoulRules() {}
    public static final int SOCKET_ONLY = 1001;
    public record Marble(int option, int skill, String name) {}
    private record Effect(String key, int[] levels) {}
    private static final Map<Integer, Marble> MARBLES = new HashMap<>();
    private static final Map<Integer, Effect> EFFECTS = new HashMap<>();
    private static final int[] RANDOM_POOL = {32001,32002,32003,32004,32005,32006,32011,32012,
            32041,32042,32043,32044,32045,32046,32051,32052};
    private static final Set<Integer> ANNIVERSARY_10 = Set.of(
            1212095, 1222089, 1232089, 1242095, 1302304, 1312179, 1322230,
            1332254, 1342094, 1362115, 1372201, 1382239, 1402229, 1412158,
            1422165, 1432194, 1442248, 1452232, 1462219, 1472241, 1482196,
            1492205, 1522118, 1532124, 1542107, 1254055, 1252092);
    private static final Set<Integer> ANNIVERSARY_11 = Set.of(
            1212117, 1222111, 1232111, 1242118, 1302336, 1312201, 1322253,
            1332277, 1342103, 1362137, 1372225, 1382263, 1402253, 1412180,
            1422187, 1432216, 1442270, 1452255, 1462241, 1472263, 1482218,
            1492233, 1522140, 1532146, 1252097, 1542116, 1254056, 1262037,
            1582028);

    static {
        read("effects", fields -> {
            int[] bands = new int[25];
            for (int i = 0; i < bands.length; i++) bands[i] = Integer.parseInt(fields[i+2]);
            EFFECTS.put(Integer.parseInt(fields[0]), new Effect(fields[1], bands));
        });
        read("marbles", fields -> {
            int option = Integer.parseInt(fields[1]);
            if (option != 0 && !EFFECTS.containsKey(option)) throw new IllegalStateException(fields[0]);
            MARBLES.put(Integer.parseInt(fields[0]), new Marble(option, Integer.parseInt(fields[2]), fields[3]));
        });
    }

    private static void read(String file, Consumer<String[]> fn) {
        var stream = SoulRules.class.getResourceAsStream("/soul282/" + file + ".tsv");
        if (stream == null) throw new IllegalStateException("Missing soul282/" + file);
        try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            reader.lines().filter(s -> !s.isBlank() && !s.startsWith("#")).forEach(s -> fn.accept(s.split("\\t")));
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    public static Marble marble(int id) { return MARBLES.get(id); }

    public static boolean acceptsScroll(int id, int weapon, int requiredLevel) {
        return acceptsScroll(id, weapon, requiredLevel, 0);
    }

    /** Only the six level-limited scrolls require all ordinary upgrade slots to be spent.
     * Check this before rolling for success. A later hammer must not remove an existing soul. */
    public static boolean acceptsScroll(int id, int weapon, int requiredLevel, int slots) {
        if (requiredLevel < 75 || !fitsWeapon(id, weapon)) return false;
        return switch (id) {
            case 2590000, 2590001, 2590002 -> slots == 0 && requiredLevel >= 120 && requiredLevel <= 135;
            case 2590003 -> slots == 0 && requiredLevel >= 100 && requiredLevel <= 140;
            case 2590011, 2590012 -> slots == 0 && requiredLevel >= 100 && requiredLevel <= 150;
            default -> true;
        };
    }

    private static boolean fitsWeapon(int id, int weapon) {
        if (!SoulWeaponService.isSoulScroll(id) || !ItemConstants.isWeapon(weapon)) return false;
        return switch (id) {
            case 2590016 -> ANNIVERSARY_10.contains(weapon);
            case 2590017 -> ANNIVERSARY_11.contains(weapon);
            default -> true;
        };
    }

    /** 旧库部分行写入的是 (short)2591xxx。封包仍用单个 short，空孔亦可见。 */
    public static int wire(Equip weapon) {
        int old = weapon.getSoul();
        if (old == 0 && weapon.getSoulEnchanter() > 0) return SOCKET_ONLY;
        int offset = old - (short) 2591000;
        if (offset >= 0 && offset < 1000) return offset + 1;
        return old;
    }

    private static boolean socket(Equip weapon, long now) {
        return weapon != null && fitsWeapon(weapon.getSoulEnchanter(), weapon.getItemId())
                && (weapon.getExpiration() == -1 || weapon.getExpiration() > now);
    }

    /** Legacy random options used a truncated item id and a synthetic skill 100..107.
     * Keep these bonuses, but never resolve them as a 282 active or vice versa. */
    static boolean legacy(Equip weapon) {
        if (weapon == null || weapon.getSoul() == 0) return false;
        int old = weapon.getSoul();
        boolean legacyId = old >= (short) 2591000 && old <= (short) 2591999
                || old == (short) 5062101 || old == (short) 5062113;
        var opt = SoulWeaponService.getOption(weapon.getSoulOption());
        return legacyId && opt != null && opt.skillId() == weapon.getSoulSkill();
    }

    /** Includes passive marbles. Only a documented Lotus migration may change the skill id. */
    public static Marble binding(Equip weapon) {
        if (weapon == null) return null;
        int item = 2590999 + wire(weapon);
        Marble m = marble(item);
        if (m == null) return null;
        int stored = weapon.getSoulSkill();
        if (stored != m.skill()
                && !(item >= 2591419 && item <= 2591427 && stored == 80001684)
                && !(item >= 2591460 && item <= 2591467 && stored == 80011173)) return null;
        int option = weapon.getSoulOption();
        if (m.option() != 0) return option == m.option() ? m : null;
        for (int roll : RANDOM_POOL) if (roll == option) return m;
        return null;
    }

    /** Cheap checks under the payment lock. An empty socket may gain charge, but cannot cast. */
    static boolean equippedSocket(Equip weapon, long now) {
        if (!socket(weapon, now) || weapon.getPosition() != -11) return false;
        if (wire(weapon) == SOCKET_ONLY)
            return weapon.getSoulOption() == 0 && weapon.getSoulSkill() == 0;
        return binding(weapon) != null || legacy(weapon);
    }

    public static boolean usable(Equip weapon, long now) {
        return equippedSocket(weapon, now) && weaponLevel(weapon) >= 75;
    }

    /** Both equipping and casting use the server template. Cash covers are never eligible. */
    public static int weaponLevel(Equip weapon) {
        if (weapon == null || !ItemConstants.isWeapon(weapon.getItemId())) return -1;
        var stats = ItemInformationProvider.getInstance().getEquipStats(weapon.getItemId());
        if (stats == null || stats.getOrDefault("cash", 0) != 0) return -1;
        return stats.getOrDefault("reqLevel", -1);
    }

    public static boolean attach(Equip weapon, int id, Random random) {
        Marble m = marble(id);
        if (m == null || !socket(weapon, System.currentTimeMillis())) return false;
        int option = m.option() != 0 ? m.option() : RANDOM_POOL[random.nextInt(RANDOM_POOL.length)];
        weapon.setSoulOption(option);
        weapon.setSoulSkill(m.skill());
        weapon.setSoul(1 + id - 2591000);
        return true;
    }

    public static SoulWeaponService.SoulOption option(int id, int level) {
        Effect e = EFFECTS.get(id);
        if (e == null) return SoulWeaponService.getOption(id);
        int band = Math.min(24, Math.max(0, (level - 1) / 10));
        return new SoulWeaponService.SoulOption(id, e.key(), e.levels()[band], 0);
    }

    // The item description specifies a fixed stat for these marbles. The
    // generic potential IDs are shared with other items and legacy random
    // rolls, so retain the stored key and resolve the effect by the marble.
    private record Fixed(String key, int value) {}
    private static Fixed fixed(int id) {
        return switch (id) {
            case 2591050, 2591129, 2591160, 2591176 -> new Fixed("watk", 3);
            case 2591051, 2591130, 2591161, 2591177 -> new Fixed("matk", 3);
            case 2591053, 2591063, 2591073 -> new Fixed("ignorePdr", 5);
            case 2591054, 2591064, 2591074 -> new Fixed("bossDamage", 5);
            case 2591059, 2591144, 2591337, 2591378 -> new Fixed("all", 12);
            case 2591079, 2591183, 2591260, 2591276, 2591292 -> new Fixed("all", 15);
            case 2591187, 2591203 -> new Fixed("str", 4);
            case 2591188, 2591204 -> new Fixed("dex", 4);
            case 2591189, 2591205 -> new Fixed("int", 4);
            case 2591190, 2591206 -> new Fixed("luk", 4);
            case 2591191, 2591207 -> new Fixed("hp", 180);
            case 2591192, 2591208 -> new Fixed("mp", 180);
            case 2591193, 2591209 -> new Fixed("all", 2);
            case 2591198, 2591214, 2591301, 2591310, 2591319, 2591328, 2591346, 2591354, 2591362, 2591370 -> new Fixed("all", 10);
            case 2591223, 2591239 -> new Fixed("mp", 300);
            case 2591298, 2591343 -> new Fixed("dex", 18);
            case 2591299, 2591344 -> new Fixed("int", 18);
            case 2591300, 2591345 -> new Fixed("luk", 18);
            case 2591302, 2591347 -> new Fixed("watk", 4);
            case 2591303, 2591348 -> new Fixed("matk", 4);
            case 2591304, 2591349 -> new Fixed("hp", 700);
            case 2591308, 2591352 -> new Fixed("int", 20);
            case 2591318, 2591361 -> new Fixed("luk", 20);
            case 2591325, 2591367 -> new Fixed("dex", 20);
            default -> null;
        };
    }

    public static SoulWeaponService.SoulOption option(Equip weapon) {
        var override = fixed(2590999 + wire(weapon));
        if (override != null && binding(weapon) != null)
            return new SoulWeaponService.SoulOption(weapon.getSoulOption(), override.key(), override.value(), 0);
        if (weapon.getSoulOption() < 100) return SoulWeaponService.getOption(weapon.getSoulOption());
        var stats = ItemInformationProvider.getInstance().getEquipStats(weapon.getItemId());
        return stats == null ? null : option(weapon.getSoulOption(), stats.getOrDefault("reqLevel", 1));
    }
}
