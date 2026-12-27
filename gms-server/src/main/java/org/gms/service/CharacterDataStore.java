package org.gms.service;

import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.CharacterSaveRows;
import org.gms.dao.mapper.CharacterSaveMapper;
import org.gms.reincarnation.ReincarnationSkills;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/** 角色存档的分批写入。事务、游戏锁及提交后的内存标志全部由上层管理。 */
public final class CharacterDataStore {
    private static final int BATCH_SIZE = 128;

    private CharacterDataStore() {}

    /** 一份角色实例一个基线，不在新会话、不同角色或数据库之间共享。只统计已提交的逻辑组。 */
    public record SaveStats(long full, long incremental, long writtenGroups, long skippedGroups) {}

    public static final class Checkpoint {
        private final AtomicLong skillRevision = new AtomicLong();
        private volatile SaveStats stats = new SaveStats(0, 0, 0, 0);
        private volatile Snapshot current;
        private boolean refreshAreas;
        private boolean saving;

        /** 调度器可在角色锁外预估下一次自动存档的成本，执行时仍以事务实际基线为准。 */
        public boolean nextIsFull(int id) {
            return !canReuse(current, id);
        }

        /** 强制存档不建立容器增量基线，下一次虽可复用角色明细，背包仍须重写。仅作调度提示。 */
        public boolean needsContainerBaseline(int id) {
            var saved = current;
            return canReuse(saved, id) && !saved.autosave;
        }

        private static boolean canReuse(Snapshot saved, int id) {
            return saved != null && saved.id == id && saved.sinceFull < Details.FULL_INTERVAL - 1;
        }

        public SaveStats stats() {
            return stats;
        }

        /** 角色另有即时删除技能的事务。即使随后恢复为原值，也必须重新写入。 */
        public void invalidateSkills() {
            skillRevision.incrementAndGet();
        }

        private synchronized Details begin(Connection con, int id, boolean incremental) {
            if (saving) throw new IllegalStateException();
            var details = new Details(this, con, id, incremental);
            saving = true;
            return details;
        }

        private synchronized void release() {
            saving = false;
        }
    }

    // 任务的自增主键是写入结果，不参与业务比较。进度和勋章地图均须与在线对象断开引用。
    private record QuestImage(int quest, int status, int time, long expires, int forfeited, int completed,
                              Map<Integer, String> progress, List<Integer> maps) {
        private static QuestImage capture(CharacterSaveRows.Quest row) {
            var progress = new HashMap<Integer, String>();
            row.getProgress().forEach((mob, value) -> progress.put(mob, Objects.requireNonNullElse(value, "")));
            return new QuestImage(row.getQuest(), row.getStatus(), row.getTime(), row.getExpires(),
                    row.getForfeited(), row.getCompleted(), Map.copyOf(progress), List.copyOf(row.getMaps()));
        }

        private CharacterSaveRows.Quest row() {
            return new CharacterSaveRows.Quest(quest, status, time, expires, forfeited, completed, progress, maps);
        }
    }

    private record Snapshot(int id, int sinceFull, boolean autosave, long revision, List<CharacterSaveRows.Key> keys,
                            List<CharacterSaveRows.Macro> macros, List<CharacterSaveRows.Skill> skills,
                            List<CharacterSaveRows.Location> locations, List<CharacterSaveRows.Rock> rocks,
                            List<CharacterSaveRows.Area> areas, List<CharacterSaveRows.Event> events,
                            List<QuestImage> quests) {}

    /**
     * 只对可精确比较的明细省写。主表、容器版本、交易投影和跨角色修改的好友关系仍由原事务写入。
     * 所有方法从所属 SaveTransaction 调用，未完成全部三个阶段不能提交。
     */
    public static final class Details {
        public static final int FULL_INTERVAL = 10;
        private final Checkpoint checkpoint;
        private final Connection con;
        private final int id;
        private final Snapshot previous;
        private final boolean autosave;
        private final long revision;
        private List<CharacterSaveRows.Key> keys;
        private List<CharacterSaveRows.Macro> macros;
        private List<CharacterSaveRows.Skill> skills;
        private Snapshot next;
        private int written, skipped;
        private int stage;

        private Details(Checkpoint checkpoint, Connection con, int id, boolean incremental) {
            this.checkpoint = checkpoint;
            this.con = con;
            this.id = id;
            this.autosave = incremental;
            var saved = checkpoint.current;
            previous = incremental && Checkpoint.canReuse(saved, id) ? saved : null;
            revision = checkpoint.skillRevision.get();
        }

        private void require(int expected) {
            if (stage != expected) throw new IllegalStateException();
        }

        private <T> List<T> changed(List<T> current, List<T> old) {
            if (current.equals(old)) {
                skipped++;
                return null;
            }
            written++;
            return current;
        }

        public void actions(List<CharacterSaveRows.Key> keyRows, List<CharacterSaveRows.Macro> macroRows)
                throws SQLException {
            require(0);
            keys = List.copyOf(keyRows);
            macros = List.copyOf(macroRows);
            replaceActions(con, id, changed(keys, previous == null ? null : previous.keys),
                    changed(macros, previous == null ? null : previous.macros));
            stage = 1;
        }

        public void skills(List<CharacterSaveRows.Skill> rows) throws SQLException {
            require(1);
            skills = List.copyOf(rows);
            if (!skills.isEmpty()) {
                // 轮回技能有另一条直接删行的路径。即使内存未变也重新写入这些行。
                var pending = skills;
                if (previous != null && previous.revision == revision
                        && checkpoint.skillRevision.get() == revision && skills.equals(previous.skills)) {
                    pending = skills.stream().filter(s -> ReincarnationSkills.isReincarnationSkill(s.skillId())).toList();
                }
                if (pending.isEmpty()) {
                    skipped++;
                } else {
                    written++;
                    CharacterDataStore.skills(con, id, pending, false);
                }
            }
            stage = 2;
        }

        public void details(List<CharacterSaveRows.Location> locations, List<CharacterSaveRows.Rock> rocks,
                            List<CharacterSaveRows.Buddy> buddies, List<CharacterSaveRows.Area> areas,
                            List<CharacterSaveRows.Event> events, List<CharacterSaveRows.Quest> quests)
                throws SQLException {
            require(2);
            next = new Snapshot(id, previous == null ? 0 : previous.sinceFull + 1, autosave, revision, keys, macros, skills,
                    List.copyOf(locations), List.copyOf(rocks), List.copyOf(areas),
                    events == null ? null : List.copyOf(events), quests.stream().map(QuestImage::capture).toList());
            // null 表示当前角色没有加载此组，空集合则是一次真实清空。
            var changedQuests = changed(next.quests, previous == null ? null : previous.quests);
            var changedAreas = changed(next.areas, previous == null || checkpoint.refreshAreas ? null : previous.areas);
            // V1.0.2 的 area_info 使用 MyISAM。失败时即使内存已还原旧值，也要重刷该组。
            if (changedAreas != null) checkpoint.refreshAreas = true;
            written++; // 好友双方都可能直接添加或移除关系。
            replaceDetails(con, id, changed(next.locations, previous == null ? null : previous.locations),
                    changed(next.rocks, previous == null ? null : previous.rocks), buddies,
                    changedAreas,
                    next.events == null ? null : changed(next.events, previous == null ? null : previous.events),
                    changedQuests == null ? null : changedQuests.stream().map(QuestImage::row).toList());
            stage = 3;
        }

        private void beforeCommit() {
            require(3);
            // COMMIT 已在服务器生效而回包丢失时，旧基线也不再可信。下一次强制完整重建。
            checkpoint.current = null;
            stage = 4;
        }

        private void committed() {
            checkpoint.current = next;
            checkpoint.refreshAreas = false;
            var stats = checkpoint.stats;
            checkpoint.stats = new SaveStats(stats.full + (previous == null ? 1 : 0),
                    stats.incremental + (previous == null ? 0 : 1), stats.writtenGroups + written,
                    stats.skippedGroups + skipped);
        }

        private void close() {
            stage = 5;
            checkpoint.release();
        }
    }

    /**
     * 每个角色独享技能写入次序。只覆盖本次技能 SQL，不持角色锁申请连接或发送封包。
     * 删除先摘除内存记录，随后才借连接。存档也能代为提交尚未成功的删行。
     */
    public static final class SkillWrites {
        private final ReentrantLock gate = new ReentrantLock(true);
        private final Map<Integer, Removal> pending = new ConcurrentHashMap<>();

        // 同一技能可能删后重学再删，回执只能清理自己对应的那一次删除。
        public static final class Removal {
            private final int skillId;

            private Removal(int skillId) {
                this.skillId = skillId;
            }
        }

        public Removal remove(int skillId, BooleanSupplier forget) {
            gate.lock();
            try {
                if (!forget.getAsBoolean()) return null;
                var removal = new Removal(skillId);
                pending.put(skillId, removal);
                return removal;
            } finally {
                gate.unlock();
            }
        }

        /** 使用锁外已取得的独立连接。没有自动提交保证时留待下次角色事务补删。 */
        public void flush(Connection con, int id, Removal removal, BooleanSupplier relearned) throws SQLException {
            if (!con.getAutoCommit() || id <= 0) throw new SQLException();
            gate.lock();
            try {
                if (pending.get(removal.skillId) != removal) return;
                if (!relearned.getAsBoolean()) delete(con, id, removal.skillId);
                pending.remove(removal.skillId, removal);
            } finally {
                gate.unlock();
            }
        }

        private void delete(Connection con, int id, int skillId) throws SQLException {
            int rows = BorrowedMapper.call(con, CharacterSaveMapper.class, m -> m.deleteSkill(id, skillId));
            if (rows < 0 || rows > 1) throw new SQLException();
        }

        private Runnable save(Connection con, int id, Details details, Supplier<List<CharacterSaveRows.Skill>> source)
                throws SQLException {
            gate.lock();
            try {
                var rows = source.get();
                var deletes = Map.copyOf(pending);
                for (int skillId : deletes.keySet()) {
                    if (rows.stream().noneMatch(row -> row.skillId() == skillId)) delete(con, id, skillId);
                }
                if (details == null) CharacterDataStore.skills(con, id, rows, true);
                else details.skills(rows);
                return () -> deletes.forEach((key, removal) -> pending.remove(key, removal));
            } finally {
                gate.unlock();
            }
        }
    }

    /**
     * 仅供角色自己新开的连接使用。资源退出路径也覆盖 Error 及提前 return。
     * 回滚失败时直接抛出，绝不通过恢复隔离级别或自动提交隐式提交半份存档。
     */
    public static final class SaveTransaction implements AutoCloseable {
        private final Connection connection;
        private final int previousIsolation;
        private boolean committed;
        private boolean closed;
        private Details details;
        private Runnable savedSkills;
        private final ItemContainerVersion.Batch versions = new ItemContainerVersion.Batch();

        public Details details(Checkpoint checkpoint, int id, boolean incremental) {
            if (closed || committed || details != null) throw new IllegalStateException();
            details = checkpoint.begin(connection, id, incremental);
            if (incremental) versions.enableIncremental(connection, id, details.previous != null);
            return details;
        }

        public void skills(SkillWrites writes, int id, Supplier<List<CharacterSaveRows.Skill>> source, boolean creating)
                throws SQLException {
            if (closed || committed || savedSkills != null || creating != (details == null)
                    || details != null && details.id != id) throw new IllegalStateException();
            savedSkills = writes.save(connection, id, details, source);
        }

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
            if (closed || committed) throw new IllegalStateException();
            if (details != null) details.beforeCommit();
            connection.commit();
            committed = true;
            if (details != null) details.committed();
            if (savedSkills != null) savedSkills.run();
            versions.committed();
        }

        @Override
        public void close() throws SQLException {
            if (closed) return;
            closed = true;
            try {
                if (!committed) connection.rollback();
                connection.setTransactionIsolation(previousIsolation);
                connection.setAutoCommit(true);
            } finally {
                if (details != null) details.close();
            }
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
        // Character.saveCooldowns owns a dedicated transaction containing only
        // this snapshot. InnoDB 1213 aborts the entire transaction. Reopen the
        // mapper and replay both lists, never retry a commit or a lock timeout.
        for (int attempt = 1; ; attempt++) {
            try {
                writeEffects(con, id, cooldowns, diseases);
                return;
            } catch (SQLException failure) {
                if (attempt >= 3 || failure.getErrorCode() != 1213 || !"40001".equals(failure.getSQLState())
                        || Thread.currentThread().isInterrupted()) throw failure;
                try {
                    if (con.getAutoCommit()) throw failure;
                    Thread.sleep(java.util.concurrent.ThreadLocalRandom.current().nextLong(5, 20L * attempt));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    failure.addSuppressed(interrupted);
                    throw failure;
                }
            }
        }
    }

    private static void writeEffects(Connection con, int id, List<CharacterSaveRows.Cooldown> cooldowns,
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
        if (keys == null && macros == null) return;
        BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> {
            if (keys != null) {
                mapper.deleteKeys(id);
                batches(keys, batch -> mapper.insertKeys(id, batch));
            }
            if (macros != null) {
                mapper.deleteMacros(id);
                batches(macros, batch -> mapper.insertMacros(id, batch));
            }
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
            if (locations != null) {
                mapper.deleteLocations(id);
                batches(locations, batch -> mapper.insertLocations(id, batch));
            }
            if (rocks != null) {
                mapper.deleteRocks(id);
                batches(rocks, batch -> mapper.insertRocks(id, batch));
            }
            mapper.deleteBuddies(id);
            batches(buddies, batch -> mapper.insertBuddies(id, batch));
            if (areas != null) {
                mapper.deleteAreas(id);
                batches(areas, batch -> mapper.insertAreas(id, batch));
            }
            if (events != null) {
                mapper.deleteEvents(id);
                batches(events, batch -> mapper.insertEvents(id, batch));
            }
            if (quests != null) replaceQuests(mapper, id, quests);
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
