package org.gms.server.setitem;

import org.gms.client.Character;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.PetTemplateRules;
import org.gms.server.EquipCompatibility;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/** 一次计算只读一份目录。每个套装中的每个部位最多贡献一件。 */
record SetWearing(SetCatalog catalog, Map<Integer, Map<Integer, Integer>> active, Map<Integer, Integer> petGear) {
    static SetWearing capture(SetCatalog catalog, Character chr) {
        var view = new SetWearing(catalog, new HashMap<>(), new TreeMap<>());
        long now = System.currentTimeMillis();
        Pet[] pets = activePets(chr, now);
        for (Pet pet : pets) {
            if (pet != null) view.credit(pet.getItemId());
        }
        view.resolveSharedPetSkills();
        Inventory worn = chr.getInventory(InventoryType.EQUIPPED);
        if (worn != null) {
            for (Item item : worn.list()) {
                if (item != null && item.getItemId() / 10000 != 500 && valid(item, now) && matchesPet(pets, item, now)) {
                    if (item.getItemId() / 10000 >= 180 && item.getItemId() / 10000 <= 183) {
                        view.petGear.put(-item.getPosition(), item.getItemId());
                    }
                    view.credit(item.getItemId());
                }
            }
        }
        return view;
    }

    static Pet[] activePets(Character chr, long now) {
        Pet[] summoned = chr.getPets();
        if (summoned == null || summoned.length == 0) return new Pet[0];
        Pet[] active = new Pet[summoned.length];
        Inventory cash = chr.getInventory(InventoryType.CASH);
        if (cash == null) return active;
        for (int i = 0; i < summoned.length; i++) {
            Pet pet = summoned[i];
            if (pet == null || !pet.isSummoned() || pet.getUniqueId() <= 0 || pet.getItemId() / 10000 != 500) continue;
            Item item = cash.findByCashId(pet.getUniqueId());
            if (item != null && item.getPetId() == pet.getUniqueId()
                    && item.getItemId() == pet.getItemId() && valid(item, now)) active[i] = pet;
        }
        return active;
    }

    private static boolean valid(Item item, long now) {
        long expiry = item.getExpiration();
        return expiry <= 0 || expiry > now;
    }

    static boolean matchesPet(Pet[] pets, Item item, long now) {
        int id = item.getItemId();
        if (id / 10000 < 180 || id / 10000 > 183) return true;
        if (!valid(item, now)) return false;
        int index = EquipCompatibility.petWearIndex(id, item.getPosition());
        if (index < 0 || index >= pets.length || pets[index] == null) return false;
        if (PetTemplateRules.forItem(pets[index].getItemId()).noPetEquip()) return false;
        return id / 10000 != 180 || id == 1802100
                || EquipCompatibility.isPetEquipCompatible(id, pets[index].getItemId());
    }

    /** 同名同技能的单件宠物套装保留各自编号，只把最小的已召唤套号记为生效。 */
    private void resolveSharedPetSkills() {
        if (active.size() < 2) return;
        Map<Integer, Integer> winners = new HashMap<>();
        for (int set : active.keySet()) {
            int skill = catalog.definitions().get(set).sharedPetSkill;
            if (skill != 0) winners.merge(skill, set, Math::min);
        }
        if (winners.isEmpty()) return;
        active.keySet().removeIf(set -> {
            int skill = catalog.definitions().get(set).sharedPetSkill;
            return skill != 0 && !set.equals(winners.get(skill));
        });
    }

    private void credit(int itemId) {
        Integer id = catalog.items().get(itemId);
        if (id == null) return;
        int part = catalog.definitions().get(id).partOf(itemId);
        active.computeIfAbsent(id, key -> new TreeMap<>()).merge(part, itemId, Math::min);
    }

    Map<Integer, Integer> parts(int setId) {
        return active.getOrDefault(setId, Map.of());
    }

    SetBonus total() {
        SetBonus total = new SetBonus();
        active.forEach((id, parts) -> total.merge(SetItemManager.bonusFor(catalog.definitions().get(id), parts.size())));
        return total;
    }
}
