package org.gms.server.artisan;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.element.ElementalSnapshot;
import org.gms.net.packet.InPacket;
import org.gms.net.server.channel.handlers.ElementalSwitchHandler;
import org.gms.scripting.npc.NPCScriptManager;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class QuickEntryTest {
    @Test void oldActionsOnlyEnterWorkshopAndSwitchStillWorks() {
        try (var services = mockStatic(ElementalEnchantService.class);
             var scripts = mockStatic(NPCScriptManager.class)) {
            var manager = mock(NPCScriptManager.class);
            var service = mock(ElementalEnchantService.class);
            scripts.when(NPCScriptManager::getInstance).thenReturn(manager);
            services.when(ElementalEnchantService::getInstance).thenReturn(service);
            var owner = mock(Character.class);
            var client = mock(Client.class);
            var input = mock(InPacket.class);
            when(client.getPlayer()).thenReturn(owner);
            when(owner.isAlive()).thenReturn(true);
            when(owner.isLoggedInWorld()).thenReturn(true);
            when(input.available()).thenReturn(1);
            when(input.readByte()).thenReturn((byte) 0, (byte) 1, (byte) 2, (byte) 1, (byte) 4, (byte) 3);
            var handler = new ElementalSwitchHandler(true);
            for (int i = 0; i < 3; i++) handler.handlePacket(input, client);
            when(owner.isAlive()).thenReturn(false);
            handler.handlePacket(input, client);
            verify(manager, times(3)).start(client, 9031000, "xy083_element", owner);
            verifyNoInteractions(service);
            when(owner.isAlive()).thenReturn(true);
            when(service.getSnapshot(owner)).thenReturn(ElementalSnapshot.builder().cdRemainMs(420).build());
            handler.handlePacket(input, client);
            verify(service).getSnapshot(owner);
            new ElementalSwitchHandler(false).handlePacket(input, client);
            verify(service).switchElement(owner, (byte) 3);
            verifyNoMoreInteractions(service);
        }
    }
}
