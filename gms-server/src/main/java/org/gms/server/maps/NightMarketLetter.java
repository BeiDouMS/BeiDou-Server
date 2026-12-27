package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.DropCapacity.Placement;
import org.gms.scripting.npc.NPCConversationManager;
import org.gms.server.ItemInformationProvider;
import org.gms.server.life.NPC;
import org.gms.util.PacketCreator;

import java.util.List;

/** Quest 8603 only exchanges the letter. Quest completion remains with NPC 9330005. */
public final class NightMarketLetter {
    private static final int HOUSE = 100000001, MAYA = 1012101;
    private static final int LETTER = 4031295, KEY = 4031303;

    private NightMarketLetter() {}

    private static boolean eligible(NPCConversationManager cm, Character p) {
        if (p == null || cm.getNpc() != MAYA || cm.getNpcObjectId() <= 0 || cm.isItemScript()
                || p.getMapId() != HOUSE || !p.isAlive() || !p.isLoggedInWorld() || p.isChangingMaps()
                || p.getTrade() != null || p.getEventInstance() != null || p.channelActivity() != null
                || p.getQuestStatus(8602) != 1 || p.getQuestStatus(8603) != 1) return false;
        Client c = p.getClient();
        MapleMap map = p.getMap();
        return c != null && c.getPlayer() == p && c.getCM() == cm && map != null && map.getId() == HOUSE
                && map.getMapObject(cm.getNpcObjectId()) instanceof NPC npc && npc.getId() == MAYA;
    }

    private static Item letter(Inventory bag) {
        if (bag.findById(KEY) != null) return null;
        Item item = bag.findById(LETTER);
        if (item == null || item.getQuantity() <= 0 || item.getPetId() != -1
                || (item.getExpiration() != -1 && item.getExpiration() <= System.currentTimeMillis())) return null;
        return item;
    }

    public static boolean offer(NPCConversationManager cm) {
        Character p = cm.getPlayer();
        return eligible(cm, p) && letter(p.getInventory(InventoryType.ETC)) != null;
    }

    private static InventoryTransfer plan(Inventory bag, Item source) {
        short slot = source.getPosition();
        Item key = new Item(KEY, (short) 0, (short) 1);
        if (source.getQuantity() == 1) {
            // One slot is reused even with a full bag. A quest letter need not be tradable.
            return InventoryTransfer.receive(List.of(new Placement(bag, slot, source, key, (short) 1)));
        }
        short free = bag.getNextFreeSlot();
        if (free < 1) return null;
        return InventoryTransfer.receive(List.of(
                new Placement(bag, slot, source, source, (short) (source.getQuantity() - 1)),
                new Placement(bag, free, null, key, (short) 1)));
    }

    public static boolean exchange(NPCConversationManager cm) {
        Character p = cm.getPlayer();
        if (!eligible(cm, p) || !ItemInformationProvider.getInstance().itemExists(KEY)) return false;
        Inventory bag = p.getInventory(InventoryType.ETC);
        if (!bag.tryLockInventory()) return false;
        InventoryTransfer transfer;
        try {
            Item source = letter(bag);
            if (source == null) return false;
            transfer = plan(bag, source);
            if (transfer == null || !transfer.apply(() -> eligible(cm, p) && p.getInventory(InventoryType.ETC) == bag
                    && letter(bag) == source)) return false;
        } finally {
            bag.unlockInventory();
        }
        transfer.notifyPlayer(p);
        p.sendPacket(PacketCreator.getShowItemGain(LETTER, (short) -1, true));
        p.sendPacket(PacketCreator.getShowItemGain(KEY, (short) 1, true));
        return true;
    }
}
