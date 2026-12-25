package org.gms.service;

import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.CharacterSaveRows;
import org.gms.dao.mapper.CharacterSaveMapper;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;

/** 角色存档的分批写入。事务、游戏锁及提交后的内存标志全部由上层管理。 */
public final class CharacterDataStore {
    private static final int BATCH_SIZE = 128;

    private CharacterDataStore() {}

    /**
     * 仅供角色自己新开的连接使用。资源退出路径也覆盖 Error 及提前 return。
     * 回滚失败时直接抛出，绝不通过恢复隔离级别或自动提交隐式提交半份存档。
     */
    public static final class SaveTransaction implements AutoCloseable {
        private final Connection connection;
        private final int previousIsolation;
        private boolean committed;
        private final ItemContainerVersion.Batch versions = new ItemContainerVersion.Batch();

        public ItemContainerVersion.Batch versions() {
            return versions;
        }

        public SaveTransaction(Connection connection) throws SQLException {
            this.connection = connection;
            this.previousIsolation = connection.getTransactionIsolation();
            if (!connection.getAutoCommit()) throw new SQLException();
            connection.setAutoCommit(false);
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_UNCOMMITTED);
        }

        public void commit() throws SQLException {
            connection.commit();
            committed = true;
            versions.committed();
        }

        @Override
        public void close() throws SQLException {
            if (!committed) connection.rollback();
            connection.setTransactionIsolation(previousIsolation);
            connection.setAutoCommit(true);
        }
    }

    private static <T> void batches(List<T> rows, ToIntFunction<List<T>> insert) {
        for (int from = 0; from < rows.size(); from += BATCH_SIZE) {
            var batch = rows.subList(from, Math.min(from + BATCH_SIZE, rows.size()));
            if (insert.applyAsInt(batch) < batch.size()) throw new IllegalStateException();
        }
    }

    public static void effects(Connection con, int id, List<CharacterSaveRows.Cooldown> cooldowns,
                               List<CharacterSaveRows.Disease> diseases) throws SQLException {
        BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> {
            if (!cooldowns.isEmpty()) {
                mapper.deleteCooldowns(id);
                batches(cooldowns, batch -> mapper.insertCooldowns(id, batch));
            }
            if (!diseases.isEmpty()) {
                mapper.deleteDiseases(id);
                batches(diseases, batch -> mapper.insertDiseases(id, batch));
            }
            return null;
        });
    }

    public static void initialKeys(Connection con, int id, List<CharacterSaveRows.Key> keys) throws SQLException {
        BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> {
            batches(keys, batch -> mapper.insertKeys(id, batch));
            return null;
        });
    }

    public static void replaceActions(Connection con, int id, List<CharacterSaveRows.Key> keys,
                                      List<CharacterSaveRows.Macro> macros) throws SQLException {
        BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> {
            mapper.deleteKeys(id);
            batches(keys, batch -> mapper.insertKeys(id, batch));
            mapper.deleteMacros(id);
            batches(macros, batch -> mapper.insertMacros(id, batch));
            return null;
        });
    }

    public static void skills(Connection con, int id, List<CharacterSaveRows.Skill> skills, boolean creating) throws SQLException {
        if (skills.isEmpty()) return;
        // skillpair 的首列是技能号。不同角色也按相同的索引顺序写，避免重建相邻索引项。
        var ordered = new ArrayList<>(skills);
        ordered.sort(Comparator.comparingInt(CharacterSaveRows.Skill::skillId));
        BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> {
            if (creating) {
                batches(ordered, batch -> mapper.insertSkills(id, batch));
            } else {
                for (int from = 0; from < ordered.size(); from += BATCH_SIZE) {
                    var batch = ordered.subList(from, Math.min(from + BATCH_SIZE, ordered.size()));
                    // 未变化的行在 useAffectedRows=true 时返回 0，不能按插入行数判断成功。
                    if (mapper.upsertSkills(id, batch) < 0) throw new IllegalStateException();
                }
            }
            return null;
        });
    }

    public static void replaceDetails(Connection con, int id, List<CharacterSaveRows.Location> locations,
                                      List<CharacterSaveRows.Rock> rocks, List<CharacterSaveRows.Buddy> buddies,
                                      List<CharacterSaveRows.Area> areas, List<CharacterSaveRows.Event> events,
                                      List<CharacterSaveRows.Quest> quests) throws SQLException {
        BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> {
            mapper.deleteLocations(id);
            batches(locations, batch -> mapper.insertLocations(id, batch));
            mapper.deleteRocks(id);
            batches(rocks, batch -> mapper.insertRocks(id, batch));
            mapper.deleteBuddies(id);
            batches(buddies, batch -> mapper.insertBuddies(id, batch));
            mapper.deleteAreas(id);
            batches(areas, batch -> mapper.insertAreas(id, batch));
            if (events != null) {
                mapper.deleteEvents(id);
                batches(events, batch -> mapper.insertEvents(id, batch));
            }
            replaceQuests(mapper, id, quests);
            return null;
        });
    }

    static void replaceQuests(CharacterSaveMapper mapper, int id, List<CharacterSaveRows.Quest> quests) {
        mapper.deleteMedals(id);
        mapper.deleteProgress(id);
        mapper.deleteQuests(id);
        batches(quests, batch -> {
            for (var quest : batch) quest.setStatusId(0);
            int written = mapper.insertQuests(id, batch);
            if (written != batch.size()) throw new IllegalStateException();

            var progress = new ArrayList<CharacterSaveRows.Progress>();
            var medals = new ArrayList<CharacterSaveRows.Medal>();
            long previous = 0;
            for (var quest : batch) {
                long key = quest.getStatusId();
                if (key <= previous) throw new IllegalStateException();
                previous = key;
                quest.getProgress().forEach((mob, value) ->
                        progress.add(new CharacterSaveRows.Progress(key, mob, value == null ? "" : value)));
                for (int map : quest.getMaps()) medals.add(new CharacterSaveRows.Medal(key, map));
            }
            batches(progress, children -> mapper.insertProgress(id, children));
            batches(medals, children -> mapper.insertMedals(id, children));
            return written;
        });
    }
}
