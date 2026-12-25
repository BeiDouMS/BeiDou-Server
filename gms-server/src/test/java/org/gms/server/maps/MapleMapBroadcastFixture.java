package org.gms.server.maps;

import io.netty.buffer.Unpooled;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.manager.ServerManager;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.channel.handlers.MovePlayerHandler;
import org.gms.net.server.coordinator.world.MonsterAggroCoordinator;

import java.util.Arrays;
import java.util.Collection;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockConstruction;

/**
 * 独立 JVM 中只建立地图、角色和内存接收端。绕过会访问 Spring、世界和脚本的进图流程，
 * 仅在发布给工作线程之前填充原有两张集合。可直接搭配优化前的 MapleMap 做同条件对照。
 */
final class MapleMapBroadcastFixture {
    private final MovePlayerHandler handler = new MovePlayerHandler();
    final MapleMap map;
    final Sink[] clients;

    @SuppressWarnings("unchecked")
    MapleMapBroadcastFixture(int size) throws ReflectiveOperationException {
        assertNull(ServerManager.getApplicationContext(), "Run in a separate JVM without Spring");
        // 构造仇恨管理器会依赖 Server 单例及其 Spring Bean，本场景不生成怪物或调度任务。
        try (var ignored = mockConstruction(MonsterAggroCoordinator.class)) {
            map = new MapleMap(100000000, 0, 1, 100000000, 1);
        }
        var constructor = Character.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        var audience = MapleMap.class.getDeclaredField("characters");
        audience.setAccessible(true);
        var objects = MapleMap.class.getDeclaredField("mapobjects");
        objects.setAccessible(true);
        var characters = (Collection<Character>) audience.get(map);
        var mapObjects = (Map<Integer, MapObject>) objects.get(map);
        clients = new Sink[size];
        for (int i = 0; i < size; i++) {
            Character chr = constructor.newInstance();
            chr.setId(i + 1);
            chr.setMap(map);
            chr.setMapId(map.getId());
            clients[i] = new Sink(chr);
            chr.setClient(clients[i]);
            assertTrue(characters.add(chr));
            assertNull(mapObjects.put(chr.getId(), chr));
        }
        assertEquals(size, map.getMapPlayers().size());
        assertEquals(size, map.getMapObjects().size());
        assertEquals(size, Arrays.stream(clients).mapToLong(Client::getSessionId).distinct().count());
    }

    /** MovePlayerHandler 跳过的九字节头，一条绝对移动命令，速度/落脚点为零，姿态 2、时长 100ms。 */
    void move(int index, int x, int y) {
        var input = Unpooled.buffer(24, 24);
        try {
            input.writeZero(9).writeByte(1).writeByte(0).writeShortLE(x).writeShortLE(y)
                    .writeZero(6).writeByte(2).writeShortLE(100);
            handler.handlePacket(new ByteBufInPacket(input), clients[index]);
        } finally {
            input.release();
        }
    }

    /** 替换网络出口，模拟每个连接独立串行接收。慢端每八次尝试只消费一条，队满拒收且计数。 */
    static final class Sink extends Client {
        static final int CAPACITY = 32;
        private final Character player;
        private Packet[] queue;
        private int head;
        int attempts, accepted, consumed, rejected, queued, highWater;
        Packet last;
        Runnable beforeSend;

        Sink(Character player) {
            super(Type.CHANNEL, player.getId(), "127.0.0.1", null, 0, 1);
            this.player = player;
        }

        @Override
        public Character getPlayer() {
            return player;
        }

        void reset(boolean slow) {
            attempts = accepted = consumed = rejected = queued = highWater = head = 0;
            last = null;
            queue = slow ? new Packet[CAPACITY] : null;
        }

        @Override
        public void sendPacket(Packet packet) {
            if (beforeSend != null) beforeSend.run();
            synchronized (this) {
                attempts++;
                if (queue == null) {
                    consumed++;
                } else {
                    if (attempts % 8 == 0 && queued > 0) {
                        queue[head] = null;
                        head = (head + 1) % CAPACITY;
                        consumed++;
                        queued--;
                    }
                    if (queued == CAPACITY) {
                        rejected++;
                        return;
                    }
                    queue[(head + queued) % CAPACITY] = packet;
                    highWater = Math.max(highWater, ++queued);
                }
                accepted++;
                last = packet;
            }
        }
    }
}
