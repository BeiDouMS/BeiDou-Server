package org.gms.server.quest.requirements;

import org.gms.client.Character;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.provider.Data;
import org.gms.server.quest.Quest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QuestMapNoticeTest {
    private final Character player = mock(Character.class);

    @Test
    void mapChecksKeepTheMesoThresholdAndDoNotMuteSubsequentActions() {
        MesoRequirement cost = new MesoRequirement(null, number(100));
        when(player.getMeso()).thenReturn(99L);
        assertFalse(cost.check(player, 1, false));
        verify(player, never()).dropMessage(eq(5), anyString());
        assertFalse(cost.check(player, 1));
        verify(player).dropMessage(eq(5), anyString());

        when(player.getMeso()).thenReturn(100L);
        assertTrue(cost.check(player, 1, false));
        assertTrue(cost.check(player, 1));
        verify(player).dropMessage(eq(5), anyString());
    }

    @Test
    void equippedItemsStillOnlyCountForGms() {
        int hat = 1002000;
        ItemRequirement requirement = new ItemRequirement(null, mock(Data.class));
        requirement.items.put(hat, 1);
        Inventory bag = mock(Inventory.class);
        Inventory worn = mock(Inventory.class);
        Item item = mock(Item.class);
        when(item.getQuantity()).thenReturn((short) 1);
        when(player.getInventory(InventoryType.EQUIP)).thenReturn(bag);
        when(player.getInventory(InventoryType.EQUIPPED)).thenReturn(worn);
        when(bag.listById(hat)).thenReturn(List.of());
        when(worn.listById(hat)).thenReturn(List.of(item));
        when(worn.countById(hat)).thenReturn(1);
        assertFalse(requirement.check(player, 1, false));
        verify(player, never()).dropMessage(eq(5), anyString());

        when(player.isGM()).thenReturn(true);
        assertTrue(requirement.check(player, 1, false));
        assertTrue(requirement.check(player, 1));
    }

    @Test
    void passivePrerequisitesDoNotCreateMissingRecords() {
        QuestRequirement prerequisite = new QuestRequirement(null, mock(Data.class));
        prerequisite.quests.put(998, 0);
        assertTrue(prerequisite.check(player, 1, false));
        prerequisite.quests.put(998, 2);
        assertFalse(prerequisite.check(player, 1, false));
        when(player.getQuestStatus(998)).thenReturn((byte) 2);
        assertTrue(prerequisite.check(player, 1, false));
        verify(player, never()).getQuest(any(Quest.class));
    }

    @Test
    void silentChecksStillEnforceOrdinaryRequirements() {
        AbstractQuestRequirement npc = new NpcRequirement(null, number(10001));
        assertTrue(npc.check(player, 10001, false));
        assertFalse(npc.check(player, 10002, false));
        assertFalse(npc.check(player, null, false));
    }

    private static Data number(int value) {
        Data data = mock(Data.class);
        when(data.getData()).thenReturn(value);
        return data;
    }
}
