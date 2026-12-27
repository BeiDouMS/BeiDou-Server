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
package org.gms.client.processor.action;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.id.ItemId;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.DataTool;
import org.gms.provider.wz.WZFiles;
import org.gms.util.PacketCreator;


/**
 * @author RonanLana - just added locking on OdinMS' SpawnPetHandler method body
 */
public class SpawnPetProcessor {
    private static final DataProvider dataRoot = DataProviderFactory.getDataProvider(WZFiles.ITEM);

    public static void processSpawnPet(Client c, byte slot, boolean lead) {
        if (c.tryacquireClient()) {
            try {
                Character chr = c.getPlayer();
                var cashItem = chr.getInventory(InventoryType.CASH).getItem(slot);
                Pet pet = cashItem == null ? null : cashItem.getPet();
                if (pet == null || chr.isChangingMaps()) {
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }

                int petid = pet.getItemId();
                if (petid == ItemId.DRAGON_PET || petid == ItemId.ROBO_PET) {
                    if (chr.haveItem(petid + 1)) {
                        chr.dropMessage(5, "You can't hatch your " + (petid == ItemId.DRAGON_PET ? "Dragon egg" : "Robo egg") + " if you already have a Baby " + (petid == ItemId.DRAGON_PET ? "Dragon." : "Robo."));
                        c.sendPacket(PacketCreator.enableActions());
                        return;
                    } else {
                        int evolveid = DataTool.getInt("info/evol1", dataRoot.getData("Pet/" + petid + ".img"));
                        int petId = Pet.createPet(evolveid);
                        if (petId == -1) {
                            return;
                        }
                        long expiration = chr.getInventory(InventoryType.CASH).getItem(slot).getExpiration();
                        InventoryManipulator.removeById(c, InventoryType.CASH, petid, (short) 1, false, false);
                        InventoryManipulator.addById(c, evolveid, (short) 1, null, petId, expiration);

                        c.sendPacket(PacketCreator.enableActions());
                        return;
                    }
                }
                if (chr.getPetIndex(pet) != -1) {
                    chr.unEquipPet(pet, true);
                } else {
                    if (chr.getSkillLevel(SkillFactory.getSkill(8)) == 0 && chr.getPet(0) != null) {
                        chr.unEquipPet(chr.getPet(0), false);
                    } else if (chr.getPet(2) != null) {
                        // 三个栏位已满，不得先写入第四只的召唤状态。
                        c.sendPacket(PacketCreator.enableActions());
                        return;
                    }
                    if (lead) {
                        chr.shiftPetsRight();
                    }
                    chr.getMap().positionPet(pet, chr.getPosition());
                    pet.setSummoned(true);
                    pet.saveToDb();
                    chr.addPet(pet);
                    // 登录时未召唤的宠物不会预加载过滤配置，这里补载后再同步给客户端。
                    chr.loadPetExcludedItems(pet.getUniqueId());
                    chr.getMap().broadcastPetUpdate(chr, PacketCreator.showPetWithGear(chr, pet));
                    if (lead) chr.refreshShiftedPetGear(1, true);
                    c.sendPacket(PacketCreator.petStatUpdate(c.getPlayer()));
                    chr.refreshWornStats();
                    c.sendPacket(PacketCreator.enableActions());

                    chr.commitExcludedItems();
                    chr.getClient().getWorldServer().registerPetHunger(chr, chr.getPetIndex(pet));
                }
            } finally {
                c.releaseClient();
            }
        }
    }
}
