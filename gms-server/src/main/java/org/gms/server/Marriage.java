/*
    This file is part of the HeavenMS MapleStory Server
    Copyleft (L) 2016 - 2019 RonanLana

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
package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.scripting.event.EventManager;
import org.gms.service.ItemContainerVersion;
import org.gms.util.DatabaseConnection;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;

/**
 * @author Ronan
 */
public class Marriage extends EventInstanceManager {
    public Marriage(EventManager em, String name) {
        super(em, name);
    }

    public boolean giftItemToSpouse(int cid) {
        return this.getIntProperty("wishlistSelection") == 0;
    }

    public List<String> getWishlistItems(boolean groom) {
        String strItems = this.getProperty(groom ? "groomWishlist" : "brideWishlist");
        if (strItems != null) {
            return Arrays.asList(strItems.split("\r\n"));
        }

        return new LinkedList<>();
    }

    private static final class Gifts extends ArrayList<Item> {
        ItemContainerVersion version;
        int owner;
    }

    // 创建婚礼时双方 ID 尚未赋值。首次实际访问后始终沿用初次完整读取的版本。
    private static void loadGifts(Gifts gifts, int owner) {
        if (gifts.version != null) {
            if (gifts.owner != owner) throw new IllegalStateException("Wedding gift owner changed");
            return;
        }
        if (owner <= 0) return;
        var version = new ItemContainerVersion();
        try {
            for (var entry : ItemFactory.MARRIAGE_GIFTS.loadItems(owner, false, version)) {
                gifts.add(entry.getLeft());
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Cannot verify wedding gifts", error);
        }
        gifts.version = version;
        gifts.owner = owner;
    }

    public void initializeGiftItems() {
        List<Item> groomGifts = new Gifts();
        this.setObjectProperty("groomGiftlist", groomGifts);

        List<Item> brideGifts = new Gifts();
        this.setObjectProperty("brideGiftlist", brideGifts);
    }

    public List<Item> getGiftItems(Client c, boolean groom) {
        List<Item> gifts = getGiftItemsList(groom);
        synchronized (gifts) {
            return new LinkedList<>(gifts);
        }
    }

    private List<Item> getGiftItemsList(boolean groom) {
        var gifts = (Gifts) getObjectProperty(groom ? "groomGiftlist" : "brideGiftlist");
        synchronized (gifts) {
            loadGifts(gifts, getIntProperty(groom ? "groomId" : "brideId"));
            return gifts;
        }
    }

    public Item getGiftItem(Client c, boolean groom, int idx) {
        try {
            return getGiftItems(c, groom).get(idx);
        } catch (IndexOutOfBoundsException e) {
            return null;
        }
    }

    public void addGiftItem(boolean groom, Item item) {
        List<Item> gifts = getGiftItemsList(groom);
        synchronized (gifts) {
            gifts.add(item);
        }
    }

    public void removeGiftItem(boolean groom, Item item) {
        List<Item> gifts = getGiftItemsList(groom);
        synchronized (gifts) {
            if (!gifts.remove(item)) throw new IllegalStateException("Wedding gift already removed");
        }
    }

    public Boolean isMarriageGroom(Character chr) {
        Boolean groom = null;
        try {
            int groomid = this.getIntProperty("groomId"), brideid = this.getIntProperty("brideId");
            if (chr.getId() == groomid) {
                groom = true;
            } else if (chr.getId() == brideid) {
                groom = false;
            }
        } catch (NumberFormatException nfe) {
        }

        return groom;
    }

    public static boolean claimGiftItems(Client c, Character chr) {
        List<Item> gifts = loadGiftItemsFromDb(c, chr.getId());
        if (Inventory.checkSpot(chr, gifts)) {
            try (Connection con = DatabaseConnection.getConnection()) {
                ItemFactory.MARRIAGE_GIFTS.saveItems(List.of(), chr.getId(), con, ((Gifts) gifts).version, null);
            } catch (SQLException sqle) {
                return false;
            }

            for (Item item : gifts) {
                InventoryManipulator.addFromDrop(chr.getClient(), item, false);
            }

            return true;
        }

        return false;
    }

    public static List<Item> loadGiftItemsFromDb(Client c, int cid) {
        var items = new Gifts();
        loadGifts(items, cid);
        return items;
    }

    public void saveGiftItemsToDb(Client c, boolean groom, int cid) {
        var gifts = getGiftItemsList(groom);
        synchronized (gifts) {
            Marriage.saveGiftItemsToDb(c, gifts, cid);
        }
    }

    public static void saveGiftItemsToDb(Client c, List<Item> giftItems, int cid) {
        if (!(giftItems instanceof Gifts loaded) || loaded.version == null || loaded.owner != cid) {
            throw new IllegalStateException("Missing wedding gift snapshot");
        }
        var expected = loaded.version.snapshot();
        List<Pair<Item, InventoryType>> items = new LinkedList<>();
        for (Item it : giftItems) {
            items.add(new Pair<>(it, it.getInventoryType()));
        }

        try (Connection con = DatabaseConnection.getConnection()) {
            ItemFactory.MARRIAGE_GIFTS.saveItems(items, cid, con, expected, null);
        } catch (SQLException sqle) {
            throw new IllegalStateException("Wedding gift snapshot changed", sqle);
        }
    }
}
