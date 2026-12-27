package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.Stat;
import org.gms.config.DamageLinesConfig;
import org.gms.constants.skills.ILArchMage;
import org.gms.manager.ServerManager;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.server.coordinator.world.MonsterAggroCoordinator;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.server.StatEffect;
import org.gms.server.life.Element;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.gms.service.VCoreService;

import java.awt.Point;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.LongAdder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.withSettings;

/**
 * 仅供无 Spring 的独立压测 JVM。数据模板、技能等级与客户端报伤由测试构造，
 * 施法解析、技能效果、扣蓝、扣血与地图广播由生产处理链完成。
 */
final class EncryptedSkillScene implements AutoCloseable {
    private static final int TARGETS = 3;
    private static final int MOB_HP = 200_000_000;
    private static final int PLAYER_HP = 5000, PLAYER_MP = 10000;
    private static final int STANCE = 2, SPEED = 4;
    private final MapleMapBroadcastFixture scene;
    private final Monster[] monsters = new Monster[TARGETS];
    private final LongAdder[] hpPackets = {new LongAdder(), new LongAdder(), new LongAdder()};
    private final LongAdder[] statPackets = {new LongAdder(), new LongAdder()};
    private final int[] oids = new int[TARGETS];
    private final boolean longLines;
    private final boolean sustained;
    private final Field registry;
    private final Object original;
    private final Skill[] skills = new Skill[2];
    private final Set<Integer> prepared = new HashSet<>();
    private final Map<Integer, Boolean> loaded;

    EncryptedSkillScene(MapleMapBroadcastFixture scene) throws Exception {
        this(scene, 0);
    }

    /** 长测场景的每个玩家最多施放 3000 次，保留旧夹具的技能量值与伤害序列。 */
    @SuppressWarnings("unchecked")
    EncryptedSkillScene(MapleMapBroadcastFixture scene, int rounds) throws Exception {
        if (rounds < 0 || rounds > 3000) throw new IllegalArgumentException("Invalid round count");
        sustained = rounds > 0;
        longLines = DamageLinesConfig.isLongLines();
        assertNull(ServerManager.getApplicationContext(), "Requires an isolated JVM");
        this.scene = scene;
        assertEquals(100000000, scene.map.getId());
        if (sustained) {
            // 该夹具本来就没有世界与仇恨调度。长压保留相同返回值，避免记录上千万次 Mockito 调用。
            field(MapleMap.class, "aggroMonitor").set(scene.map,
                    mock(MonsterAggroCoordinator.class, withSettings().stubOnly()));
        }
        // V 核心为空的测试角色不应触发首次加载或外部数据库访问。
        loaded = (Map<Integer, Boolean>) field(VCoreService.class, "LOADED").get(null);
        registry = field(SkillFactory.class, "skills");
        try (var templates = mockStatic(DataProviderFactory.class)) {
            var empty = mock(DataProvider.class);
            templates.when(() -> DataProviderFactory.getDataProvider(any())).thenReturn(empty);
            original = registry.get(null);
            for (int i = 0; i < skills.length; i++) skills[i] = template(i);
            for (int i = 0; i < TARGETS; i++) {
                var stats = new MonsterStats();
                stats.setHp(monsterHp());
                var monster = new Monster(100100 + i, stats);
                monster.setMap(scene.map);
                // 无召唤物的隔离场景没有 World，跳过仅用于木偶可见性的频道延时任务。
                field(Monster.class, "availablePuppetUpdate").setBoolean(monster, false);
                monster.setPosition(new Point(25 * (i + 1), 40));
                scene.map.addMapObject(monster);
                for (var client : scene.clients) client.getPlayer().addVisibleMapObject(monster);
                monsters[i] = monster;
                oids[i] = monster.getObjectId();
            }
        }
        registry.set(null, Map.of(skills[0].getId(), skills[0], skills[1].getId(), skills[1], 12, new Skill(12)));
    }

    /** 纯收发端只持有协议所需目标号，绝不加载技能资源、地图或数据库。 */
    EncryptedSkillScene(int[] targetIds, boolean longLines) {
        if (targetIds.length != TARGETS) throw new IllegalArgumentException("Expected three monsters");
        for (int i = 0; i < TARGETS; i++) {
            if (targetIds[i] <= 0) throw new IllegalArgumentException("Invalid target");
            for (int j = 0; j < i; j++) {
                if (targetIds[i] == targetIds[j]) throw new IllegalArgumentException("Duplicate target");
            }
            oids[i] = targetIds[i];
        }
        this.longLines = longLines;
        sustained = true;
        scene = null;
        registry = null;
        original = null;
        loaded = Map.of();
    }

    int[] targetIds() { return oids.clone(); }

    boolean longLines() { return longLines; }

    private int monsterHp() { return sustained ? 1_500_000_000 : MOB_HP; }

    private int maxMp() { return sustained ? 32000 : PLAYER_MP; }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field result = type.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }

    private static int skillId(int round) {
        return (round & 1) == 0 ? ILArchMage.BIG_BANG : ILArchMage.CHAIN_LIGHTNING;
    }

    private static int hits(int round) {
        return (round & 1) == 0 ? 5 : 1;
    }

    private static int cost(int round) {
        return (round & 1) == 0 ? 8 : 12;
    }

    private int remainingMp(int casts) {
        return maxMp() - (casts + 1) / 2 * cost(0) - casts / 2 * cost(1);
    }

    private static Skill template(int round) throws ReflectiveOperationException {
        var skill = new Skill(skillId(round));
        skill.setElement(round == 0 ? Element.NEUTRAL : Element.LIGHTING);
        skill.setAnimationTime(500);
        var effect = new StatEffect();
        field(StatEffect.class, "skill").setBoolean(effect, true);
        field(StatEffect.class, "sourceid").setInt(effect, skill.getId());
        field(StatEffect.class, "level").setInt(effect, 1);
        // 与 loadFromData 的默认哨兵保持一致。0 表示传送至地图 0 或固定伤害 0。
        field(StatEffect.class, "moveTo").setInt(effect, -1);
        field(StatEffect.class, "duration").setInt(effect, -1);
        field(StatEffect.class, "fixdamage").setInt(effect, -1);
        field(StatEffect.class, "mpCon").setShort(effect, (short) cost(round));
        field(StatEffect.class, "matk").setShort(effect, (short) 110);
        field(StatEffect.class, "attackCount").setInt(effect, hits(round));
        field(StatEffect.class, "mobCount").setInt(effect, TARGETS);
        field(StatEffect.class, "damage").setInt(effect, 100);
        field(StatEffect.class, "statups").set(effect, List.of());
        field(StatEffect.class, "monsterStatus").set(effect, Map.of());
        field(StatEffect.class, "lt").set(effect, new Point(-200, -100));
        field(StatEffect.class, "rb").set(effect, new Point(200, 100));
        skill.addLevelEffect(effect);
        return skill;
    }

    /** populate 后、网络工作线程启动前串行调用。 */
    void prepare(Character player) {
        int id = player.getId();
        assertSame(scene.clients[id - 1].getPlayer(), player);
        assertNull(loaded.putIfAbsent(id, true), "Unexpected VCore state");
        applyScene(player, id);
    }

    synchronized void prepareEntered(Character player) {
        int id = player.getId();
        assertSame(scene.clients[id - 1].getPlayer(), player);
        loaded.putIfAbsent(id, true);
        applyScene(player, id);
    }

    private void applyScene(Character player, int id) {
        assertTrue(prepared.add(id));
        try {
            field(Character.class, "job").set(player, Job.IL_ARCHMAGE);
            field(Character.class, "level").setInt(player, 150);
            field(Character.class.getSuperclass(), "attrInt").setInt(player, 700);
            field(Character.class, "localint_").setInt(player, 700);
            field(Character.class, "localmagic").setInt(player, 900);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Cannot initialize mage", ex);
        }
        player.loadHpMpPoolsFromDb(PLAYER_HP, maxMp(), PLAYER_HP, maxMp());
        player.setPosition(new Point(id % 101, 40));
        player.getEditableSkills().clear();
        for (var skill : skills) {
            player.getEditableSkills().put(skill, new SkillEntry((byte) 1, 1, -1));
            assertEquals(1, player.getSkillLevel(skill));
        }
        assertEquals(2, player.getEditableSkills().size());
    }

    private int damage(int actorId, int round, int target, int hit) {
        // 三个目标分别编码轮次的四位，避免长压伤害线性增长。单段最高 118，
        // 1000 人各施放 3000 次，每只怪至多承受 1,062,000,000 伤害。
        if (sustained) return 42 + actorId % 48 + ((round >>> (target * 4)) & 15) + target * 5 + hit;
        return 100 + actorId % 64 + round * 2 + target * 3 + hit;
    }

    private static int charge(int round) {
        return 900 + round;
    }

    /** 含入站操作码，按运行时伤害行格式写入，蓄力技能在技能号后额外携带蓄力值。 */
    byte[] request(int actorId, int round) {
        int lines = hits(round);
        boolean charged = (round & 1) == 0;
        int length = 25 + (charged ? 4 : 0) + TARGETS * (22 + lines * (longLines ? 12 : 4));
        var packet = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
        packet.putShort((short) RecvOpcode.MAGIC_ATTACK.getValue()).put((byte) 0)
                .put((byte) (TARGETS << 4 | lines)).putInt(skillId(round));
        if (charged) packet.putInt(charge(round));
        packet.putLong(0).put((byte) 0).put((byte) 0).put((byte) STANCE).put((byte) 0)
                .put((byte) SPEED).putInt(0);
        for (int i = 0; i < TARGETS; i++) {
            packet.putInt(oids[i]);
            packet.position(packet.position() + 14);
            for (int line = 0; line < lines; line++) {
                int amount = damage(actorId, round, i, line);
                packet.putInt(amount);
                if (longLines) packet.putLong(amount);
            }
            packet.putInt(0);
        }
        if (packet.hasRemaining()) throw new AssertionError("Incomplete cast");
        return packet.array();
    }

    /** 服务端按 Map 迭代目标，不能依赖顺序，必须每只恰好一次并逐段校验。 */
    void verifyAttack(byte[] plain, int actorId, int round) {
        var packet = ByteBuffer.wrap(plain).order(ByteOrder.LITTLE_ENDIAN);
        int lines = hits(round);
        if (packet.getShort() != SendOpcode.MAGIC_ATTACK.getValue() || packet.getInt() != actorId
                || packet.get() != (TARGETS << 4 | lines) || packet.get() != 0x5b || packet.get() != 1
                || packet.getInt() != skillId(round) || packet.get() != 0 || packet.get() != 0
                || packet.get() != STANCE || packet.get() != SPEED || packet.get() != 10 || packet.getInt() != 0) {
            throw new AssertionError("Invalid MAGIC_ATTACK header actor=" + actorId + " round=" + round);
        }
        int seen = 0;
        for (int i = 0; i < TARGETS; i++) {
            int index = target(packet.getInt());
            if ((seen & (1 << index)) != 0 || packet.get() != 0) throw new AssertionError("Bad target");
            seen |= 1 << index;
            for (int line = 0; line < lines; line++) {
                int amount = damage(actorId, round, index, line);
                if (packet.getInt() != amount || (longLines && packet.getLong() != amount)) {
                    throw new AssertionError("Damage mismatch actor=" + actorId + " round=" + round);
                }
            }
        }
        if ((round & 1) == 0 && (packet.remaining() < Integer.BYTES || packet.getInt() != charge(round))) {
            throw new AssertionError("Invalid MAGIC_ATTACK charge");
        }
        verifyAppearance(packet, round);
    }

    // 083 原段及蓄力字段之后是 XY12。夹具使用默认皮肤、普通抗性，大爆炸无属性、连环闪电为雷。
    // 纯压测端不引入游戏资源或服务端元素系统，逐目标检查，禁止跳过未知尾字节。
    void verifyAppearance(ByteBuffer packet, int round) {
        if (packet.remaining() != 9 + 6 * TARGETS || packet.getInt() != 0x32315958
                || packet.getInt() != 0 || packet.get() != TARGETS) {
            throw new AssertionError("Invalid XY12 header");
        }
        int seen = 0;
        int element = (round & 1) == 0 ? 0 : 3;
        for (int i = 0; i < TARGETS; i++) {
            int bit = 1 << target(packet.getInt());
            if ((seen & bit) != 0 || packet.get() != element || packet.get() != 0) {
                throw new AssertionError("Invalid XY12 target for round " + round);
            }
            seen |= bit;
        }
    }

    private int target(int objectId) {
        for (int i = 0; i < TARGETS; i++) if (oids[i] == objectId) return i;
        throw new AssertionError("Unknown monster " + objectId);
    }

    int verifyHp(int monsterId, int percent) {
        if (percent < 1 || percent > 100) throw new AssertionError("Invalid monster HP " + percent);
        int index = target(monsterId);
        hpPackets[index].increment();
        return 1 << index;
    }

    void verifyStats(byte[] plain, int actorId, int round) {
        var packet = ByteBuffer.wrap(plain).order(ByteOrder.LITTLE_ENDIAN);
        if (packet.getShort() != SendOpcode.STAT_CHANGED.getValue() || packet.get() != 1
                || packet.getInt() != (Stat.HP.getValue() | Stat.MP.getValue())
                || packet.getInt() != PLAYER_HP || packet.getInt() != remainingMp(round + 1)
                || packet.hasRemaining()) {
            throw new AssertionError("Invalid STAT_CHANGED actor=" + actorId + " round=" + round);
        }
        statPackets[round & 1].increment();
    }

    /** 所有收发和存档任务结束后，分别核对每类技能的耗蓝回包、每个角色实际蓝量以及逐怪扣血。 */
    void verifyEnd(int players, int rounds) {
        verifyServerEnd(players, rounds);
        verifyClientEnd(players, rounds);
    }

    void verifyClientEnd(int players, int rounds) {
        assertEquals((long) players * ((rounds + 1) / 2), statPackets[0].sum());
        assertEquals((long) players * (rounds / 2), statPackets[1].sum());
        for (int i = 0; i < TARGETS; i++) {
            assertEquals((long) players * rounds, hpPackets[i].sum(), "Missing HP packet for monster " + i);
        }
    }

    void verifyServerEnd(int players, int rounds) {
        assertTrue(players <= scene.clients.length);
        assertEquals(players, prepared.size());
        assertTrue(rounds >= (sustained ? 1 : 2) && remainingMp(rounds) > 0);
        scene.map.runCharacterStatUpdate();
        long[] remaining = {monsterHp(), monsterHp(), monsterHp()};
        for (int actor = 0; actor < players; actor++) {
            Character player = scene.clients[actor].getPlayer();
            assertEquals(PLAYER_HP, player.getHp());
            assertEquals(remainingMp(rounds), player.getMp());
            for (int r = 0; r < rounds; r++) {
                for (int i = 0; i < TARGETS; i++) {
                    for (int line = 0; line < hits(r); line++) remaining[i] -= damage(player.getId(), r, i, line);
                }
            }
        }
        for (int i = 0; i < TARGETS; i++) {
            assertTrue(remaining[i] > 0, "Scenario exceeds monster HP");
            assertEquals(remaining[i], monsters[i].getHp(), "Monster " + i);
        }
    }

    @Override
    public void close() throws IllegalAccessException {
        if (registry != null) registry.set(null, original);
        for (int id : prepared) loaded.remove(id, true);
    }
}
