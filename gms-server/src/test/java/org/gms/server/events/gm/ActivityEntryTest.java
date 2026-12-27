package org.gms.server.events.gm;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.command.commands.gm0.ArtisanCommand;
import org.gms.client.command.commands.gm0.JoinEventCommand;
import org.gms.client.command.commands.gm0.LeaveEventCommand;
import org.gms.net.server.channel.Channel;
import org.gms.scripting.npc.NPCScriptManager;
import org.gms.server.artisan.ArtisanWorkshop;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineSkillContext;
import org.gms.util.I18nUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class ActivityEntryTest {
    private Character p;
    private Client client;
    private Channel channel;
    private Event event;
    private int map;

    @BeforeEach void setup() {
        p = mock(Character.class);
        client = mock(Client.class);
        try (var server = mockStatic(org.gms.manager.ServerManager.class)) {
            var context = mock(org.springframework.context.ApplicationContext.class);
            when(context.getBean(org.gms.property.ServiceProperty.class)).thenReturn(new org.gms.property.ServiceProperty());
            server.when(org.gms.manager.ServerManager::getApplicationContext).thenReturn(context);
            channel = mock(Channel.class);
        }
        event = new Event(109080000, 1);
        map = 100000000;
        when(client.getPlayer()).thenReturn(p);
        when(client.getChannelServer()).thenReturn(channel);
        when(channel.getEvent()).thenReturn(event);
        when(p.getId()).thenReturn(77);
        var active = new java.util.concurrent.atomic.AtomicReference<Event>();
        when(p.enterChannelActivity(any())).thenAnswer(a -> active.compareAndSet(null, a.getArgument(0)));
        when(p.channelActivity()).thenAnswer(a -> active.get());
        doAnswer(a -> {
            Event registered = a.getArgument(0);
            if (active.compareAndSet(registered, null)) registered.release(77);
            return null;
        }).when(p).exitChannelActivity(any());
        when(p.isLoggedInWorld()).thenReturn(true);
        when(p.isAlive()).thenReturn(true);
        when(p.getMap()).thenReturn(mock(MapleMap.class));
        when(p.getMapId()).thenAnswer(a -> map);
    }

    @Test void remoteBossOnlyOpensDedicatedScript() {
        try (var i18n = mockStatic(I18nUtil.class); var workshop = mockStatic(ArtisanWorkshop.class);
             var npcs = mockStatic(NPCScriptManager.class)) {
            workshop.when(ArtisanWorkshop::enabled).thenReturn(true);
            var manager = mock(NPCScriptManager.class);
            npcs.when(NPCScriptManager::getInstance).thenReturn(manager);
            var command = new ArtisanCommand();
            command.execute(client, new String[]{"boss"});
            when(p.isAlive()).thenReturn(false);
            command.execute(client, new String[]{"boss"});
            verify(manager).start(client, 9031000, "9031006", p);
            verify(p, never()).changeMap(anyInt());
        }
    }

    @Test void failedWarpReleasesReservationAndDeadCharacterCannotRetry() {
        try (var i18n = mockStatic(I18nUtil.class)) {
            var join = new JoinEventCommand();
            join.execute(client, null);
            assertEquals(1, event.getLimit());
            verify(p).getSavedLocation("EVENT");
            when(p.isAlive()).thenReturn(false);
            join.execute(client, null);
            verify(p).changeMap(event.getMapId());
        }
    }

    @Test void returnNeedsRealEntryAndCommitsOnlyAfterSuccessfulWarp() {
        try (var i18n = mockStatic(I18nUtil.class)) {
            var leave = new LeaveEventCommand();
            when(p.peekSavedLocation("EVENT")).thenReturn(104000000);
            leave.execute(client, null);
            verify(p, never()).changeMap(anyInt());
            doAnswer(a -> {map = a.getArgument(0); return null;}).when(p).changeMap(anyInt());
            new JoinEventCommand().execute(client, null);
            assertEquals(0, event.getLimit());
            when(channel.getEvent()).thenReturn(null);
            leave.execute(client, null);
            assertEquals(104000000, map);
            verify(p).getSavedLocation("EVENT");
            assertEquals(1, event.getLimit());
        }
    }
}
