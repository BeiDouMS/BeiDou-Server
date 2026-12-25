package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.OutPacket;
import org.gms.server.maps.MapFactory;
import org.gms.server.quest.Quest;

import java.util.LinkedHashMap;
import java.util.Map;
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

    /** npcId → mapId 缓存：getMapIdByLifeId 每次全表扫 WZ，首次建表后复用。 */
    private static final ConcurrentHashMap<Integer, Integer> NPC_MAP_CACHE = new ConcurrentHashMap<>();

    @Override
    public void handlePacket(InPacket p, Client c) {
        int prefix = p.readInt();
        Character self = c.getPlayer();
        if (self == null || prefix < 0) {
            return;
        }

        String cacheKey = self.getId() + ":" + prefix + ":" + self.getLevel() + ":" + self.getJob();
        long now = System.currentTimeMillis();
        CacheEntry cached = CACHE.get(cacheKey);
        byte[] payload;
        if (cached != null && now < cached.expiresAt()) {
            payload = cached.payload();
        } else {
            // mapId → flags（bit0=可接, bit1=可交付），只保留本分区
            Map<Integer, Integer> flagsByMap = new LinkedHashMap<>();
            // Checking a prerequisite can lazily add it to the live Quest registry.
            for (Quest q : Quest.getAllQuests().toArray(Quest[]::new)) {
                try {
                    if (q == null) continue;
                    int startNpc = q.getNpcRequirement(false);
                    int endNpc = q.getNpcRequirement(true);
                    // Passive map lookups must not send failure notices to chat.
                    boolean canAccept = startNpc > 0 && q.canStart(self, startNpc, false);
                    boolean canComplete = endNpc > 0 && q.canComplete(self, endNpc, false);
                    if (!canAccept && !canComplete) continue;

                    int npcId = canAccept ? startNpc : endNpc;
                    Integer mapId = npcToMap(npcId);
                    if (mapId == null || mapId <= 0) continue;
                    if (mapId / 10000000 != prefix) continue; // 只发当前分区

                    int flags = flagsByMap.getOrDefault(mapId, 0);
                    if (canAccept) flags |= 0x01;
                    if (canComplete) flags |= 0x02;
                    flagsByMap.put(mapId, flags);
                } catch (RuntimeException ignored) {
                    // 单个异常任务不应截断后续地图标记。
                }
            }
            payload = serialize(prefix, flagsByMap);
            CACHE.values().removeIf(e -> now >= e.expiresAt());
            CACHE.put(cacheKey, new CacheEntry(now + CACHE_TTL_MS, payload));
        }

        OutPacket out = OutPacket.create(SendOpcode.WORLD_MAP_QUEST_MARKS);
        out.writeBytes(payload);
        c.sendPacket(out);
    }

    /** 序列化为客户端可读的定长包体（与 handler 读取顺序严格对齐）。 */
    private static byte[] serialize(int prefix, Map<Integer, Integer> flagsByMap) {
        // int prefix(4) + short count(2) + count×{int mapid(4) + byte flags(1)}
        byte[] buf = new byte[6 + flagsByMap.size() * 5];
        putInt(buf, 0, prefix);
        putShort(buf, 4, flagsByMap.size());
        int off = 6;
        for (Map.Entry<Integer, Integer> e : flagsByMap.entrySet()) {
            putInt(buf, off, e.getKey());
            buf[off + 4] = e.getValue().byteValue();
            off += 5;
        }
        return buf;
    }

    /** npcId → mapId，带缓存；getMapIdByLifeId 只取首次命中的地图（已知限制）。 */
    private static Integer npcToMap(int npcId) {
        Integer hit = NPC_MAP_CACHE.get(npcId);
        if (hit != null) return hit > 0 ? hit : null;
        try {
            String s = MapFactory.getMapIdByLifeId(npcId);
            int v = Integer.parseInt(s);
            NPC_MAP_CACHE.put(npcId, v);
            return v > 0 ? v : null;
        } catch (Exception e) {
            NPC_MAP_CACHE.put(npcId, -1);
            return null;
        }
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
