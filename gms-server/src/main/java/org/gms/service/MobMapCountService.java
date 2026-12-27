package org.gms.service;

import org.gms.client.Client;
import org.gms.provider.Data;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.wz.WZFiles;
import org.gms.server.ThreadManager;
import org.gms.server.maps.FieldDataResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.function.ObjIntConsumer;
import java.util.regex.Pattern;

/** 同一轮后台遍历构建怪物刷点与任务 NPC 地点。读包线程不读地图文件，也看不到半成品。 */
public final class MobMapCountService {
    private static final Logger log = LoggerFactory.getLogger(MobMapCountService.class);
    private static final Pattern LIFE_ID = Pattern.compile("[0-9]{1,9}");
    private static volatile Load current = new Load();

    private MobMapCountService() {}

    public static synchronized void start() {
        current.stop();
        Load load = new Load();
        current = load;
        try {
            ThreadManager.getInstance().newTask(() -> {
                try {
                    load.build(DataProviderFactory.getDataProvider(WZFiles.MAP));
                } catch (RuntimeException ex) {
                    load.fail(ex);
                }
            });
        } catch (RuntimeException ex) {
            load.fail(ex);
        }
    }

    public static void stop() {
        current.stop();
    }

    public static boolean ready() {
        return current.ready();
    }

    public static int count(int mobId, int mapId) {
        return countsFor(mobId).getOrDefault(mapId, 0);
    }

    public static Map<Integer, Integer> countsFor(int mobId) {
        return current.snapshot().mobs.getOrDefault(mobId, Map.of());
    }

    public static Map<Integer, List<Integer>> npcsInRegion(int prefix) {
        return current.snapshot().npcs.getOrDefault(prefix, Map.of());
    }

    /** 仅用于 GM 传送，兼容怪物和 NPC。任务标记须按 NPC 类型和当前分区查询。 */
    public static String firstMap(int lifeId) {
        Integer id = current.snapshot().first.get(lifeId);
        return id == null ? null : String.format(java.util.Locale.ROOT, "%09d", id);
    }

    public enum Request { QUEST, DROP }

    public static void whenReady(Client c, Request request, int arg, ObjIntConsumer<Client> send) {
        current.whenReady(c, request, arg, send);
    }

    // 回调只保存参数和处理器，不捕获会话。每个连接每个窗口只保留最后一次请求。
    private record Query(int playerId, int arg, ObjIntConsumer<Client> send) {}

    static final class Load {
        private enum State { LOADING, READY, FAILED, STOPPED }
        private final Map<Client, Map<Request, Query>> pending = new WeakHashMap<>();
        private volatile State state = State.LOADING;
        private volatile Index index = Index.EMPTY;

        Index snapshot() {
            return ready() ? index : Index.EMPTY;
        }

        boolean ready() {
            return state == State.READY;
        }

        synchronized void stop() {
            state = State.STOPPED;
            pending.clear();
        }

        void fail(RuntimeException ex) {
            if (state != State.LOADING) return;
            log.error("[MobMapCount] map index failed", ex);
            finish(Index.EMPTY, State.FAILED);
        }

        void whenReady(Client c, Request request, int arg, ObjIntConsumer<Client> send) {
            var player = c.getPlayer();
            if (player == null) return;
            synchronized (this) {
                if (state == State.STOPPED || (state == State.FAILED && request == Request.DROP)) return;
                if (state == State.LOADING) {
                    pending.computeIfAbsent(c, ignored -> new EnumMap<>(Request.class))
                            .put(request, new Query(player.getId(), arg, send));
                    return;
                }
            }
            send.accept(c, arg);
        }

        private boolean cancelled() {
            if (state != State.LOADING) return true;
            if (!Thread.currentThread().isInterrupted()) return false;
            fail(new IllegalStateException("Map index build interrupted"));
            return true;
        }

        void build(DataProvider provider) {
            Index result = new Index();
            var mapIds = FieldDataResolver.mapIds(provider.getRoot());
            int skipped = 0;
            for (int id : mapIds) {
                if (cancelled()) return;
                try {
                    result.add(id, FieldDataResolver.life(provider, id));
                } catch (RuntimeException invalid) {
                    skipped++;
                    log.warn("[MobMapCount] skipped map {}: {}", id, invalid.getMessage());
                }
            }
            if (cancelled()) return;
            result.freeze();
            log.info("[MobMapCount] indexed {} maps, skipped {}, {} monster IDs, {} NPC regions",
                    mapIds.size() - skipped, skipped, result.mobs.size(), result.npcs.size());
            finish(result, State.READY);
        }

        private void finish(Index result, State outcome) {
            Map<Client, Map<Request, Query>> queued;
            synchronized (this) {
                if (state != State.LOADING) return;
                index = result;
                state = outcome;
                queued = new HashMap<>(pending);
                pending.clear();
            }
            // 在已存在的后台任务中补发。不要在持锁期间查库、判断任务或写连接。
            queued.forEach((c, requests) -> requests.forEach((request, q) -> {
                // 掉落详情已先发过。任务标记即使没有索引也必须回空包结束等待。
                if (outcome == State.FAILED && request == Request.DROP) return;
                try {
                    var p = c.getPlayer();
                    if (state != State.STOPPED && c.isSessionActive() && p != null && p.getId() == q.playerId()
                            && p.getClient() == c && p.isLoggedInWorld()) {
                        q.send().accept(c, q.arg());
                    }
                } catch (RuntimeException e) {
                    log.warn("[MobMapCount] refresh failed for player {}", q.playerId(), e);
                }
            }));
        }
    }

    static final class Index {
        static final Index EMPTY = new Index();
        // 地图按编号递增扫描。NPC 在一张图出现多次只记一次，怪物保留每个刷点。
        final Map<Integer, Map<Integer, Integer>> mobs = new HashMap<>();
        final Map<Integer, Map<Integer, List<Integer>>> npcs = new HashMap<>();
        final Map<Integer, Integer> first = new HashMap<>();

        private void add(int mapId, Iterable<Data> rows) {
            var localMobs = new HashMap<Integer, Integer>();
            var localNpcs = new HashSet<Integer>();
            for (Data row : rows) {
                String type = FieldDataResolver.text(row.getChildByPath("type"));
                String raw = FieldDataResolver.text(row.getChildByPath("id"));
                if (!LIFE_ID.matcher(raw).matches()) continue;
                int id = Integer.parseInt(raw);
                if (id <= 0) continue;
                if ("m".equals(type)) localMobs.merge(id, 1, Integer::sum);
                if ("n".equals(type)) localNpcs.add(id);
            }
            localMobs.forEach((id, count) -> {
                first.putIfAbsent(id, mapId);
                mobs.computeIfAbsent(id, ignored -> new TreeMap<>()).put(mapId, count);
            });
            for (int id : localNpcs) {
                first.putIfAbsent(id, mapId);
                npcs.computeIfAbsent(mapId / 10_000_000, ignored -> new HashMap<>())
                        .computeIfAbsent(id, ignored -> new java.util.ArrayList<>()).add(mapId);
            }
        }

        private void freeze() {
            mobs.replaceAll((id, counts) -> Collections.unmodifiableMap(counts));
            npcs.replaceAll((prefix, locations) -> {
                locations.replaceAll((id, maps) -> List.copyOf(maps));
                return Map.copyOf(locations);
            });
        }
    }
}
