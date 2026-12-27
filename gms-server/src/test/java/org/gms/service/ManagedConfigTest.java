package org.gms.service;

import org.gms.controller.ElementalConfigController;
import org.gms.dao.entity.GameConfigDO;
import org.gms.dao.entity.LangResourcesDO;
import org.gms.dao.mapper.GameConfigMapper;
import org.gms.model.dto.GameConfigReqDTO;
import org.gms.model.dto.SubmitBody;
import org.gms.property.ServiceProperty;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ManagedConfigTest {
    @Test void rejectsUnknownClassesAndOutOfRangeValues() {
        assertDoesNotThrow(() -> ConfigService.requireValidValue("java.lang.Byte", "127"));
        assertThrows(org.gms.exception.BizException.class, () -> ConfigService.requireValidValue("java.lang.Byte", "128"));
        assertThrows(org.gms.exception.BizException.class, () -> ConfigService.requireValidValue("java.lang.Float", "NaN"));
        assertThrows(org.gms.exception.BizException.class, () -> ConfigService.requireValidValue("other", "1"));
        assertThrows(org.gms.exception.BizException.class, () -> ConfigService.requireValidValue(null, "1"));
    }

    @Test void exportPreservesGapsInWorldIds() throws Exception {
        var mapper = mock(GameConfigMapper.class);
        var service = new ConfigService(mapper, null, null);
        var world = new org.gms.dao.entity.GameConfigDO();
        world.setConfigCode("exp_rate");
        world.setConfigType("world");
        world.setConfigSubType("2");
        world.setConfigClazz("java.lang.Integer");
        world.setConfigValue("7");
        when(mapper.selectAll()).thenReturn(java.util.List.of(world));
        var data = service.exportYml().getBody().getInputStream();
        java.util.Map<?, ?> doc = new org.yaml.snakeyaml.Yaml().load(data);
        var gms = (java.util.Map<?, ?>) doc.get("gms");
        var settings = (java.util.Map<?, ?>) gms.get("world");
        var worlds = (java.util.List<?>) settings.get("worlds");
        assertEquals(3, worlds.size());
        assertEquals(java.util.Map.of(), worlds.get(0));
        assertEquals(java.util.Map.of("exp_rate", 7), worlds.get(2));
    }

    @Test void valuesStayIntactAndNoRestartBeforeCommit() throws Exception {
        var mapper = mock(GameConfigMapper.class);
        var service = new ConfigService(mapper, null, null);
        var input = mock(MultipartFile.class);
        when(input.getOriginalFilename()).thenReturn("config.yml");
        when(input.getInputStream()).thenReturn(new java.io.ByteArrayInputStream(
                "gms:\n  world:\n    worlds: [{exp_rate: 2}]\n  server:\n    title: \"O'Neil\"\n    use_custom_keyset: true\n"
                        .getBytes(StandardCharsets.UTF_8)));
        when(mapper.selectAll()).thenReturn(java.util.List.of(
                GameConfigDO.builder().configType("world").configSubType("0").configCode("exp_rate")
                        .configClazz("java.lang.Integer").build(),
                GameConfigDO.builder().configType("server").configCode("use_custom_keyset").configClazz("java.lang.Boolean").build(),
                GameConfigDO.builder().configType("server").configCode("title").configClazz("java.lang.String").build()));
        when(mapper.importServerValue("title", "O'Neil")).thenReturn(1);
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertEquals(1, service.importYml(input));
            verify(mapper).importServerValue("title", "O'Neil");
            verify(mapper).importServerValue("use_custom_keyset", "true");
            verify(mapper).importWorldValue("0", "exp_rate", "2");
            assertEquals(1, TransactionSynchronizationManager.getSynchronizations().size());
        } finally {
            // Simulate rollback: never call afterCommit or start the game server.
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test void configListQueryJoinsByConfigCodeWithDescFallbackAndFilter() {
        var props = new ServiceProperty();
        props.setLanguage("zh-CN");
        var service = new ConfigService(mock(GameConfigMapper.class), props, mock(LangResourceService.class));
        var req = GameConfigReqDTO.builder()
                .type("server")
                .subType("Core")
                .filter("大区")
                .build();

        String sql = service.buildConfigListQuery(req).toSQL();
        assertTrue(sql.contains("COALESCE(NULLIF(lang_resources.lang_value, ''), game_config.config_desc)"),
                "Expected COALESCE fallback in SELECT: " + sql);
        assertTrue(sql.contains("`lang_resources`.`lang_code` = `game_config`.`config_code`")
                        || sql.contains("lang_resources.lang_code = game_config.config_code"),
                "Expected LEFT JOIN on lang_code = config_code: " + sql);
        assertFalse(sql.contains("`lang_resources`.`lang_code` = `game_config`.`config_desc`")
                        || sql.contains("lang_resources.lang_code = game_config.config_desc"),
                "Must not join lang_code against config_desc: " + sql);
        assertTrue(sql.contains("config_desc` LIKE") || sql.contains("config_desc LIKE"),
                "Expected keyword filter to include game_config.config_desc: " + sql);
    }

    @Test void addAndUpdateConfigSyncDescriptionsToBothTables() {
        var mapper = mock(GameConfigMapper.class);
        var props = new ServiceProperty();
        props.setLanguage("zh-CN");
        var langService = mock(LangResourceService.class);
        var service = new ConfigService(mapper, props, langService);

        when(mapper.selectListByQuery(any())).thenReturn(List.of());
        var newRow = GameConfigDO.builder()
                .configType("server")
                .configSubType("Core")
                .configClazz("java.lang.Integer")
                .configCode("test_desc_sync_key")
                .configValue("42")
                .configDesc("  测试参数说明  ")
                .build();
        service.addConfig(newRow);

        var langCaptor = ArgumentCaptor.forClass(LangResourcesDO.class);
        verify(langService).insertOrUpdateI18n(langCaptor.capture());
        assertEquals("test_desc_sync_key", langCaptor.getValue().getLangCode());
        assertEquals("测试参数说明", langCaptor.getValue().getLangValue());
        assertEquals("zh-CN", langCaptor.getValue().getLangType());

        var insertCaptor = ArgumentCaptor.forClass(GameConfigDO.class);
        verify(mapper).insertSelective(insertCaptor.capture());
        assertEquals("测试参数说明", insertCaptor.getValue().getConfigDesc());

        // 更新时传入新说明：双表同步
        var existing = GameConfigDO.builder()
                .id(101L)
                .configType("server")
                .configSubType("Core")
                .configClazz("java.lang.Integer")
                .configCode("test_desc_sync_key")
                .configValue("42")
                .configDesc("测试参数说明")
                .build();
        when(mapper.selectOneById(101L)).thenReturn(existing);
        service.updateConfig(GameConfigDO.builder()
                .id(101L)
                .configValue("99")
                .configDesc("更新后的中文说明")
                .build());

        var updateCaptor = ArgumentCaptor.forClass(GameConfigDO.class);
        verify(mapper).update(updateCaptor.capture());
        assertEquals("99", updateCaptor.getValue().getConfigValue());
        assertEquals("更新后的中文说明", updateCaptor.getValue().getConfigDesc());
        verify(langService, times(2)).insertOrUpdateI18n(langCaptor.capture());
        assertEquals("更新后的中文说明", langCaptor.getValue().getLangValue());

        // 更新时不传 configDesc（null）：保留原说明，不写空到 lang_resources
        service.updateConfig(GameConfigDO.builder()
                .id(101L)
                .configValue("100")
                .build());
        verify(langService, times(2)).insertOrUpdateI18n(any());
        verify(mapper, times(2)).update(updateCaptor.capture());
        assertNull(updateCaptor.getValue().getConfigDesc());
    }

    @Test void elementalConfigUpdatePreservesChineseDescAndRepairsCodePlaceholder() {
        var mapper = mock(GameConfigMapper.class);
        var controller = new ElementalConfigController(mapper);

        // 已有中文说明：更新值时不覆盖 configDesc
        when(mapper.selectListByQuery(any())).thenReturn(List.of(GameConfigDO.builder()
                .id(7L)
                .configType("elemental")
                .configSubType("system")
                .configClazz("java.lang.Boolean")
                .configCode("enabled")
                .configValue("true")
                .configDesc("自定义中文说明")
                .build()));
        var body = new SubmitBody<Map<String, String>>();
        body.setData(Map.of("enabled", "false"));
        controller.updateConfig(body);

        var updateCaptor = ArgumentCaptor.forClass(GameConfigDO.class);
        verify(mapper).update(updateCaptor.capture());
        assertNull(updateCaptor.getValue().getConfigDesc());

        // 历史被覆盖成英文 code：保存时自动恢复默认中文说明
        when(mapper.selectListByQuery(any())).thenReturn(List.of(GameConfigDO.builder()
                .id(8L)
                .configType("elemental")
                .configSubType("system")
                .configClazz("java.lang.Integer")
                .configCode("switch_cooldown_ms")
                .configValue("1000")
                .configDesc("switch_cooldown_ms")
                .build()));
        var body2 = new SubmitBody<Map<String, String>>();
        body2.setData(Map.of("switch_cooldown_ms", "1500"));
        controller.updateConfig(body2);

        verify(mapper, times(2)).update(updateCaptor.capture());
        assertTrue(updateCaptor.getValue().getConfigDesc().contains("左轮切弹"));
    }
}
