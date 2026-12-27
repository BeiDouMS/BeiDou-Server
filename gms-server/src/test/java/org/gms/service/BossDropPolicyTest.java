package org.gms.service;

import com.mybatisflex.core.query.QueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.gms.controller.BossDropController;
import org.gms.dao.entity.GameConfigDO;
import org.gms.dao.mapper.GameConfigMapper;
import org.gms.dao.mapper.persistence.ExpeditionEventDataMapper;
import org.gms.exception.BizException;
import org.gms.model.dto.SubmitBody;
import org.gms.server.expeditions.ExpeditionType;
import org.gms.service.BossDropPolicy.Rule;
import org.gms.service.BossDropPolicy.Scope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BossDropPolicyTest {
    private static final int BOSS = 8910100, BATTLE = 105200111;
    private final GameConfigMapper mapper = mock(GameConfigMapper.class);
    private final ExpeditionEventDataMapper audit = mock(ExpeditionEventDataMapper.class);
    private final PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    private final List<GameConfigDO> rows = new ArrayList<>();
    private final BossDropSettings service = new BossDropSettings(mapper, audit, tx);

    @BeforeEach void setup() {
        when(tx.getTransaction(any())).thenAnswer(inv -> new SimpleTransactionStatus());
        when(mapper.selectListByQuery(any(QueryWrapper.class))).thenReturn(rows);
        when(mapper.insertSelective(any(GameConfigDO.class))).thenAnswer(inv -> {
            GameConfigDO row = inv.getArgument(0);
            row.setId((long) rows.size() + 1);
            rows.add(row);
            return 1;
        });
        when(mapper.update(any(GameConfigDO.class))).thenAnswer(inv -> {
            GameConfigDO row = inv.getArgument(0);
            rows.set(row.getId().intValue() - 1, row);
            return 1;
        });
        when(mapper.deleteById(anyLong())).thenAnswer(inv ->
                rows.removeIf(row -> row.getId().equals(inv.getArgument(0))) ? 1 : 0);
        when(audit.logOpInsertExpeditionBossOpLog(anyString(), anyString(), anyString(), isNull(), anyString())).thenReturn(1);
        service.run(null);
    }

    @AfterEach void clear() {
        BossDropPolicy.publish(Map.of());
    }

    private Map<String, Object> form(int mob, int map, String mode) {
        var data = new HashMap<String, Object>();
        data.put("revision", service.list().revision());
        data.put("mobId", mob);
        data.put("mapId", map);
        if (mode != null) {
            data.put("mode", mode);
            data.put("personalItems", List.of());
            data.put("sharedItems", List.of());
        }
        return data;
    }

    @Test void globalBossMapPrecedenceSurvivesReloadAndResetsIndividually() {
        assertFalse(service.list().globalConfigured());
        assertTrue(BossDropPolicy.resolve(BOSS, BATTLE).sharedOnly());
        service.change(form(0, 0, "INDEPENDENT"), false, "staff");
        service.change(form(BOSS, 0, "SHARED"), false, "staff");
        var form = form(BOSS, BATTLE, "MIXED");
        form.put("personalItems", List.of(0, 1002001));
        form.put("sharedItems", List.of(4000000));
        service.change(form, false, "staff");
        verify(audit).logOpInsertExpeditionBossOpLog("staff", "SET_DROP", BOSS + "@" + BATTLE, null,
                "INHERIT -> MIXED;0,1002001;4000000");
        BossDropPolicy.publish(Map.of());
        service.run(null);
        assertTrue(service.list().globalConfigured());
        assertEquals(2, service.list().overrides().size());
        assertTrue(BossDropPolicy.resolve(BOSS + 1, BATTLE).personal(0));
        assertTrue(BossDropPolicy.resolve(BOSS, BATTLE + 1).sharedOnly());
        var snapshot = BossDropPolicy.resolve(BOSS, BATTLE);
        assertTrue(snapshot.personal(0));
        assertTrue(snapshot.personal(1002001));
        assertFalse(snapshot.personal(1002002));
        assertFalse(snapshot.personal(4000000));
        assertTrue(snapshot.personal(4000001));
        service.change(form(BOSS, BATTLE, "INDEPENDENT"), false, "staff");
        assertTrue(BossDropPolicy.resolve(BOSS, BATTLE).personal(4000000));
        assertFalse(snapshot.personal(4000000));
        service.change(form(BOSS, BATTLE, null), true, "staff");
        assertTrue(BossDropPolicy.resolve(BOSS, BATTLE).sharedOnly());
        service.change(form(BOSS, 0, null), true, "staff");
        assertTrue(BossDropPolicy.resolve(BOSS, BATTLE).personal(0));
        service.change(form(0, 0, null), true, "staff");
        assertTrue(BossDropPolicy.resolve(BOSS, BATTLE).sharedOnly());
        assertTrue(rows.isEmpty());
    }

    @Test void rejectsStaleAndInvalidWritesIncludingAccidentalGlobals() {
        var stale = form(0, 0, "INDEPENDENT");
        service.change(form(0, 0, "MIXED"), false, "staff");
        assertThrows(BizException.class, () -> service.change(stale, false, "staff"));
        for (Object value : List.of(-1, 10_000_000, 1.5, "0", 0)) {
            var bad = form(BOSS, BATTLE, "MIXED");
            bad.put("mobId", value);
            assertThrows(BizException.class, () -> service.change(bad, false, "staff"));
        }
        var bad = form(BOSS, BATTLE, "MIXED");
        bad.remove("mapId");
        assertThrows(BizException.class, () -> service.change(bad, false, "staff"));
        bad.put("mapId", BATTLE);
        bad.put("personalItems", List.of(0, 0));
        assertThrows(BizException.class, () -> service.change(bad, false, "staff"));
        bad.put("personalItems", List.of(0));
        bad.put("sharedItems", List.of(0));
        assertThrows(BizException.class, () -> service.change(bad, false, "staff"));
        assertThrows(BizException.class, () -> service.change(bad, true, "staff"));
        verify(tx, times(1)).commit(any());
    }

    @Test void failedAuditAndCommitNeverPublishUncommittedRules() {
        when(audit.logOpInsertExpeditionBossOpLog(anyString(), anyString(), anyString(), isNull(), anyString())).thenReturn(0, 1);
        assertThrows(BizException.class, () -> service.change(form(0, 0, "INDEPENDENT"), false, "staff"));
        verify(tx).rollback(any());
        assertTrue(BossDropPolicy.resolve(BOSS, BATTLE).sharedOnly());
        rows.clear(); // Mock mapper does not implement transactions.
        doThrow(new IllegalStateException("commit")).when(tx).commit(any());
        assertThrows(IllegalStateException.class, () -> service.change(form(0, 0, "INDEPENDENT"), false, "staff"));
        assertTrue(BossDropPolicy.resolve(BOSS, BATTLE).sharedOnly());
    }

    @Test void mixedDefaultsAndCodecUseAnImmutableBoundedSet() {
        var plain = Rule.mixed(Set.of(), Set.of());
        assertFalse(plain.personal(0));
        assertFalse(plain.personal(1302000));
        assertTrue(plain.personal(2000001));
        var ids = new HashSet<>(IntStream.range(9000000, 9000030).boxed().collect(Collectors.toSet()));
        var mixed = Rule.mixed(ids, Set.of());
        ids.clear();
        assertThrows(UnsupportedOperationException.class, () -> mixed.personalItems().clear());
        assertEquals(30, mixed.personalItems().size());
        String value = BossDropSettings.encode(mixed);
        assertTrue(value.length() <= 256);
        assertEquals(mixed, BossDropSettings.decode(value));
        assertThrows(IllegalArgumentException.class, () -> Rule.mixed(mixed.personalItems(), Set.of(0)));
        assertThrows(IllegalArgumentException.class, () -> BossDropSettings.decode("MIXED;0;0"));
        assertThrows(IllegalArgumentException.class, () -> BossDropSettings.decode("INDEPENDENT;2000000;"));
        assertThrows(IllegalArgumentException.class, () -> new Scope(0, BATTLE));
    }

    @Test void ordinaryConfigurationCrudCannotWriteReservedRules() {
        ConfigService generic = new ConfigService(mapper, null, null);
        var row = GameConfigDO.builder().id(7L).configType("BOSS_DROP").configValue("bad").build();
        when(mapper.selectOneById(7L)).thenReturn(row);
        assertThrows(BizException.class, () -> generic.addConfig(row));
        assertThrows(BizException.class, () -> generic.updateConfig(row));
        assertThrows(BizException.class, () -> generic.deleteConfig(7L));
        assertThrows(BizException.class, () -> generic.addConfig(GameConfigDO.builder().configCode("boss.drop.0.0").build()));
        verify(mapper, never()).deleteById(anyLong());
        verify(mapper, never()).insertSelective(any(GameConfigDO.class));
        verify(mapper, never()).update(any(GameConfigDO.class));
    }

    @Test void everyListedExpeditionHasASettlementPreset() {
        for (ExpeditionType type : ExpeditionType.values()) {
            if (!ExpeditionBossService.isPartyQuest(type.name())) {
                assertFalse(ExpeditionBossService.dropTargets(type).isEmpty(), type.name());
            }
        }
        assertEquals(240060200, ExpeditionBossService.dropTargets(ExpeditionType.HORNTAIL).getFirst().mapId());
        assertEquals(2, ExpeditionBossService.dropTargets(ExpeditionType.SCARGA).size());
    }

    @Test void webEnvelopeRoundTripsArrayExceptionsAndUsesAuthenticatedOperator() throws Exception {
        var previous = SecurityContextHolder.getContext();
        var context = SecurityContextHolder.createEmptyContext();
        var actor = mock(Authentication.class);
        when(actor.getName()).thenReturn("operator");
        context.setAuthentication(actor);
        SecurityContextHolder.setContext(context);
        try {
            var controller = new BossDropController(service);
            var json = new ObjectMapper();
            var form = form(BOSS, 0, "MIXED");
            form.put("sharedItems", List.of(4000000));
            var body = json.writeValueAsBytes(Map.of("requestId", "change-1", "data", form));
            SubmitBody<Map<String, Object>> request = json.readValue(body, new TypeReference<>() {});
            assertEquals("change-1", controller.setDropRule(request).getResponseId());
            var data = json.readTree(json.writeValueAsBytes(controller.getDropRules())).path("data");
            assertEquals("SHARED", data.path("global").path("mode").asText());
            assertEquals(4000000, data.path("overrides").get(0).path("sharedItems").get(0).asInt());
            assertFalse(data.path("globalConfigured").asBoolean());
            verify(audit).logOpInsertExpeditionBossOpLog("operator", "SET_DROP", BOSS + "@0", null, "INHERIT -> MIXED;;4000000");
            request.setData(form(BOSS, 0, null));
            assertTrue(controller.resetDropRule(request).getData());
            assertTrue(controller.getDropRules().getData().overrides().isEmpty());
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    @Test void externalChangesAndDuplicateStorageNeverGetOverwritten() {
        var stale = form(BOSS, 0, "INDEPENDENT");
        var row = GameConfigDO.builder().id(7L).configType("boss_drop").configCode("boss.drop.0.0")
                .configValue("MIXED;;").build();
        rows.add(row);
        assertThrows(BizException.class, () -> service.change(stale, false, "staff"));
        assertTrue(service.list().globalConfigured());
        assertTrue(BossDropPolicy.resolve(BOSS, BATTLE).personal(4000000));
        var fresh = form(BOSS, 0, "INDEPENDENT");
        rows.add(row);
        assertThrows(BizException.class, () -> service.change(fresh, false, "staff"));
        assertThrows(BizException.class, service::list);
        verifyNoInteractions(audit);
    }
}
