package org.gms.client.inventory;

import org.gms.client.Client;
import org.gms.config.GameConfig;
import org.gms.dao.entity.GameConfigDO;
import org.gms.exception.BizException;
import org.gms.dao.mapper.GameConfigMapper;
import org.gms.manager.ServerManager;
import org.gms.net.packet.Packet;
import org.gms.net.server.Server;
import org.gms.net.server.world.World;
import org.gms.property.ServiceProperty;
import org.gms.service.ConfigService;
import org.gms.service.LangResourceService;
import org.gms.support.OfflineGameContext;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class PetPickupRulesTest {
    private static final String BOTH = "5002360:0:3:0:50;5002197:1:3:300:50";

    @Test
    void switchAndExactWhiteListAreBothRequiredAndPacketMatchesDecisions() {
        var disabled = PetPickupRules.parse(BOTH, false);
        assertSame(PetPickupRules.ORDINARY, disabled.forItem(5002197));
        assertEquals(1, disabled.packet().getBytes()[3]);
        assertEquals(0, PetPickupRules.parse("", true).packet().getBytes()[3]);
        var enabled = PetPickupRules.parse(BOTH, true);
        assertSame(PetPickupRules.ORDINARY, enabled.forItem(5002198));
        assertTrue(enabled.forItem(5002197).premium());
        assertFalse(enabled.forItem(5002360).premium());
        var packet = ByteBuffer.wrap(enabled.packet().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x37AA, packet.getShort());
        assertEquals(1, packet.get());
        assertEquals(2, packet.get());
        for (int id : new int[]{5002360, 5002197}) {
            var rule = enabled.forItem(id);
            assertEquals(id, packet.getInt());
            assertEquals(rule.premium() ? 1 : 0, packet.get());
            assertEquals(rule.flags(), packet.get());
            assertEquals(rule.radius(), packet.getShort());
            assertEquals(rule.maxDy(), packet.getShort());
        }
        assertFalse(packet.hasRemaining());
    }

    @Test
    void inclusiveRangesAndSingleIdsUseTheExistingPacketAndRespectTheSwitch() {
        String rows = "5002360:0:1:20:40;5002197-5002199:1:3:300:50;5002400 - 5002411:1:2:250:35";
        var enabled = PetPickupRules.parse(rows, true);
        var disabled = PetPickupRules.parse(rows, false);
        assertEquals(1, disabled.packet().getBytes()[3]);
        assertFalse(disabled.forItem(5002360).allows(true));
        assertSame(PetPickupRules.ORDINARY, disabled.forItem(5002197));
        assertSame(PetPickupRules.ORDINARY, disabled.forItem(5002411));
        assertSame(PetPickupRules.ORDINARY, enabled.forItem(5002196));
        assertSame(PetPickupRules.ORDINARY, enabled.forItem(5002200));
        assertSame(PetPickupRules.ORDINARY, enabled.forItem(5002412));
        var packet = ByteBuffer.wrap(enabled.packet().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x37AA, packet.getShort());
        assertEquals(1, packet.get());
        assertEquals(16, packet.get());
        for (int i = 0; i < 16; i++) {
            int id = i == 0 ? 5002360 : i <= 3 ? 5002196 + i : 5002396 + i;
            assertEquals(id, packet.getInt());
            var rule = enabled.forItem(id);
            assertEquals(i != 0, rule.premium());
            assertEquals(i == 0 ? 1 : i <= 3 ? 3 : 2, rule.flags());
            assertEquals(rule.premium() ? 1 : 0, packet.get());
            assertEquals(rule.flags(), packet.get());
            assertEquals(rule.radius(), packet.getShort());
            assertEquals(rule.maxDy(), packet.getShort());
        }
        assertFalse(packet.hasRemaining());
    }

    @Test
    void limitsApplyBeforeExpansionAndBeforeRemovingDisabledPremiumRows() {
        String max = "5000000-5000062:1:3:400:50;5009999:1:1:1:1";
        assertEquals(64, PetPickupRules.parse(max, true).packet().getBytes()[3]);
        assertTrue(PetPickupRules.parse(max, true).forItem(5009999).premium());
        String padded = max + " ".repeat(256 - max.length());
        PetPickupRules.validate("server", "pet_pickup_rules", padded);
        assertThrows(BizException.class, () -> PetPickupRules.validate("server", "pet_pickup_rules", padded + " "));
        for (String ids : List.of("4999999-5000000", "5009999-5010000", "5000000-5000064",
                "5000000-5009999", "5002199-5002197", "-5002197", "5002197-", "5002197--5002198",
                "5002197-5002198-5002199", "5002197-99", "5002197-2147483647", "5002197-500219X",
                "5002197-5002199:1:3:300:50;5002199", "5002197:0:3:0:50;5002197-5002199",
                "5002197-5002199:1:3:300:50;5002198-5002200", max + ";5005000")) {
            String row = ids + ":1:3:300:50";
            assertThrows(IllegalArgumentException.class, () -> PetPickupRules.parse(row, true), row);
            assertThrows(IllegalArgumentException.class, () -> PetPickupRules.parse(row, false), row);
        }
    }

    @Test
    void invalidStoredRangeCannotAuthorizeEvenTheValidPrefix() throws Exception {
        var field = PetPickupRules.class.getDeclaredField("current");
        field.setAccessible(true);
        Object previous = field.get(null);
        field.set(null, null);
        try (var config = mockStatic(GameConfig.class)) {
            config.when(() -> GameConfig.getServerString("pet_pickup_rules"))
                    .thenReturn("5002197-5002199:1:3:300:50;5002199:0:1:1:1");
            config.when(() -> GameConfig.getServerString("enable_p_pet_pickup")).thenReturn("true");
            assertSame(PetPickupRules.ORDINARY, PetPickupRules.current().forItem(5002197));
            assertEquals(0, PetPickupRules.current().packet().getBytes()[3]);
        } finally {
            field.set(null, previous);
        }
    }

    @Test
    void configPublishesOnlyAfterCommitAndLoginReceivesTheSameSnapshot() throws Exception {
        var field = PetPickupRules.class.getDeclaredField("current");
        field.setAccessible(true);
        Object previous = field.get(null);
        field.set(null, null);
        try (var context = mockStatic(ServerManager.class); var config = mockStatic(GameConfig.class)) {
            var application = mock(ApplicationContext.class);
            context.when(ServerManager::getApplicationContext).thenReturn(application);
            try (var services = mockStatic(Server.class)) {
                var server = mock(Server.class);
                var world = mock(World.class);
                var client = mock(Client.class);
                services.when(Server::getInstance).thenReturn(server);
                when(server.getWorlds()).thenReturn(List.of(world));
                var db = mock(GameConfigMapper.class);
                var setting = GameConfigDO.builder().id(33L).configType("server").configClazz("java.lang.Boolean")
                        .configCode("enable_p_pet_pickup").configValue("false").build();
                when(db.selectOneById(33L)).thenReturn(setting);
                var api = new ConfigService(db, mock(ServiceProperty.class), mock(LangResourceService.class));
                var enabled = new AtomicBoolean();
                config.when(() -> GameConfig.getServerString("pet_pickup_rules")).thenReturn(BOTH);
                config.when(() -> GameConfig.getServerString("enable_p_pet_pickup"))
                        .thenAnswer(call -> String.valueOf(enabled.get()));
                config.when(() -> GameConfig.update(setting)).thenAnswer(call -> {
                    enabled.set(Boolean.parseBoolean(setting.getConfigValue()));
                    return null;
                });

                TransactionSynchronizationManager.initSynchronization();
                try {
                    api.updateConfig(GameConfigDO.builder().id(33L).configValue("true").build());
                    assertFalse(PetPickupRules.current().forItem(5002197).premium());
                    verifyNoInteractions(world);
                    for (var task : TransactionSynchronizationManager.getSynchronizations()) task.afterCommit();
                    assertTrue(PetPickupRules.current().forItem(5002197).premium());
                } finally {
                    TransactionSynchronizationManager.clearSynchronization();
                }
                PetPickupRules.sendTo(client);
                var pushed = ArgumentCaptor.forClass(Packet.class);
                var login = ArgumentCaptor.forClass(Packet.class);
                verify(world).broadcastPacket(pushed.capture());
                verify(client).sendPacket(login.capture());
                assertArrayEquals(pushed.getValue().getBytes(), login.getValue().getBytes());
            }
        } finally {
            field.set(null, previous);
        }
    }

    @Test
    void malformedRowsNeverGrantPremiumAndOrdinaryRadiusOnlyLimitsGear() {
        for (String row : new String[]{"4999999:1:3:1:1", "5002197:2:1:1:1", "5002197:1:4:1:1",
                "5002197:1:3:0:50", "5002197:1:3:401:50", "5002360:0:3:201:50",
                "5002197:1:3:300:51", "5002197:1:3:300:0", "5002197:1:3:200",
                BOTH + ";5002197:0:0:0:1"}) {
            assertThrows(IllegalArgumentException.class, () -> PetPickupRules.parse(row, false));
        }
        var cap = PetPickupRules.parse("5002360:0:0:60:40", true).forItem(5002360);
        assertEquals(30, cap.reach(30));
        assertEquals(60, cap.reach(200));
        assertFalse(cap.allows(true));
        assertFalse(cap.allows(false));
    }
}
