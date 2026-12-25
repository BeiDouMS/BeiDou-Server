package org.gms.server.life;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;

/** 每次重载替换整个实例。数据库调用在散列表锁之外，失败时只移除本次加载。 */
final class MonsterDropCache {
    interface Loader {
        List<MonsterDropEntry> load(int monsterId) throws SQLException;
    }

    final List<MonsterGlobalDropEntry> global;
    final Map<Integer, List<MonsterGlobalDropEntry>> continents = new ConcurrentHashMap<>();
    final Map<Integer, List<MonsterDropEntry>> multi = new ConcurrentHashMap<>();
    private final Map<Integer, List<Integer>> regular = new ConcurrentHashMap<>();
    private final Map<Integer, List<Integer>> includingQuest = new ConcurrentHashMap<>();

    Map<Integer, List<Integer>> chances(boolean allowQuest) {
        return allowQuest ? includingQuest : regular;
    }
    private final Map<Integer, CompletableFuture<List<MonsterDropEntry>>> entries = new ConcurrentHashMap<>();
    private final Loader loader;

    MonsterDropCache(List<MonsterGlobalDropEntry> global, Loader loader) {
        this.global = List.copyOf(global);
        this.loader = loader;
    }

    List<MonsterDropEntry> get(int monsterId) throws SQLException {
        var current = entries.get(monsterId);
        if (current == null) {
            var pending = new CompletableFuture<List<MonsterDropEntry>>();
            current = entries.putIfAbsent(monsterId, pending);
            if (current == null) {
                try {
                    var result = List.copyOf(loader.load(monsterId));
                    pending.complete(result);
                    return result;
                } catch (SQLException | RuntimeException | Error failure) {
                    pending.completeExceptionally(failure);
                    entries.remove(monsterId, pending);
                    throw failure;
                }
            }
        }
        try {
            return current.join();
        } catch (CompletionException failure) {
            if (failure.getCause() instanceof SQLException sql) throw sql;
            throw failure;
        }
    }
}
