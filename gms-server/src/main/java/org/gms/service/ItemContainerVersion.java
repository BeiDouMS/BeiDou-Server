package org.gms.service;

import org.gms.client.inventory.ItemFactory;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.ItemStoreMapper;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * 每份真实容器独立持有。加载只初始化一次，快照携带读取时的版本。
 * 不使用线程、角色编号或连接池句柄作为进程级可变状态。
 */
public final class ItemContainerVersion {
    private record State(int storeType, int owner, long revision) {}
    private static final State EMPTY = new State(0, 0, 0);
    private final ItemContainerVersion holder;
    private volatile State state;

    public ItemContainerVersion() {
        holder = this;
        state = EMPTY;
    }

    private ItemContainerVersion(ItemContainerVersion source) {
        holder = source.holder;
        state = source.state;
    }

    /** 在复制物品列表之前取值。此后即使同一容器已经成功保存，旧快照也不能借用新版本。 */
    public ItemContainerVersion snapshot() {
        return new ItemContainerVersion(this);
    }

    public long revision() {
        return state.revision();
    }

    static long read(ItemStoreMapper mapper, int type, boolean account, int owner) {
        Long current = mapper.containerVersion(type, owner);
        if (current != null) return current;
        // 兼容迁移后由离线工具创建、尚未被游戏读取的容器。
        mapper.initializeVersion(type, account, owner);
        current = mapper.containerVersion(type, owner);
        if (current == null) throw new Conflict();
        return current;
    }

    public synchronized void loaded(ItemFactory type, int owner, long revision) throws SQLException {
        if (holder != this || state != EMPTY || owner <= 0 || revision < 0) throw conflict();
        state = new State(type.getValue(), owner, revision);
    }

    /** 外部单向清理（如已核对并锁住收件人的包裹）不保留旧的容器持有者。 */
    public static void invalidate(Connection con, ItemFactory type, int owner) throws SQLException {
        if (con.getAutoCommit() || owner <= 0) throw conflict();
        BorrowedMapper.call(con, ItemStoreMapper.class, mapper -> mapper.invalidateVersion(type.getValue(), owner));
    }

    static final class Conflict extends IllegalStateException {}

    static SQLException conflict() {
        return new SQLException("Stale or unverified item container snapshot", "40001");
    }

    private record Change(ItemContainerVersion target, State expected, State next) {
        void publish() {
            synchronized (target) {
                if (target.state == expected) target.state = next;
            }
        }
    }

    /** 一个 Batch 只属于调用方的一次事务。外层回滚则直接丢弃，不发布任何新版本。 */
    public static final class Batch {
        private final List<Change> changes = new ArrayList<>();
        private Connection connection;
        private boolean finished;

        void advance(Connection con, ItemStoreMapper mapper, int type, boolean account, int owner,
                     ItemContainerVersion version) {
            if (finished || connection != null && connection != con || owner <= 0) throw new Conflict();
            connection = con;
            State previous = version.state;
            if (previous != EMPTY && (previous.storeType() != type || previous.owner() != owner)) throw new Conflict();
            if (previous != version.holder.state || previous.revision() == Long.MAX_VALUE) throw new Conflict();
            if (previous.revision() == 0) mapper.initializeVersion(type, account, owner);
            if (mapper.advanceVersion(type, owner, previous.revision()) != 1) throw new Conflict();
            changes.add(new Change(version.holder, previous, new State(type, owner, previous.revision() + 1)));
        }

        /** 仅在 JDBC commit 返回成功后调用；通信异常、回滚和投影失败不得提前推进。 */
        public void committed() {
            if (finished) return;
            finished = true;
            for (var change : changes) change.publish();
            changes.clear();
            connection = null;
        }
    }
}
