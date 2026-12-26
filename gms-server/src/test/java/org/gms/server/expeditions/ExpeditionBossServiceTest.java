package org.gms.server.expeditions;

import com.alibaba.fastjson2.JSONObject;
import org.gms.config.GameConfig;
import org.gms.dao.entity.GameConfigDO;
import org.gms.exception.BizException;
import org.gms.service.ConfigService;
import org.gms.service.ExpeditionBossService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Timestamp;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExpeditionBossServiceTest {
    @Test
    void announcementNameAndJointBattleHaveDistinctLabels() {
        assertEquals("蝙蝠怪(普通)", ExpeditionBossService.typeName("BALROG_NORMAL"));
        assertEquals("巨魔蝙蝠怪(简单)", ExpeditionBossService.typeName("BALROG_EASY"));
        assertEquals("斯卡利昂与塔加(联合战)", ExpeditionBossService.typeName("SCARGA"));
    }

    @Test
    void bothWebClientsPreserveKillFilterPrecisionAndOptionalBounds() {
        var service = new ExpeditionBossService(mock(ConfigService.class));
        String second = "2024-02-29 09:08:07";
        try (var query = mockStatic(ExpeditionBossQueryStore.class)) {
            service.queryKills(0, 1, "BALROG_NORMAL", "蝙蝠怪", null, null, null, "test", null,
                    second, second, 0, 30);
            query.verify(() -> ExpeditionBossQueryStore.queryKills(0, 1, "BALROG_NORMAL", "蝙蝠怪",
                    null, null, null, "test", null, Timestamp.valueOf(second), Timestamp.valueOf(second + ".999"), 0, 30));

            service.queryKills(null, null, "SCARGA", null, null, null, null, null, null,
                    " " + second + ".001 ", second + ".123", 0, 100);
            query.verify(() -> ExpeditionBossQueryStore.queryKills(null, null, "SCARGA", null, null,
                    null, null, null, null, Timestamp.valueOf(second + ".001"), Timestamp.valueOf(second + ".123"), 0, 100));

            service.queryKills(null, null, null, null, null, null, null, null, null,
                    " ", second + ".000", 0, 30);
            query.verify(() -> ExpeditionBossQueryStore.queryKills(null, null, null, null, null,
                    null, null, null, null, null, Timestamp.valueOf(second), 0, 30));

            service.queryKills(null, null, null, null, null, null, null, null, null,
                    null, null, 0, 30);
            query.verify(() -> ExpeditionBossQueryStore.queryKills(null, null, null, null, null,
                    null, null, null, null, null, null, 0, 30));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"2025-02-29 00:00:00", "2024-02-29 24:00:00", "2024-02-29 00:00:00.1234",
            "not-a-date", "2024-02-29 00:00:00.002"})
    void malformedOrReversedTimeRangeNeverFallsBackToAnUnfilteredQuery(String from) {
        var service = new ExpeditionBossService(mock(ConfigService.class));
        try (var query = mockStatic(ExpeditionBossQueryStore.class)) {
            BizException error = assertThrows(BizException.class, () -> service.queryKills(null, null,
                    null, null, null, null, null, null, null, from, "2024-02-29 00:00:00.001", 0, 30));
            assertEquals(40002, error.getErrorCode());
            query.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "AKAYRUM, 阿卡伊勒, 140, 272030300, 272030400, 8860000",
            "VONBON, 半半, 125, 105200500, 105200111, 8910100",
            "PIERRE, 皮埃尔, 125, 105200600, 105200211, 8900100",
            "CQ, 血腥女王, 125, 105200700, 105200311, 8920100",
            "VELLUM, 贝伦, 125, 105200800, 105200411, 8930100"
    })
    void serviceAndGameShareMapsAndLiveDailyLimit(String name, String label, int level, int lobby, int field, int mob) {
        var service = new ExpeditionBossService(mock(ConfigService.class));
        String key = "expedition.daily_limit." + name.toLowerCase(Locale.ROOT);
        try (var config = mockStatic(GameConfig.class)) {
            config.when(() -> GameConfig.getValueProp("server", key)).thenReturn(new JSONObject());
            config.when(() -> GameConfig.getServerInt(key)).thenReturn(3);
            var row = service.getTypes().stream().filter(m -> name.equals(m.get("type"))).findFirst().orElseThrow();
            assertEquals(label, row.get("nameZh"));
            assertEquals(level, row.get("minLevel"));
            assertEquals(6, row.get("minSize"));
            assertEquals(lobby, row.get("lobbyMapId"));
            assertEquals(field, row.get("mapId"));
            assertEquals(mob, row.get("bossMobId"));
            assertEquals(3, row.get("dailyLimit"));
            assertEquals(false, row.get("limitEnabled"));
            assertEquals(0, row.get("effectiveDailyLimit"));
            config.when(() -> GameConfig.getServerBoolean("use_enable_daily_expeditions")).thenReturn(true);
            assertTrue(service.getTypes().stream().anyMatch(m -> name.equals(m.get("type"))
                    && Integer.valueOf(3).equals(m.get("effectiveDailyLimit"))));
            assertEquals(3, ExpeditionBossLog.BossLogEntry.valueOf(name).entries());
        }
    }

    @Test
    void explicitZeroOverridesLegacyDefaultsAndInvalidTypesNeverWrite() {
        var store = mock(ConfigService.class);
        var service = new ExpeditionBossService(store);
        assertFalse(service.setDailyLimit("UNKNOWN", 2, "test"));
        assertFalse(service.setDailyLimit("ARIANT", 2, "test"));
        assertFalse(service.setDailyLimit("CQ", -1, "test"));
        assertFalse(service.setDailyLimit("VONBON", 100, "test"));
        verifyNoInteractions(store);
        try (var config = mockStatic(GameConfig.class); var events = mockStatic(ExpeditionEventStore.class)) {
            var existing = GameConfigDO.builder().id(1L).configType("server")
                    .configCode("expedition.daily_limit.zakum").build();
            when(store.loadGameConfigs()).thenReturn(List.of(existing));
            var key = existing.getConfigCode();
            config.when(() -> GameConfig.getValueProp("server", key)).thenReturn(null, new JSONObject());
            assertTrue(service.setDailyLimit("ZAKUM", 0, "test"));
            verify(store).updateConfig(argThat(d -> Long.valueOf(1).equals(d.getId()) && "0".equals(d.getConfigValue())));
            events.verify(() -> ExpeditionEventStore.logOp("test", "SET_LIMIT", "ZAKUM", null, "2->0"));
        }
    }
}
