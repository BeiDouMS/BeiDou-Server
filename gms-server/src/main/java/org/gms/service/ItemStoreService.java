package org.gms.service;

import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.ItemFactory;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.dao.mapper.ItemStoreMapper;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ItemStoreService {
    // 每批装备有数千个参数，限制动态 SQL 长度和单次映射开销。
    private static final int BATCH_SIZE = 64;

    private ItemStoreService() {}

    /** 单独保存时自管事务；创角、角色存档、商城和仓库传入的现有事务完全交给调用方。 */
    public static void replace(Connection con, int storeType, boolean account, int ownerId,
                               List<ItemStoreRow> rows) throws SQLException {
        // 未提供版本的入口只允许新容器首次写入，不能借用数据库的当前版本覆盖历史内容。
        replace(con, storeType, account, ownerId, rows, new ItemContainerVersion(), new ItemContainerVersion.Batch());
    }

    public static void replace(Connection con, int storeType, boolean account, int ownerId,
                               List<ItemStoreRow> rows, ItemContainerVersion version,
                               ItemContainerVersion.Batch versions) throws SQLException {
        boolean own = con.getAutoCommit();
        if (!own && versions == null) throw new SQLException("Missing parent item transaction");
        var batch = versions == null ? new ItemContainerVersion.Batch() : versions;
        var expected = version.snapshot();
        if (own) con.setAutoCommit(false);
        try {
            BorrowedMapper.call(con, ItemStoreMapper.class, mapper -> {
                batch.advance(con, mapper, storeType, account, ownerId, expected);
                replaceRows(mapper, storeType, account, ownerId, rows, batch);
                return null;
            });
            if (own) {
                con.commit();
                batch.committed();
            }
        } catch (SQLException | RuntimeException | Error failure) {
            if (own) {
                try {
                    con.rollback();
                    // 回滚失败时禁止切回自动提交，避免意外提交不完整快照。
                    con.setAutoCommit(true);
                } catch (SQLException rollback) {
                    failure.addSuppressed(rollback);
                }
            }
            if (failure instanceof ItemContainerVersion.Conflict) throw ItemContainerVersion.conflict();
            if (failure instanceof InvalidInstanceException) {
                throw new SQLException("Equipment instance does not match the current owner or snapshot", failure);
            }
            throw failure;
        }
        if (own) con.setAutoCommit(true);
    }

    /** 两次版本读取包住物品查询，自动提交连接也不会混用前后两份快照。 */
    public static List<ItemStoreRow> load(Connection con, ItemFactory factory, int owner, Integer filter,
                                           ItemContainerVersion version) throws SQLException {
        if (owner <= 0 || version != null && filter != null) throw ItemContainerVersion.conflict();
        for (int attempt = 0; ; attempt++) {
            try {
                return loadOnce(con, factory, owner, filter, version);
            } catch (SQLException failure) {
                // 只重试自动提交下由 MySQL 选作死锁牺牲者的读取。外层事务必须由调用方整体回滚。
                if (attempt >= 2 || failure.getErrorCode() != 1213 || !"40001".equals(failure.getSQLState())
                        || !con.getAutoCommit()) throw failure;
            }
        }
    }

    private static List<ItemStoreRow> loadOnce(Connection con, ItemFactory factory, int owner, Integer filter,
                                                ItemContainerVersion version) throws SQLException {
        int type = factory.getValue();
        boolean account = factory.isAccountStore();
        try {
            record Loaded(long revision, List<ItemStoreRow> rows) {}
            Loaded data = BorrowedMapper.call(con, ItemStoreMapper.class, mapper -> {
                long before = version == null ? 0 : ItemContainerVersion.read(mapper, type, account, owner);
                var rows = load(mapper, type, account, owner, filter, factory == ItemFactory.MERCHANT);
                if (version != null && ItemContainerVersion.read(mapper, type, account, owner) != before) {
                    throw new ItemContainerVersion.Conflict();
                }
                return new Loaded(before, rows);
            });
            if (version != null) version.loaded(factory, owner, data.revision());
            return data.rows();
        } catch (ItemContainerVersion.Conflict stale) {
            throw ItemContainerVersion.conflict();
        }
    }

    /** 仅对离线工具等新插入、还没有实例的装备补登记。并发冲突时拒绝无身份加载。 */
    public static List<ItemStoreRow> load(ItemStoreMapper mapper, int storeType, boolean account, int ownerId,
                                          Integer filter, boolean merchant) {
        var rows = mapper.load(storeType, account, ownerId, filter, merchant);
        var missing = rows.stream().filter(r -> equipment(r) && r.getInstanceId() == 0)
                .map(ItemStoreRow::getInventoryItemId).distinct().sorted().toList();
        if (!missing.isEmpty()) {
            for (int from = 0; from < missing.size(); from += BATCH_SIZE) {
                mapper.claimMissing(storeType, account, ownerId, missing.subList(from, Math.min(from + BATCH_SIZE, missing.size())));
            }
            rows = mapper.load(storeType, account, ownerId, filter, merchant);
        }
        return rows;
    }

    private static boolean equipment(ItemStoreRow row) {
        return row.getInventoryType() == InventoryType.EQUIP.getType()
                || row.getInventoryType() == InventoryType.EQUIPPED.getType();
    }

    private static final class InvalidInstanceException extends IllegalStateException {}

    /** 锁住旧实例和物理父行。校验的是目标容器及实际持有链，绝不按前端或快照传入的物理 ID 认领。 */
    private static Map<Long, ItemStoreRow> lockInstances(ItemStoreMapper mapper, int type, int owner,
                                                         List<ItemStoreRow> rows) {
        var seen = new HashSet<Long>();
        var locked = new HashMap<Long, ItemStoreRow>();
        var gear = new ArrayList<ItemStoreRow>();
        for (var row : rows) {
            row.setInventoryItemId(0);
            if (!equipment(row)) {
                if (row.getInstanceId() != 0) throw new InvalidInstanceException();
                continue;
            }
            if (owner <= 0 || row.getQuantity() != 1 || row.getItemId() <= 0
                    || row.getStoreType() != 0 && (row.getStoreType() != type || row.getStoreOwner() != owner)) {
                throw new InvalidInstanceException();
            }
            if (row.getInstanceId() == 0 && row.getClaimKey() == null) {
                row.setInstanceId(ItemStoreRow.newInstanceId());
                row.setClaimKey(UUID.randomUUID().toString());
            }
            if (row.getInstanceId() <= 0 || row.getClaimKey() == null || !seen.add(row.getInstanceId())) {
                throw new InvalidInstanceException();
            }
            gear.add(row);
        }
        gear.sort(Comparator.comparingLong(ItemStoreRow::getInstanceId));
        for (int from = 0; from < gear.size(); from += BATCH_SIZE) {
            var batch = gear.subList(from, Math.min(from + BATCH_SIZE, gear.size()));
            for (var old : mapper.lockInstances(batch)) {
                if (locked.put(old.getInstanceId(), old) != null) throw new InvalidInstanceException();
            }
        }
        for (var row : gear) {
            var old = locked.get(row.getInstanceId());
            if (old == null) {
                if (row.getInstanceId() < (1L << 62)) throw new InvalidInstanceException();
                continue;
            }
            boolean local = old.getStoreType() == type && old.getStoreOwner() == owner;
            boolean unchanged = local && old.getInventoryItemId() > 0 && row.getClaimKey().equals(old.getClaimKey());
            boolean received = row.getStoreType() == type && row.getStoreOwner() == owner
                    && row.getTransferFrom() != null && row.getTransferFrom().test(old.getClaimKey());
            if (row.getItemId() != old.getItemId() || !(unchanged || received)) {
                throw new InvalidInstanceException();
            }
            if (local) row.setInventoryItemId(old.getInventoryItemId());
        }
        return locked;
    }

    /** 拍卖、市场表与物品表使用独立主键。移交凭据和业务上架须在同一事务内。 */
    public static void holdListing(Connection con, int market, long listing, int seller, ItemStoreRow item)
            throws SQLException {
        if (con.getAutoCommit() || listing <= 0 || seller <= 0 || (market != 15 && market != 16)) {
            throw new SQLException("Invalid equipment listing transaction");
        }
        try {
            BorrowedMapper.call(con, ItemStoreMapper.class, mapper -> {
                var locked = lockInstances(mapper, ItemFactory.INVENTORY.getValue(), seller, List.of(item));
                var old = locked.get(item.getInstanceId());
                if (old == null) {
                    check(mapper.insertListing(market, listing, seller, item), 1);
                } else {
                    var previous = List.of(old);
                    if (old.getInventoryItemId() > 0) mapper.deleteTransferred(previous);
                    if (old.getStoreType() == 1 && mapper.hasEnchants()) mapper.moveEnchants(0, previous);
                    check(mapper.holdListing(market, listing, seller, item), 1);
                }
                return null;
            });
        } catch (IllegalStateException badInstance) {
            throw new SQLException("Equipment listing identity changed", badInstance);
        }
    }

    /** 市场取件和单件入包共用同一事务。保留未保存的其他背包变化，不覆盖整包。 */
    public static void receiveListing(Connection con, long listing, int owner, ItemStoreRow row,
                                      ItemContainerVersion version, ItemContainerVersion.Batch versions) throws SQLException {
        if (con.getAutoCommit() || listing <= 0 || owner <= 0 || row.getPosition() <= 0) {
            throw new SQLException("Invalid market receipt");
        }
        try {
            BorrowedMapper.call(con, ItemStoreMapper.class, mapper -> {
                versions.advance(con, mapper, 1, false, owner, version.snapshot());
                var rows = List.of(row);
                var held = lockInstances(mapper, 1, owner, rows).get(row.getInstanceId());
                var offered = mapper.findListing(16, listing);
                if (held == null ? offered != null : offered == null || held.getInstanceId() != offered.getInstanceId()) {
                    throw new InvalidInstanceException();
                }
                if (mapper.lockTargetSlot(owner, row.getPosition()) != null) throw new InvalidInstanceException();
                check(mapper.insertItems(1, owner, null, rows), 1);
                if (row.getInventoryItemId() <= 0) throw new InvalidInstanceException();
                check(mapper.insertEquipment(rows), 1);
                if (held == null) check(mapper.insertInstances(1, owner, rows), 1);
                else {
                    check(mapper.bindInstances(1, owner, rows), 1);
                    if (mapper.hasEnchants()) mapper.moveEnchants(owner, List.of(held));
                }
                return null;
            });
        } catch (IllegalStateException invalid) {
            throw new SQLException("Equipment receipt changed", invalid);
        }
    }

    static void replaceRows(ItemStoreMapper mapper, int storeType, boolean account, int ownerId,
                            List<ItemStoreRow> rows) {
        replaceRows(mapper, storeType, account, ownerId, rows, null);
    }

    static void replaceRows(ItemStoreMapper mapper, int storeType, boolean account, int ownerId,
                                    List<ItemStoreRow> rows, ItemContainerVersion.Batch versions) {
        boolean validStore = false;
        for (ItemFactory factory : ItemFactory.values()) {
            if (factory.getValue() == storeType && account == factory.isAccountStore()) validStore = true;
        }
        if (!validStore || ownerId <= 0) throw new InvalidInstanceException();
        boolean merchant = storeType == ItemFactory.MERCHANT.getValue();
        var locked = lockInstances(mapper, storeType, ownerId, rows);
        var moved = locked.values().stream()
                .filter(old -> old.getStoreType() != storeType || old.getStoreOwner() != ownerId)
                .sorted(Comparator.comparingLong(ItemStoreRow::getInstanceId)).toList();
        boolean cacheable = moved.isEmpty() && versions != null && versions.cacheable(storeType, ownerId)
                && Image.bounded(rows);
        if (cacheable) {
            Image previous = versions.baseline();
            if (previous != null && previous.matches(mapper, storeType, account, ownerId, rows, locked)) {
                versions.remember(previous);
                return;
            }
        }
        boolean enchant = !moved.isEmpty() && mapper.hasEnchants();
        for (int from = 0; from < moved.size(); from += BATCH_SIZE) {
            var batch = moved.subList(from, Math.min(from + BATCH_SIZE, moved.size()));
            // 对方可能先存档（物理行已释放），也可能后存档；只能移除已经逐件加锁核实的来源。
            var attached = batch.stream().filter(old -> old.getInventoryItemId() != 0).toList();
            if (versions != null) {
                for (var old : attached) {
                    versions.release(mapper, old.getInstanceId(), old.getStoreType(), old.getStoreOwner());
                }
            }
            if (!attached.isEmpty()) mapper.deleteTransferred(attached);
            if (enchant) mapper.moveEnchants(storeType == ItemFactory.INVENTORY.getValue() ? ownerId : 0, batch);
        }
        if (merchant) mapper.deleteMerchant(ownerId);
        mapper.deleteItems(storeType, account, ownerId);
        long previous = 0;
        for (int from = 0; from < rows.size(); from += BATCH_SIZE) {
            var batch = rows.subList(from, Math.min(from + BATCH_SIZE, rows.size()));
            var retained = new ArrayList<ItemStoreRow>();
            var generated = new ArrayList<ItemStoreRow>();
            for (var row : batch) (row.getInventoryItemId() > 0 ? retained : generated).add(row);
            if (!retained.isEmpty()) {
                check(mapper.restoreItems(storeType, account ? null : ownerId, account ? ownerId : null, retained), retained.size());
            }
            if (!generated.isEmpty()) {
                check(mapper.insertItems(storeType, account ? null : ownerId, account ? ownerId : null, generated), generated.size());
            }

            // 使用驱动按 VALUES 顺序实际返回的键，不按首键推算。缺键或重复键不得写关联行。
            for (var row : generated) {
                long key = row.getInventoryItemId();
                if (key <= previous) throw new IllegalStateException();
                previous = key;
            }
            var equipment = batch.stream().filter(ItemStoreService::equipment).toList();
            var first = new ArrayList<ItemStoreRow>();
            var existing = new ArrayList<ItemStoreRow>();
            for (var row : equipment) (locked.containsKey(row.getInstanceId()) ? existing : first).add(row);
            if (!first.isEmpty()) check(mapper.insertInstances(storeType, ownerId, first), first.size());
            if (!existing.isEmpty()) check(mapper.bindInstances(storeType, ownerId, existing), existing.size());
            if (merchant) check(mapper.insertMerchant(ownerId, batch), batch.size());
            if (!equipment.isEmpty()) check(mapper.insertEquipment(equipment), equipment.size());
        }
        if (cacheable) {
            var fresh = new Image(rows);
            // 只复用可完整往返的值。驱动或存储层归一化过的行每次走普通保存。
            if (fresh.matchesDatabase(mapper, storeType, account, ownerId)) versions.remember(fresh);
        }
    }

    /** 每个持有者只保留一个已提交版本，顺序变化或任何字段不一致都回到原来的整包保存。 */
    static final class Image {
        // 只复制标量。扩展列自动参与比较，遇到新的可变字段则整个优化失效。
        private static final List<Field> COLUMNS = columns();
        private final long[] ids;
        private final Object[][] values;

        private static List<Field> columns() {
            var columns = new ArrayList<Field>();
            for (var field : ItemStoreRow.class.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                switch (field.getName()) {
                    // 物理键单独校验，归属由锁/查询条件校验，禁止保留移交谓词和在线对象。
                    case "inventoryItemId", "characterId", "storeType", "storeOwner", "transferFrom" -> { continue; }
                }
                var type = field.getType();
                if (!type.isPrimitive() && type != Integer.class && type != String.class) return List.of();
                if (!field.trySetAccessible()) return List.of();
                columns.add(field);
            }
            return List.copyOf(columns);
        }

        static boolean bounded(List<ItemStoreRow> rows) {
            if (COLUMNS.isEmpty() || rows.size() > 128) return false;
            for (var row : rows) {
                if (row.getClass() != ItemStoreRow.class || row.getItemId() <= 0 || row.getQuantity() <= 0
                        || row.getOwner() != null && row.getOwner().length() > 128
                        || row.getGiftFrom() != null && row.getGiftFrom().length() > 128
                        || row.getClaimKey() != null && row.getClaimKey().length() > 64) return false;
            }
            return true;
        }

        private static Object[] scalars(ItemStoreRow row) {
            Object[] copy = new Object[COLUMNS.size()];
            try {
                for (int i = 0; i < copy.length; i++) copy[i] = COLUMNS.get(i).get(row);
            } catch (IllegalAccessException invalid) {
                throw new IllegalStateException(invalid);
            }
            return copy;
        }

        Image(List<ItemStoreRow> rows) {
            ids = new long[rows.size()];
            values = new Object[rows.size()][];
            for (int i = 0; i < rows.size(); i++) {
                ids[i] = rows.get(i).getInventoryItemId();
                values[i] = scalars(rows.get(i));
            }
        }

        // 调用前已推进本容器版本并锁住全部装备。普通叠加物没有逻辑实例，必须再核对物理行。
        boolean matches(ItemStoreMapper mapper, int type, boolean account, int owner, List<ItemStoreRow> rows,
                        Map<Long, ItemStoreRow> locked) {
            if (rows.size() != ids.length) return false;
            for (int i = 0; i < ids.length; i++) {
                var row = rows.get(i);
                if (!Arrays.equals(values[i], scalars(row))) return false;
            }
            for (int i = 0; i < ids.length; i++) {
                var row = rows.get(i);
                if (equipment(row)) {
                    var old = locked.get(row.getInstanceId());
                    if (old == null || old.getStoreType() != type || old.getStoreOwner() != owner
                            || ids[i] != row.getInventoryItemId() || ids[i] != old.getInventoryItemId()
                            || !row.getClaimKey().equals(old.getClaimKey())) throw new ItemContainerVersion.Conflict();
                }
            }
            // 内存没变而数据库发生了预期之外的变化，不得把旧内容重新写回。
            if (!matchesDatabase(mapper, type, account, owner)) throw new ItemContainerVersion.Conflict();
            return true;
        }

        private boolean matchesDatabase(ItemStoreMapper mapper, int type, boolean account, int owner) {
            var actual = mapper.lockSnapshot(type, account, owner, null, false);
            if (actual.size() != ids.length) throw new ItemContainerVersion.Conflict();
            var byId = new HashMap<Long, ItemStoreRow>();
            for (var row : actual) {
                if (row.getInventoryItemId() <= 0 || byId.put(row.getInventoryItemId(), row) != null) {
                    throw new ItemContainerVersion.Conflict();
                }
            }
            boolean matches = true;
            for (int i = 0; i < ids.length; i++) {
                var persisted = byId.remove(ids[i]);
                if (persisted == null) throw new ItemContainerVersion.Conflict();
                if (!Arrays.equals(values[i], scalars(persisted))) matches = false;
            }
            return matches && byId.isEmpty();
        }
    }

    private static void check(int actual, int expected) {
        if (actual != expected) throw new IllegalStateException();
    }
}
