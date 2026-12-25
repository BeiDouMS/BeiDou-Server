package org.gms.service;

import org.gms.dao.entity.GameConfigDO;
import org.gms.dao.mapper.GameConfigMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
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
}
