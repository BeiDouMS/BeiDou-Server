package org.gms.net.server.handlers.login;

import org.gms.client.Client;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.creator.JobType;
import org.gms.client.creator.novice.JobTypeCreator;
import org.gms.config.GameConfig;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.provider.Data;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.server.ItemInformationProvider;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class CreationAvailabilityTest {
    private static final Map<Integer, Integer> MODERN = Map.of(
            0, 100002, 1, 100001, 2, 100003, 3, 100004, 4, 100008, 5, 100005, 13, 100013, 22, 100022);
    private static final int ORIGINAL = 0x1f;

    private MockedStatic<DataProviderFactory> providers;

    @BeforeEach
    void isolateAppearanceAndSkillTables() {
        // 只验证创建分发，192 入口仍会初始化 083 外观校验器。离线测试不依赖部署目录。
        var provider = mock(DataProvider.class);
        var empty = mock(Data.class);
        when(empty.getChildByPath(anyString())).thenReturn(empty);
        when(provider.getData(anyString())).thenReturn(empty);
        providers = mockStatic(DataProviderFactory.class);
        providers.when(() -> DataProviderFactory.getDataProvider(any())).thenReturn(provider);
    }

    @AfterEach
    void releaseProvider() {
        providers.close();
    }

    private static MockedStatic<GameConfig> settings(Map<String, Boolean> flags) {
        var config = mockStatic(GameConfig.class);
        config.when(() -> GameConfig.getServerBoolean(anyString())).thenAnswer(i ->
                flags.getOrDefault(i.getArgument(0), false));
        config.when(() -> GameConfig.getServerBoolean(anyString(), anyBoolean())).thenAnswer(i ->
                flags.getOrDefault(i.getArgument(0), i.getArgument(1)));
        return config;
    }

    private static boolean allowed(int code) {
        return CreationAvailability.canCreate(code, JobType.fromPacketJob(code));
    }

    private static void assertBothFormats(int expected) {
        assertEquals(expected, CreationAvailability.classicMask());
        MODERN.forEach((classic, modern) -> {
            boolean enabled = (expected & (1 << classic)) != 0;
            assertEquals(enabled, allowed(classic), "083 " + classic);
            assertEquals(enabled, allowed(modern), "192 " + modern);
        });
    }

    @Test
    void legacyDefaultsAndIndependentFlagsRespectTheAdventurerSwitch() {
        var flags = new HashMap<String, Boolean>();
        flags.put("enable_knights_of_cygnus", true);
        flags.put("enable_adventurers", true);
        flags.put("enable_the_lord_of_war", true);
        try (var config = settings(flags);
             var skills = mockStatic(SkillFactory.class);
             var gear = mockStatic(ItemInformationProvider.class)) {
            assertBothFormats(ORIGINAL | (1 << 13));
            flags.put("enable_cannoneer", false);
            assertBothFormats(ORIGINAL);
            flags.put("enable_cannoneer", true);
            flags.put("enable_pathfinder", true);
            flags.put("enable_adventurers", false);
            assertBothFormats(ORIGINAL & ~(1 << 1));
            flags.replaceAll((k, v) -> false);
            flags.put("enable_evan", false);
            flags.put("enable_dual_blade", false);
            assertBothFormats(0);
            for (JobType type : JobType.values()) {
                int code = JobType.JOB_OFFSET + type.getType();
                if (!MODERN.containsValue(code)) assertTrue(allowed(code), type.name());
            }
            for (int invalid : new int[]{-1, 6, 8, 32, 33, 45, 54, 100030, Integer.MAX_VALUE}) {
                assertFalse(allowed(invalid));
            }
            skills.verifyNoInteractions();
            gear.verifyNoInteractions();
        }
    }

    @Test
    void missingSkillsOrUnusableEquipmentBlockOnlyTheirOwnRoute() {
        var flags = new HashMap<>(Map.of("enable_adventurers", true, "enable_mercedes", true, "enable_pathfinder", true));
        var ranks = new HashMap<Integer, Skill>();
        Map.of(3011004, 20, 3300002, 10, 3311002, 20, 3320002, 20,
                23001000, 20, 23001002, 10, 23101000, 20, 23111000, 20, 23121000, 30).forEach((id, rank) -> {
            var template = mock(Skill.class);
            when(template.getMaxLevel()).thenReturn(rank);
            ranks.put(id, template);
        });
        var gear = mock(ItemInformationProvider.class);
        when(gear.itemExists(anyInt())).thenReturn(true);
        when(gear.getEquipLevelReq(anyInt())).thenReturn(10);
        try (var config = settings(flags);
             var skills = mockStatic(SkillFactory.class);
             var items = mockStatic(ItemInformationProvider.class)) {
            skills.when(() -> SkillFactory.getSkill(anyInt())).thenAnswer(i -> ranks.get((int) i.getArgument(0)));
            items.when(ItemInformationProvider::getInstance).thenReturn(gear);
            int common = (1 << 1) | (1 << 3) | (1 << 4) | (1 << 13);
            int both = common | (1 << 5) | (1 << 22);
            assertBothFormats(both);
            flags.put("enable_adventurers", false);
            assertBothFormats((1 << 3) | (1 << 4) | (1 << 5));
            flags.put("enable_adventurers", true);
            var missing = ranks.remove(23111000);
            assertBothFormats(common | (1 << 22));
            ranks.put(23111000, missing);
            when(gear.getEquipLevelReq(1353700)).thenReturn(11);
            assertBothFormats(common | (1 << 5));
            when(gear.itemExists(1522000)).thenReturn(false);
            assertBothFormats(common);
            when(gear.getEquipLevelReq(1353700)).thenReturn(10);
            when(gear.itemExists(1522000)).thenReturn(true);
            assertBothFormats(both);
        }
    }

    private static InPacket request(int code) {
        var packet = mock(InPacket.class);
        when(packet.readString()).thenReturn("Maple22");
        when(packet.readInt()).thenReturn(code, 20000, 30000, 0, 0, 1040002, 1060002, 1072001, 1302000);
        return packet;
    }

    @Test
    void closingAfterSelectionRejectsBothCreationPacketsWithoutLeavingLogin() {
        var flags = new HashMap<>(Map.of("enable_adventurers", true));
        var handler = new CreateCharHandler();
        try (var config = settings(flags); var creator = mockStatic(JobTypeCreator.class)) {
            assertTrue((CreationAvailability.classicMask() & (1 << 13)) != 0);
            flags.put("enable_cannoneer", false);
            for (int code : new int[]{13, 100013, 5, 100005, 22, 100022}) {
                var client = mock(Client.class);
                handler.handlePacket(request(code), client);
                var reply = ArgumentCaptor.forClass(Packet.class);
                verify(client).sendPacket(reply.capture());
                assertArrayEquals(PacketCreator.creationUnavailable().getBytes(), reply.getValue().getBytes());
                verifyNoMoreInteractions(client);
            }
            creator.verifyNoInteractions();
            flags.put("enable_cannoneer", true);
            for (int code : new int[]{13, 100013, 100000}) {
                var client = mock(Client.class);
                handler.handlePacket(request(code), client);
                JobType type = code == 100000 ? JobType.RESISTANCE : JobType.CANNONEER;
                creator.verify(() -> JobTypeCreator.createCharacter(client, "Maple22", type, 20000, 30000,
                        0, 1040002, 1060002, 1072001, 1302000, 0));
            }
        }
    }
}
