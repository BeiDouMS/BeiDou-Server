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
package org.gms.server;

import org.gms.config.GameConfig;
import org.gms.constants.inventory.EquipType;
import org.gms.provider.Data;
import org.gms.provider.DataTool;
import org.gms.util.Pair;
import org.gms.util.Randomizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

/**
 * @author Jay Estrella, Ronan
 */
public class MakerItemFactory {
    private static final ItemInformationProvider ii = ItemInformationProvider.getInstance();

    public static MakerItemCreateEntry getItemCreateEntry(int toCreate, int stimulantid, Map<Integer, Short> reagentids) {
        MakerItemCreateEntry makerEntry = ii.getMakerItemEntry(toCreate);
        if (makerEntry.isInvalid()) {
            return makerEntry;
        }

        if (stimulantid != -1 && stimulantid != makerEntry.getCatalyst()) {
            return new MakerItemCreateEntry(0, -1, -1);
        }
        makerEntry.rollReward();
        if (stimulantid != -1) {
            makerEntry.addCost(getMakerStimulantFee(toCreate));
        }

        if (!reagentids.isEmpty()) {
            for (Entry<Integer, Short> r : reagentids.entrySet()) {
                makerEntry.addCost((getMakerReagentFee(toCreate, ((r.getKey() % 10) + 1))) * r.getValue());
            }
        }

        makerEntry.trimCost();  // "commit" the real cost of the recipe.
        return makerEntry;
    }

    public static MakerItemCreateEntry generateLeftoverCrystalEntry(int fromLeftoverid, int crystalId) {
        MakerItemCreateEntry ret = new MakerItemCreateEntry(0, 0, 1);
        ret.addReqItem(fromLeftoverid, 100);
        ret.addGainItem(crystalId, 1);
        return ret;
    }

    public static MakerItemCreateEntry generateDisassemblyCrystalEntry(int fromEquipid, int cost, List<Pair<Integer, Integer>> gains) {     // equipment at specific position already taken
        MakerItemCreateEntry ret = new MakerItemCreateEntry(cost, 0, 1);
        ret.addReqItem(fromEquipid, 1);
        for (Pair<Integer, Integer> p : gains) {
            ret.addGainItem(p.getLeft(), p.getRight());
        }
        return ret;
    }

    private static double getMakerStimulantFee(int itemid) {
        if (GameConfig.getServerBoolean("use_maker_fee_heuristics")) {
            EquipType et = EquipType.getEquipTypeById(itemid);
            int eqpLevel = ii.getEquipLevelReq(itemid);

            switch (et) {
                case CAP:
                    return 1145.736246 * Math.exp(0.03336832546 * eqpLevel);

                case LONGCOAT:
                    return 2117.469118 * Math.exp(0.03355349137 * eqpLevel);

                case SHOES:
                    return 1218.624674 * Math.exp(0.0342266043 * eqpLevel);

                case GLOVES:
                    return 2129.531152 * Math.exp(0.03421778102 * eqpLevel);

                case COAT:
                    return 1770.630579 * Math.exp(0.03359768677 * eqpLevel);

                case PANTS:
                    return 1442.98837 * Math.exp(0.03444783295 * eqpLevel);

                case SHIELD:
                    return 6312.40136 * Math.exp(0.0237929527 * eqpLevel);

                default:    // weapons
                    return 4313.581428 * Math.exp(0.03147837094 * eqpLevel);
            }
        } else {
            return 14000;
        }
    }

    private static double getMakerReagentFee(int itemid, int reagentLevel) {
        if (GameConfig.getServerBoolean("use_maker_fee_heuristics")) {
            EquipType et = EquipType.getEquipTypeById(itemid);
            int eqpLevel = ii.getEquipLevelReq(itemid);

            switch (et) {
                case CAP:
                    return 5592.01613 * Math.exp(0.02914576018 * eqpLevel) * reagentLevel;

                case LONGCOAT:
                    return 3405.23441 * Math.exp(0.03413001038 * eqpLevel) * reagentLevel;

                case SHOES:
                    return 2115.697484 * Math.exp(0.0354881705 * eqpLevel) * reagentLevel;

                case GLOVES:
                    return 4684.040894 * Math.exp(0.03166500585 * eqpLevel) * reagentLevel;

                case COAT:
                    return 2955.89017 * Math.exp(0.0339948456 * eqpLevel) * reagentLevel;

                case PANTS:
                    return 1774.722181 * Math.exp(0.03854321409 * eqpLevel) * reagentLevel;

                case SHIELD:
                    return 12014.11296 * Math.exp(0.02185471162 * eqpLevel) * reagentLevel;

                default:    // weapons
                    return 4538.650247 * Math.exp(0.0371980303 * eqpLevel) * reagentLevel;
            }
        } else {
            return 8000 * reagentLevel;
        }
    }

    public static class MakerItemCreateEntry {
        private final int reqLevel;
        private final int reqMakerLevel;
        private final int baseCost;
        private double surcharge;
        private final int catalyst;
        private final int slots;
        private final int requiredItem;
        private final int requiredEquip;
        private final List<QuestCondition> quests = new ArrayList<>();
        private final List<Reward> rewards = new ArrayList<>();

        public record QuestCondition(int id, int states) {}
        private record Reward(int item, int count, int weight) {}

        private int reqCost;
        private final List<Pair<Integer, Integer>> reqItems = new ArrayList<>(); // itemId / amount
        private final List<Pair<Integer, Integer>> gainItems = new ArrayList<>(); // itemId / amount

        public MakerItemCreateEntry(int cost, int reqLevel, int reqMakerLevel) {
            this(cost, reqLevel, reqMakerLevel, -1, 0, 0, 0);
        }

        MakerItemCreateEntry(int cost, int reqLevel, int reqMakerLevel, int catalyst, int slots, int requiredItem, int requiredEquip) {
            this.baseCost = cost;
            this.reqCost = cost;
            this.reqLevel = reqLevel;
            this.reqMakerLevel = reqMakerLevel;
            this.catalyst = catalyst > 0 ? catalyst : -1;
            this.slots = slots;
            this.requiredItem = requiredItem;
            this.requiredEquip = requiredEquip;
        }

        static MakerItemCreateEntry fromWz(int id, Data item) {
            MakerItemCreateEntry entry = new MakerItemCreateEntry(DataTool.getInt("meso", item),
                    DataTool.getInt("reqLevel", item), DataTool.getInt("reqSkillLevel", item),
                    DataTool.getInt("catalyst", item, -1), DataTool.getInt("tuc", item),
                    DataTool.getInt("reqItem", item, 0), DataTool.getInt("reqEquip", item, 0));
            entry.addGainItem(id, DataTool.getInt("itemNum", item));
            for (Data material : item.getChildByPath("recipe")) {
                entry.addReqItem(DataTool.getInt("item", material), DataTool.getInt("count", material));
            }
            Data conditions = item.getChildByPath("reqQuest");
            if (conditions != null) {
                for (Data quest : conditions) {
                    entry.quests.add(new QuestCondition(Integer.parseInt(quest.getName()), DataTool.getInt(quest)));
                }
            }
            Data random = item.getChildByPath("randomReward");
            if (random != null) {
                for (Data reward : random) {
                    entry.rewards.add(new Reward(DataTool.getInt("item", reward), DataTool.getInt("itemNum", reward),
                            DataTool.getInt("prob", reward)));
                }
            }
            return entry;
        }

        public MakerItemCreateEntry(MakerItemCreateEntry mi) {
            this(mi.baseCost, mi.reqLevel, mi.reqMakerLevel, mi.catalyst, mi.slots, mi.requiredItem, mi.requiredEquip);
            reqCost = mi.reqCost;
            surcharge = mi.surcharge;
            mi.reqItems.forEach(p -> addReqItem(p.left, p.right));
            mi.gainItems.forEach(p -> addGainItem(p.left, p.right));
            quests.addAll(mi.quests);
            rewards.addAll(mi.rewards);
        }

        // Resolve once on the working copy, before inventory checks and the result packet.
        private void rollReward() {
            if (rewards.isEmpty()) {
                return;
            }
            int roll = Randomizer.nextInt(rewards.stream().mapToInt(Reward::weight).sum());
            for (Reward reward : rewards) {
                roll -= reward.weight();
                if (roll < 0) {
                    gainItems.clear();
                    addGainItem(reward.item(), reward.count());
                    return;
                }
            }
        }

        public int getCatalyst() {
            return catalyst;
        }

        public int getSlots() {
            return slots;
        }

        public int getRequiredItem() {
            return requiredItem;
        }

        public int getRequiredEquip() {
            return requiredEquip;
        }

        public List<QuestCondition> getQuests() {
            return List.copyOf(quests);
        }

        public List<Pair<Integer, Integer>> getReqItems() {
            return reqItems;
        }

        public List<Pair<Integer, Integer>> getGainItems() {
            return gainItems;
        }

        public int getReqLevel() {
            return reqLevel;
        }

        public int getReqSkillLevel() {
            return reqMakerLevel;
        }

        public int getCost() {
            return reqCost;
        }

        public void addCost(double amount) {
            surcharge += amount;
        }

        protected void addReqItem(int itemId, int amount) {
            reqItems.add(new Pair<>(itemId, amount));
        }

        protected void addGainItem(int itemId, int amount) {
            gainItems.add(new Pair<>(itemId, amount));
        }

        public void trimCost() {
            // Some WZ base fees end in 500. Round only the optional extras.
            reqCost = baseCost + (int) (surcharge / 1000) * 1000;
        }

        public boolean isInvalid() {    // thanks Rohenn, Wh1SK3Y for noticing some items not getting checked properly
            return reqLevel < 0;
        }
    }
}
