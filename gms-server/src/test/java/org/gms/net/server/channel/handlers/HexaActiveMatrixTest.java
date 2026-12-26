package org.gms.net.server.channel.handlers;

import io.netty.buffer.Unpooled;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.HexaSkillUse;
import org.gms.client.inventory.HexaSkill;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.dao.model.StoreRow;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.packet.Packet;
import org.gms.provider.DataDirectoryEntry;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.server.StatEffect;
import org.gms.service.HexaMatrixService;
import org.gms.service.persistence.HexaDataService;
import org.gms.service.persistence.HexaDataService.SaveSkillsInsertHexaskillsRow;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class HexaActiveMatrixTest {
    private static final int SKILL = 1141500;
    private static final int CORE = 10000000;
    private static final int CID = 37742;

    private static void dispatch(Client client, int type, int id) {
        var data = Unpooled.buffer(16);
        try {
            data.writeIntLE(type).writeIntLE(id);
            if (type == 1) data.writeIntLE(1).writeIntLE(0);
            if (type == 7) data.writeIntLE(0);
            new HexaMatrixHandler().handlePacket(new ByteBufInPacket(data), client);
        } finally {
            data.release();
        }
    }

    private static ByteBuffer reply(SendOpcode opcode, int bodySize) {
        return ByteBuffer.allocate(2 + bodySize).order(ByteOrder.LITTLE_ENDIAN).putShort((short) opcode.getValue());
    }

    @Test
    void activationUpdatesOnlyTheGrantedHeroAndSurvivesAColdQuery() throws SQLException {
        var client = mock(Client.class);
        // 首次创建角色会初始化 GameConstants，离线测试不依赖地图目录和 Spring 服务。
        Character hero;
        try (var providers = mockStatic(DataProviderFactory.class)) {
            var empty = mock(DataProvider.class);
            when(empty.getRoot()).thenReturn(mock(DataDirectoryEntry.class));
            providers.when(() -> DataProviderFactory.getDataProvider(any())).thenReturn(empty);
            hero = Character.getDefault(client);
        }
        hero.setId(CID);
        when(client.getPlayer()).thenReturn(hero);
        var skill = new Skill(SKILL);
        var effect = mock(StatEffect.class);
        for (int level = 1; level <= 30; level++) skill.addLevelEffect(effect);
        hero.getEditableSkills().put(skill, new SkillEntry((byte) 30, 30, -1));

        // 仅替换存储边界。激活、去重、事务确认、快照序列化和重新加载都走正式代码。
        var store = mock(HexaDataService.class);
        var connection = mock(Connection.class);
        var autoCommit = new AtomicBoolean(true);
        when(store.connection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenAnswer(call -> autoCommit.get());
        doAnswer(call -> {
            autoCommit.set(call.getArgument(0));
            return null;
        }).when(connection).setAutoCommit(anyBoolean());
        var rows = new ArrayList<StoreRow>();
        when(store.loadSkillsSelectHexaskills(CID)).thenReturn(rows);
        doAnswer(call -> {
            for (var saved : call.<List<SaveSkillsInsertHexaskillsRow>>getArgument(0)) {
                var row = new StoreRow();
                row.putAll(Map.of("id", 1, "charid", saved.charid(), "skillid", saved.skillid(),
                        "slv", saved.slv(), "enabled", saved.enabled(), "disabled", saved.disabled()));
                rows.add(row);
            }
            return null;
        }).when(store).saveSkillsInsertHexaskillsBatch(anyList());

        try (var factory = mockStatic(SkillFactory.class);
             var storage = mockStatic(HexaDataService.class)) {
            factory.when(() -> SkillFactory.getSkill(SKILL)).thenReturn(skill);
            storage.when(HexaDataService::open).thenReturn(store);
            storage.when(() -> HexaDataService.using(connection)).thenReturn(store);
            dispatch(client, 0, SKILL);
            dispatch(client, 0, CORE);
            verify(store).saveSkillsInsertHexaskillsBatch(List.of(new SaveSkillsInsertHexaskillsRow(CID, SKILL, 30, 1, 0)));
            verify(store, times(1)).saveSkillsInsertHexaskillsBatch(anyList());

            HexaMatrixService.clearCache(CID);
            // 模拟旧档只有矩阵行。回查不能从原授权的技能表拿到等级。
            hero.getEditableSkills().remove(skill);
            dispatch(client, 7, 0);
            verify(store, times(2)).loadSkillsSelectHexaskills(CID);
            assertEquals(30, HexaSkillUse.level(hero, skill));

            var packets = ArgumentCaptor.forClass(Packet.class);
            verify(client, times(7)).sendPacket(packets.capture());
            var sent = packets.getAllValues();
            byte[] entry = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(SKILL).putInt(30).put((byte) 1).put((byte) 0).array();
            byte[] info = reply(SendOpcode.HEXA_MATRIX_INFORMATION, 22)
                    .putInt(1).put(entry).putInt(0).putInt(0).array();
            assertArrayEquals(reply(SendOpcode.HEXA_MATRIX_ACTIVATE_RESULT, 1).put((byte) 0).array(), sent.get(0).getBytes());
            assertArrayEquals(reply(SendOpcode.HEXA_MESSAGE, 12).putInt(0).putInt(0).putInt(CORE).array(), sent.get(1).getBytes());
            assertArrayEquals(reply(SendOpcode.HEXA_SKILL_UPDATE, 10).put(entry).array(), sent.get(2).getBytes());
            assertArrayEquals(info, sent.get(3).getBytes());
            assertArrayEquals(reply(SendOpcode.HEXA_MATRIX_ACTIVATE_RESULT, 1).put((byte) 1).array(), sent.get(4).getBytes());
            assertArrayEquals(reply(SendOpcode.HEXA_MESSAGE, 12).putInt(0).putInt(HexaMatrixService.CODE_INVALID_STATE)
                    .putInt(CORE).array(), sent.get(5).getBytes());
            assertArrayEquals(info, sent.get(6).getBytes());
        } finally {
            HexaMatrixService.clearCache(CID);
        }
    }

    @Test
    void existingCoreAndClientSkillRequestsResolveToTheSameGrantedCore() {
        var client = mock(Client.class);
        var hero = mock(Character.class);
        when(client.getPlayer()).thenReturn(hero);
        when(hero.getId()).thenReturn(CID);
        Skill skill = new Skill(SKILL);
        skill.addLevelEffect(mock(StatEffect.class));
        when(hero.getSkills()).thenReturn(Map.of(skill, new SkillEntry((byte) 30, 30, -1)));
        try (var factory = mockStatic(SkillFactory.class);
             var service = mockStatic(HexaMatrixService.class)) {
            factory.when(() -> SkillFactory.getSkill(SKILL)).thenReturn(skill);
            dispatch(client, 0, SKILL);
            dispatch(client, 0, CORE);
            service.verify(() -> HexaMatrixService.activate(CID, CORE), times(2));
            verify(client, times(6)).sendPacket(any());
        }
    }

    @Test
    void activationCannotTurnTemporaryOrPartialGrantsIntoPermanentFullLevels() {
        var client = mock(Client.class);
        var hero = mock(Character.class);
        when(client.getPlayer()).thenReturn(hero);
        when(hero.getId()).thenReturn(CID);
        Skill skill = new Skill(SKILL);
        skill.addLevelEffect(mock(StatEffect.class));
        try (var factory = mockStatic(SkillFactory.class);
             var service = mockStatic(HexaMatrixService.class)) {
            factory.when(() -> SkillFactory.getSkill(SKILL)).thenReturn(skill);
            dispatch(client, 0, SKILL);
            when(hero.getSkills()).thenReturn(Map.of(skill, new SkillEntry((byte) 30, 30, Long.MAX_VALUE)));
            dispatch(client, 0, CORE);
            when(hero.getSkills()).thenReturn(Map.of(skill, new SkillEntry((byte) 1, 30, -1)));
            dispatch(client, 0, SKILL);
            service.verifyNoInteractions();
            verify(client, times(6)).sendPacket(any());
        }
    }

    @Test
    void legacyActiveRecordRemainsAvailableToExistingEnforcementPath() {
        var client = mock(Client.class);
        var hero = mock(Character.class);
        when(client.getPlayer()).thenReturn(hero);
        when(hero.getId()).thenReturn(CID);
        Skill skill = new Skill(SKILL);
        skill.addLevelEffect(mock(StatEffect.class));
        try (var factory = mockStatic(SkillFactory.class);
             var service = mockStatic(HexaMatrixService.class)) {
            factory.when(() -> SkillFactory.getSkill(SKILL)).thenReturn(skill);
            dispatch(client, 1, SKILL);
            service.verifyNoInteractions();
            when(hero.getSkillLevel(SKILL)).thenReturn(1);
            service.when(() -> HexaMatrixService.getSkills(CID))
                    .thenReturn(List.of(new HexaSkill(SKILL, 1)));
            dispatch(client, 1, SKILL);
            dispatch(client, 1, CORE);
            service.verify(() -> HexaMatrixService.enforce(CID, CORE, 1, 0), times(2));
        }
    }
}
