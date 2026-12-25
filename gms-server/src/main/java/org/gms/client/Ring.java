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
package org.gms.client;

import java.util.ArrayList;
import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.RingDataService;

import org.gms.util.CashIdGenerator;
import org.gms.util.Pair;

import java.sql.SQLException;

/**
 * @author Danny
 */
public class Ring implements Comparable<Ring> {
    private final int ringId;
    private final int ringId2;
    private final int partnerId;
    private final int itemId;
    private final String partnerName;
    private boolean equipped = false;

    public Ring(int id, int id2, int partnerId, int itemid, String partnername) {
        this.ringId = id;
        this.ringId2 = id2;
        this.partnerId = partnerId;
        this.itemId = itemid;
        this.partnerName = partnername;
    }

    public static Ring loadFromDb(int ringId) {
        Ring ret = null;
        try (var store = RingDataService.open()) {
            {
                StoreRow rs = StoreRow.first(store.loadFromDbSelectRings(ringId));
                if (rs != null) {
                    ret = new Ring(ringId, rs.getInt("partnerRingId"), rs.getInt("partnerChrId"), rs.getInt("itemid"), rs.getString("partnerName"));
                }
            }
            return ret;
        } catch (SQLException ex) {
            ex.printStackTrace();
            return null;
        }
    }

    public static void removeRing(final Ring ring) {
        try {
            if (ring == null) {
                return;
            }

            try (var store = RingDataService.open()) {
                {
                    var pending = new ArrayList<RingDataService.RemoveRingDeleteRingsRow>();

                    pending.add(new RingDataService.RemoveRingDeleteRingsRow(ring.getRingId()));

                    pending.add(new RingDataService.RemoveRingDeleteRingsRow(ring.getPartnerRingId()));
                    store.removeRingDeleteRingsBatch(pending);
                }

                CashIdGenerator.freeCashId(ring.getRingId());
                CashIdGenerator.freeCashId(ring.getPartnerRingId());

                {
                    var pending = new ArrayList<RingDataService.RemoveRingUpdateInventoryequipmentRow>();

                    pending.add(new RingDataService.RemoveRingUpdateInventoryequipmentRow(ring.getRingId()));

                    pending.add(new RingDataService.RemoveRingUpdateInventoryequipmentRow(ring.getPartnerRingId()));
                    store.removeRingUpdateInventoryequipmentBatch(pending);
                }
            }
        } catch (SQLException ex) {
            ex.printStackTrace();
        }
    }

    public static Pair<Integer, Integer> createRing(int itemid, final Character partner1, final Character partner2) {
        try {
            if (partner1 == null) {
                return new Pair<>(-3, -3);
            } else if (partner2 == null) {
                return new Pair<>(-2, -2);
            }

            int[] ringID = new int[2];
            ringID[0] = CashIdGenerator.generateCashId();
            ringID[1] = CashIdGenerator.generateCashId();

            try (var store = RingDataService.open()) {
                store.createRingInsertRings(ringID[0], itemid, ringID[1], partner2.getId(), partner2.getName());

                store.createRingInsertRings(ringID[1], itemid, ringID[0], partner1.getId(), partner1.getName());
            }
            return new Pair<>(ringID[0], ringID[1]);
        } catch (SQLException ex) {
            ex.printStackTrace();
            return new Pair<>(-1, -1);
        }
    }

    public int getRingId() {
        return ringId;
    }

    public int getPartnerRingId() {
        return ringId2;
    }

    public int getPartnerChrId() {
        return partnerId;
    }

    public int getItemId() {
        return itemId;
    }

    public String getPartnerName() {
        return partnerName;
    }

    public boolean equipped() {
        return equipped;
    }

    public void equip() {
        this.equipped = true;
    }

    public void unequip() {
        this.equipped = false;
    }

    @Override
    public boolean equals(Object o) {
        if (o instanceof Ring ring) {
            return ring.getRingId() == getRingId();
        }
        return false;
    }

    @Override
    public int hashCode() {
        int hash = 5;
        hash = 53 * hash + this.ringId;
        return hash;
    }

    @Override
    public int compareTo(Ring other) {
        if (ringId < other.getRingId()) {
            return -1;
        } else if (ringId == other.getRingId()) {
            return 0;
        }
        return 1;
    }
}
