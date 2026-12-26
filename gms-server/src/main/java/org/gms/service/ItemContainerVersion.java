package org.gms.service;

import org.gms.client.inventory.ItemFactory;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.ItemStoreMapper;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 每份真实容器独立持有。加载只初始化一次，快照携带读取时的版本。
 * 不使用线程、角色编号或连接池句柄作为进程级可变状态。
 */
public final class ItemContainerVersion {
    private record State(int storeType, int owner, long revision, ItemStoreService.Image image) {}
    private static final State EMPTY = new State(0, 0, 0, null);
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
        state = new State(type.getValue(), owner, revision, null);
    }

    /** 外部单向清理（如已核对并锁住收件人的包裹）不保留旧的容器持有者。 */
    public static void invalidate(Connection con, ItemFactory type, int owner) throws SQLException {
        if (con.getAutoCommit() || owner <= 0) throw conflict();
        BorrowedMapper.call(con, ItemStoreMapper.class, mapper -> mapper.invalidateVersion(type.getValue(), owner));
    }

    /** 一次性领取凭据。必须匹配读取时的完整版本，成功后也不允许沿用该凭据。 */
    public void retire(Connection con, ItemFactory type, int owner) throws SQLException {
        if (con.getAutoCommit() || state == EMPTY) throw conflict();
        try {
            BorrowedMapper.call(con, ItemStoreMapper.class, mapper -> {
                new Batch().advance(con, mapper, type.getValue(), type.isAccountStore(), owner, snapshot());
                return null;
            });
        } catch (Conflict stale) {
            throw conflict();
        }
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

    /** 仅显式移交的装备继承原容器引用，不持有角色、物品集合或数据库连接。 */
    public static final class Link {
        private volatile ItemContainerVersion origin;

        public Link(ItemContainerVersion version) {
            origin = version == null ? null : version.holder;
        }

        public Link copy() {
            return new Link(origin);
        }
    }

    /** 一个 Batch 只属于调用方的一次事务。外层回滚则直接丢弃，不发布任何新版本。 */
    public static final class Batch {
        private final List<Change> changes = new ArrayList<>();
        private record Move(Link link, ItemContainerVersion source, ItemContainerVersion destination) {}
        private final Map<Long, Move> moves = new HashMap<>();
        private final Map<ItemContainerVersion, State> released = new HashMap<>();
        private Connection connection;
        private boolean finished;

        private int autosaving;
        private boolean reuse;

        void enableIncremental(Connection con, int id, boolean canReuse) {
            if (finished || connection != null || id <= 0) throw new Conflict();
            connection = con;
            autosaving = id;
            reuse = canReuse;
        }

        // 只允许当前角色的普通背包，随后是该存档中的点券仓库。移交链及释放来源不使用快照。
        boolean cacheable(int type, int owner) {
            if (autosaving <= 0 || finished || !moves.isEmpty() || !released.isEmpty() || changes.isEmpty()) return false;
            State current = changes.getLast().next;
            if (current.storeType != type || current.owner != owner) return false;
            if (type == ItemFactory.INVENTORY.getValue()) return owner == autosaving;
            if (type != ItemFactory.CASH_EXPLORER.getValue() && type != ItemFactory.CASH_CYGNUS.getValue()
                    && type != ItemFactory.CASH_ARAN.getValue() && type != ItemFactory.CASH_OVERALL.getValue()) return false;
            State first = changes.getFirst().next;
            return first.storeType == ItemFactory.INVENTORY.getValue() && first.owner == autosaving;
        }

        ItemStoreService.Image baseline() {
            return reuse ? changes.getLast().expected.image : null;
        }

        void remember(ItemStoreService.Image image) {
            Change last = changes.getLast();
            State next = last.next;
            changes.set(changes.size() - 1, new Change(last.target, last.expected,
                    new State(next.storeType, next.owner, next.revision, image)));
        }

        public void track(long instance, Link link, ItemContainerVersion destination) {
            ItemContainerVersion origin = link.origin;
            if (origin == destination.holder) return;
            moves.put(instance, new Move(link, origin == null ? null : origin.snapshot(), destination.holder));
        }

        /** 仅在验过凭据、且仍存在源物理行时使用。先存来源的情况已经由完整存档推进版本。 */
        void release(ItemStoreMapper mapper, long instance, int type, int owner) {
            var move = moves.get(instance);
            var previous = move == null ? null : move.source;
            if (previous == null) {
                // 快递与弗兰德里在移交前单独锁定整份清单并销账，不可重复推进。
                if (type != ItemFactory.DUEY.getValue() && type != ItemFactory.MERCHANT.getValue()) {
                    mapper.invalidateVersion(type, owner);
                }
                return;
            }
            if (previous.state.storeType() != type || previous.state.owner() != owner) throw new Conflict();
            if (released.get(previous.holder) == previous.state) return;
            // 有物理行的来源已经初始化过，不需要执行新容器探测。
            if (previous.revision() <= 0) throw new Conflict();
            advance(connection, mapper, type, false, owner, previous);
            released.put(previous.holder, previous.state);
        }

        void advance(Connection con, ItemStoreMapper mapper, int type, boolean account, int owner,
                     ItemContainerVersion version) {
            if (finished || connection != null && connection != con || owner <= 0) throw new Conflict();
            connection = con;
            State previous = version.state;
            if (previous != EMPTY && (previous.storeType() != type || previous.owner() != owner)) throw new Conflict();
            if (previous != version.holder.state || previous.revision() == Long.MAX_VALUE) throw new Conflict();
            // 例如先把仓库装备写进角色，再在同一事务写剩余仓库。沿用已取得的版本和锁。
            if (released.remove(version.holder, previous)) return;
            if (previous.revision() == 0) mapper.initializeVersion(type, account, owner);
            if (mapper.advanceVersion(type, owner, previous.revision()) != 1) throw new Conflict();
            changes.add(new Change(version.holder, previous, new State(type, owner, previous.revision() + 1, null)));
        }

        /** 仅在 JDBC commit 返回成功后调用；通信异常、回滚和投影失败不得提前推进。 */
        public void committed() {
            if (finished) return;
            finished = true;
            for (var change : changes) change.publish();
            for (var move : moves.values()) move.link.origin = move.destination;
            moves.clear();
            released.clear();
            changes.clear();
            connection = null;
        }
    }
}
