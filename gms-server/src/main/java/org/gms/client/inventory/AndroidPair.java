package org.gms.client.inventory;

import org.gms.client.Character;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;

/** A paired appearance is derived from equipped items, never persisted separately. */
public record AndroidPair(int android, int heart) {
    // TMS 282 Character/Android info.grade. Keep local-only IDs on their installed grades.
    public static int grade(int id) {
        return switch (id) {
            case 1672000, 1672006, 1672008, 1672009, 1672017, 1672021, 1672029, 1672034, 1672035, 1672036,
                 1672037, 1672038, 1672039, 1672041, 1672042, 1672043, 1672044, 1672045, 1672046, 1672047,
                 1672056, 1672011, 1672012, 1672013, 1672014, 1672015, 1672016, 1672048, 1672049, 1672050,
                 1672051, 1672057, 1672059, 1672060, 1672061, 1672063, 1672064, 1672065, 1672067, 1672080,
                 1672096, 1672098, 1672100 -> 0;
            case 1662055, 1662056, 1662057, 1662058, 1672001, 1672088 -> 1;
            case 1672002 -> 2;
            case 1662000, 1662001, 1662004, 1662005, 1662007, 1662008, 1662009, 1662010, 1662013, 1662014,
                 1662015, 1662016, 1672003, 1672010, 1672018, 1672022, 1672023, 1672083 -> 3;
            case 1672004 -> 4;
            case 1672005, 1672007, 1672019, 1672020, 1672027, 1672028, 1672033, 1672040, 1672069, 1672073,
                 1672075, 1672076, 1672077, 1672078, 1672079, 1672081, 1672082, 1672085, 1672086, 1672089,
                 1672090, 1672091, 1672092, 1672093, 1672095, 1672099, 1672101 -> 5;
            case 1662002, 1662003 -> 8;
            case 1662006, 1662011, 1662012, 1662017, 1662018, 1662019, 1662020, 1662021, 1662022, 1662023,
                 1662024, 1662025, 1662026, 1662027, 1662028, 1662029, 1662030, 1662031, 1662032, 1662033,
                 1662034, 1662035, 1662036, 1662039, 1662041, 1662043, 1662044, 1662046, 1662053, 1662064,
                 1662065, 1662066, 1662067, 1662068, 1662069, 1662070, 1662071, 1662072, 1662073, 1662077,
                 1662082, 1662083, 1662088, 1662089, 1662090, 1662091, 1662092, 1662093, 1662107, 1662108,
                 1662109, 1662110, 1662111, 1662112, 1662113, 1662114, 1662115, 1662116, 1662117, 1662118,
                 1662119, 1662120, 1662121, 1662122, 1662123, 1662124, 1662125, 1662126, 1662127, 1662128,
                 1662129, 1662130, 1662131, 1662132, 1662133, 1662134, 1662135, 1662136, 1662139, 1662140,
                 1662141, 1662145, 1662146, 1662147, 1662148, 1662149, 1662150, 1662151, 1662152, 1662154,
                 1662155, 1662156, 1662157, 1662158, 1662159, 1662160, 1662161, 1662162, 1662163, 1662164,
                 1662165, 1662166, 1662167, 1662168, 1662169, 1662170, 1662171, 1662172, 1662173, 1662174,
                 1662175, 1662176, 1662177, 1662178, 1662179, 1662180, 1662181, 1662182, 1662183, 1662184,
                 1662185, 1662186, 1662187, 1662188, 1662189, 1662190, 1662191, 1662192, 1662193, 1662195,
                 1662196, 1662197, 1666000, 1666001 -> 9;
            case 1666002, 1666003, 1666004, 1666005 -> 10;
            default -> -1;
        };
    }

    public static boolean accepts(int robot, int core) {
        // A single item can be worn while the other slot is empty.
        if (robot == 0 || core == 0) return true;
        return ItemConstants.isAndroid(robot) && ItemConstants.isHeart(core)
                && grade(core) >= 0 && grade(robot) >= grade(core);
    }

    public boolean powered() {
        return android != 0 && heart != 0 && accepts(android, heart);
    }

    private static int itemAt(Inventory inv, long now, boolean robot, int... slots) {
        for (int slot : slots) {
            Item item = inv.getItem((short) -slot);
            if (item == null || (item.getExpiration() > 0 && item.getExpiration() <= now
                    && (item.getFlag() & ItemConstants.LOCK) == 0)) continue;
            int id = item.getItemId();
            if (robot ? ItemConstants.isAndroid(id) : ItemConstants.isHeart(id)) return id;
        }
        return 0;
    }

    public static AndroidPair read(Character owner) {
        var inv = owner.getInventory(InventoryType.EQUIPPED);
        if (inv == null) return new AndroidPair(0, 0);
        long now = System.currentTimeMillis();
        return new AndroidPair(itemAt(inv, now, true, 1200, 1300, 60, 160, 1201, 1202, 1203, 1204, 1205, 1206,
                        1301, 1302, 1303, 1304, 1305, 1306),
                itemAt(inv, now, false, 61, 161));
    }

    public static boolean permits(Character owner, int incoming, short dest) {
        if (!ItemConstants.isAndroid(incoming) && !ItemConstants.isHeart(incoming)) return true;
        // Reject a second robot/core in an old addon or cash mirror slot.
        for (Item worn : owner.getInventory(InventoryType.EQUIPPED).list()) {
            if (worn.getPosition() != dest && worn.getItemId() / 10000 == incoming / 10000)
                return false;
        }
        if (ItemConstants.isAndroid(incoming))
            return (dest == -1200 || dest == -1300 || dest == -60 || dest == -160)
                    && accepts(incoming, read(owner).heart);
        if (ItemConstants.isHeart(incoming))
            return (dest == -61 || dest == -161) && accepts(read(owner).android, incoming);
        return true;
    }

    public Packet appearance(int owner) {
        OutPacket out = OutPacket.create(SendOpcode.ANDROID_COMPANION);
        out.writeByte(1);
        out.writeInt(owner);
        out.writeInt(powered() ? android : 0);
        out.writeInt(powered() ? heart : 0);
        return out;
    }
}
