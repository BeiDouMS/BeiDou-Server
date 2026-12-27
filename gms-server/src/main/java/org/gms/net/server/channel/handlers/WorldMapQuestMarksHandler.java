package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.OutPacket;
import org.gms.server.quest.Quest;
import org.gms.service.MobMapCountService;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 世界地图任务标记快照请求（C→S 0x11E → S→C 0x17C）。
 *
 * 打开/切换大地图分区时客户端带 prefix(=mapid/10000000) 请求，服务端按角色实时
 * canStart/canComplete 判定该分区每张地图是否有“可接(灯泡)/可交付(书)”任务，
 * 以位标志回包：int prefix / short mapCount / mapCount×{int mapid, byte flags(bit0=可接,bit1=可交付)}。
 *
 * 与 095 CWorldMapDlg::SetWorldMap（QuestMark 动画层）行为等价；本端口径为服务端权威判定（2B）。
 */
public final class WorldMapQuestMarksHandler extends AbstractPacketHandler {

    private static final long CACHE_TTL_MS = 750L;
    private record CacheEntry(long expiresAt, byte[] payload) {}
    private static final ConcurrentHashMap<String, CacheEntry> CACHE = new ConcurrentHashMap<>();

    @Override
    public void handlePacket(InPacket p, Client c) {
        int prefix = p.readInt();
        if (prefix < 0 || prefix > 214) return;
        MobMapCountService.whenReady(c, MobMapCountService.Request.QUEST, prefix, WorldMapQuestMarksHandler::send);
    }

    private static void send(Client c, int prefix) {
        Character self = c.getPlayer();
        if (self == null) return;

        String cacheKey = self.getId() + ":" + prefix + ":" + self.getLevel() + ":" + self.getJob();
        long now = System.currentTimeMillis();
        CacheEntry cached = CACHE.get(cacheKey);
        byte[] payload;
        if (!MobMapCountService.ready()) {
            payload = serialize(prefix, Map.of());
        } else if (cached != null && now < cached.expiresAt()) {
            payload = cached.payload();
        } else {
            var locations = MobMapCountService.npcsInRegion(prefix);
            // Checking a prerequisite can lazily add it to the live Quest registry.
            payload = serialize(prefix, locations.isEmpty() ? Map.of()
                    : collect(self, locations, Quest.getAllQuests().toArray(Quest[]::new)));
            CACHE.values().removeIf(e -> now >= e.expiresAt());
            CACHE.put(cacheKey, new CacheEntry(now + CACHE_TTL_MS, payload));
        }

        OutPacket out = OutPacket.create(SendOpcode.WORLD_MAP_QUEST_MARKS);
        out.writeBytes(payload);
        c.sendPacket(out);
    }

    static Map<Integer, Integer> collect(Character self, Map<Integer, List<Integer>> locations, Quest[] quests) {
        Map<Integer, Integer> flags = new TreeMap<>();
        for (Quest q : quests) {
            try {
                if (q == null) continue;
                // 接取和交付可能是不同 NPC。同一 NPC 可在不同地图出现，分区外不做任务判定。
                int start = q.getNpcRequirement(false);
                var starts = locations.get(start);
                if (starts != null && q.canStart(self, start, false)) {
                    for (int map : starts) flags.merge(map, 1, (a, b) -> a | b);
                }
                int end = q.getNpcRequirement(true);
                var ends = locations.get(end);
                if (ends != null && q.canComplete(self, end, false)) {
                    for (int map : ends) flags.merge(map, 2, (a, b) -> a | b);
                }
            } catch (RuntimeException ignored) {
                // 单个异常任务不应截断后续地图标记。
            }
        }
        return flags;
    }

    /** 0x17C 包体保持大端。客户端拒收 mapCount >= 10000 或实际长度与计数不符的包。 */
    static byte[] serialize(int prefix, Map<Integer, Integer> flagsByMap) {
        // int prefix(4) + short count(2) + count×{int mapid(4) + byte flags(1)}
        int count = Math.min(9999, flagsByMap.size());
        byte[] buf = new byte[6 + count * 5];
        putInt(buf, 0, prefix);
        putShort(buf, 4, count);
        int off = 6;
        for (Map.Entry<Integer, Integer> e : flagsByMap.entrySet()) {
            if (off == buf.length) break;
            putInt(buf, off, e.getKey());
            buf[off + 4] = e.getValue().byteValue();
            off += 5;
        }
        return buf;
    }

    private static void putInt(byte[] b, int off, int v) {
        b[off] = (byte) (v >>> 24);
        b[off + 1] = (byte) (v >>> 16);
        b[off + 2] = (byte) (v >>> 8);
        b[off + 3] = (byte) v;
    }

    private static void putShort(byte[] b, int off, int v) {
        b[off] = (byte) (v >>> 8);
        b[off + 1] = (byte) v;
    }
}
