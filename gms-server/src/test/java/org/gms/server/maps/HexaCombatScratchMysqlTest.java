package org.gms.server.maps;

import io.netty.buffer.Unpooled;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.HexaSkillUse;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.channel.handlers.AbstractDealDamageHandler.AttackInfo;
import org.gms.net.server.channel.handlers.CloseRangeDamageHandler;
import org.gms.net.server.channel.handlers.HexaMatrixHandler;
import org.gms.server.StatEffect;
import org.gms.service.HexaMatrixService;
import org.gms.support.HexaMeleeFixture;
import org.gms.support.OfflineSkillContext;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 从 XY 矩阵请求到旧档攻击权限。使用独立回环 MySQL，技能模板和网络出口离线提供。 */
@ExtendWith(OfflineSkillContext.class)
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class HexaCombatScratchMysqlTest extends HexaMeleeFixture {
    private static final int FIRST = 38191, SECOND = 38192;
    private static final int SKILL = 1141500, CORE = 10000000;

    @Test @Timeout(150)
    void activationPersistsOnceAndOnlyItsOwnerCanMeleeAfterReload() throws Exception {
        var source = MapleMapNetworkCombatTest.scratchDataSource();
        String schema = "bd_hexa_combat_" + UUID.randomUUID().toString().replace("-", "");
        try (var control = source.getConnection(); var ddl = control.createStatement()) {
            MapleMapNetworkCombatTest.verifyInstance(control);
            ddl.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try (AutoCloseable cleanup = () -> ddl.execute("DROP DATABASE " + schema);
                 var db = MapleMapNetworkCombatTest.inCatalog(source, schema);
                 var observer = source.getConnection();
                 var connections = mockStatic(DatabaseConnection.class);
                 var factory = mockStatic(SkillFactory.class)) {
                MapleMapNetworkCombatTest.verifyInstance(observer);
                assertEquals(schema, observer.getCatalog());
                setup(db);
                connections.when(DatabaseConnection::getConnection).thenAnswer(call -> source.getConnection());
                var skill = new Skill(SKILL);
                var lower = mock(StatEffect.class);
                for (int i = 1; i < 30; i++) skill.addLevelEffect(lower);
                var max = mock(StatEffect.class);
                skill.addLevelEffect(max);
                factory.when(() -> SkillFactory.getSkill(SKILL)).thenReturn(skill);

                var granted = new Hero(FIRST);
                granted.player.getEditableSkills().put(skill, new SkillEntry((byte) 30, 30, -1));
                granted.activate(SKILL, true);
                int rowId = onlyRow(observer);
                granted.activate(CORE, false);
                assertEquals(rowId, onlyRow(observer));

                // 不带原来的 skills 行重建角色。查询必须重新从矩阵表恢复该角色的技能。
                var old = HexaMatrixService.getSkills(FIRST);
                HexaMatrixService.clearCache(FIRST);
                var owner = new Hero(FIRST);
                var other = new Hero(SECOND);
                owner.query(true);
                assertNotSame(old, HexaMatrixService.getSkills(FIRST));
                assertFalse(owner.player.getSkills().containsKey(skill));
                other.activate(SKILL, false);
                other.query(false);
                assertEquals(30, HexaSkillUse.level(owner.player, skill));
                assertEquals(0, HexaSkillUse.level(other.player, skill));
                var attack = new AttackInfo();
                attack.skill = SKILL;
                attack.skilllevel = 30;
                assertSame(max, attack.getAttackEffect(owner.player, null));
                assertNull(attack.getAttackEffect(other.player, null));
                other.rejectMelee();

                // 沿用重载角色的真实等级读取与矩阵缓存，只替换地图和战斗环境。
                var fighter = spy(owner.player);
                prepareCombat(owner.client, fighter, max);
                attack(owner.client, 0x12);
                verify(max).applyTo(fighter);
                verify(map).hitMonster(fighter, target, 60L);
                verify(fighter).addCooldown(eq(SKILL), anyLong(), eq(360_000L));
                attack(owner.client, 0x12);
                verify(max).applyTo(fighter);
                verify(map).hitMonster(any(), any(), anyLong());
                assertEquals(rowId, onlyRow(observer));
            } finally {
                HexaMatrixService.clearCache(FIRST);
                HexaMatrixService.clearCache(SECOND);
            }
        }
    }

    private static void setup(Connection db) throws SQLException {
        var migration = new ResourceDatabasePopulator();
        migration.setCommentPrefixes("--", "#");
        for (var file : List.of("V1.0.6__create_characters", "V1.11.38__hexa")) {
            migration.addScript(new ClassPathResource("db/migration/" + file + ".sql"));
        }
        migration.populate(db);
        try (var sql = db.prepareStatement("INSERT INTO characters(id,accountid,name) VALUES(?,?,?)")) {
            for (int id : new int[]{FIRST, SECOND}) {
                sql.setInt(1, id);
                sql.setInt(2, id);
                sql.setString(3, id == FIRST ? "HeroOne" : "HeroTwo");
                assertEquals(1, sql.executeUpdate());
            }
        }
    }

    private static int onlyRow(Connection observer) throws SQLException {
        try (var sql = observer.createStatement();
             var rows = sql.executeQuery("SELECT id,charid,skillid,slv,enabled,disabled FROM hexaskills")) {
            assertTrue(rows.next());
            assertEquals(FIRST, rows.getInt("charid"));
            assertEquals(SKILL, rows.getInt("skillid"));
            assertEquals(30, rows.getInt("slv"));
            assertEquals(1, rows.getInt("enabled"));
            assertEquals(0, rows.getInt("disabled"));
            int id = rows.getInt("id");
            assertFalse(rows.next());
            return id;
        }
    }

    private static final class Hero {
        final Client client = mock(Client.class);
        final Character player = Character.getDefault(client);
        final ArrayDeque<Packet> replies = new ArrayDeque<>();

        Hero(int id) {
            player.setId(id);
            player.setJob(Job.HERO);
            player.setLevel(260);
            when(client.getPlayer()).thenReturn(player);
            doAnswer(call -> {
                replies.add(call.getArgument(0));
                return null;
            }).when(client).sendPacket(any(Packet.class));
        }

        void request(int type, int value) {
            var data = Unpooled.buffer(8, 8).writeIntLE(type).writeIntLE(value);
            try {
                new HexaMatrixHandler().handlePacket(new ByteBufInPacket(data), client);
                assertFalse(data.isReadable());
            } finally {
                data.release();
            }
        }

        ByteBuffer next(SendOpcode opcode) {
            var reply = ByteBuffer.wrap(replies.remove().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(opcode.getValue(), Short.toUnsignedInt(reply.getShort()));
            return reply;
        }

        void activate(int id, boolean success) {
            request(0, id);
            var result = next(SendOpcode.HEXA_MATRIX_ACTIVATE_RESULT);
            assertEquals(success ? 0 : 1, result.get());
            assertFalse(result.hasRemaining());
            var message = next(SendOpcode.HEXA_MESSAGE);
            assertEquals(0, message.getInt());
            assertEquals(success ? HexaMatrixService.CODE_OK : HexaMatrixService.CODE_INVALID_STATE, message.getInt());
            assertEquals(CORE, message.getInt());
            assertFalse(message.hasRemaining());
            if (success) {
                var update = next(SendOpcode.HEXA_SKILL_UPDATE);
                checkSkill(update);
                assertFalse(update.hasRemaining());
                checkInfo(true);
            }
            assertTrue(replies.isEmpty());
        }

        void query(boolean active) {
            request(7, 0);
            checkInfo(active);
            assertTrue(replies.isEmpty());
        }

        void checkInfo(boolean active) {
            var info = next(SendOpcode.HEXA_MATRIX_INFORMATION);
            assertEquals(active ? 1 : 0, info.getInt());
            if (active) checkSkill(info);
            assertEquals(0, info.getInt()); // 属性核心数
            assertEquals(0, info.getInt()); // 碎片
            assertFalse(info.hasRemaining());
        }

        void checkSkill(ByteBuffer packet) {
            assertEquals(SKILL, packet.getInt());
            assertEquals(30, packet.getInt());
            assertEquals(1, packet.get());
            assertEquals(0, packet.get());
        }

        void rejectMelee() {
            // 未授权角色在读取近战技能号后即应被拒，无须解析目标或扣费。
            var data = Unpooled.buffer(6, 6).writeByte(0).writeByte(0x11).writeIntLE(SKILL);
            try {
                new CloseRangeDamageHandler().handlePacket(new ByteBufInPacket(data), client);
                assertFalse(data.isReadable());
                assertArrayEquals(PacketCreator.enableActions().getBytes(), replies.remove().getBytes());
                assertTrue(replies.isEmpty());
            } finally {
                data.release();
            }
        }
    }
}
