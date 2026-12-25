package org.gms.server;

import org.gms.client.Character.TradeStorage;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.PlayerTradeMapper;
import org.gms.service.ItemContainerVersion;
import org.gms.util.DatabaseConnection;
import org.gms.util.Pair;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.function.BooleanSupplier;

/** 双方交割只借一次连接。提交结果未知时不重试，也不把内存当成数据库真值。 */
final class TradePersistence {
    private static final Logger log = LoggerFactory.getLogger(TradePersistence.class);
    private TradePersistence() {}

    enum Outcome { COMMITTED, FAILED, UNKNOWN }

    record Snapshot(int id, int accountId, long balance, List<Pair<Item, InventoryType>> items,
                    ItemContainerVersion version, PlayerTradeMapper.Entry receipt, TradeStorage pendingStorage) {
        Snapshot(int id, int accountId, long balance, List<Pair<Item, InventoryType>> items,
                 ItemContainerVersion version, PlayerTradeMapper.Entry receipt) {
            this(id, accountId, balance, items, version, receipt, null);
        }

        Snapshot {
            items = List.copyOf(items);
            version = version.snapshot();
        }

        boolean validFor(Snapshot peer) {
            return id > 0 && accountId > 0 && balance >= 0 && receipt.fromId() == id
                    && receipt.toId() == peer.id && receipt.meso() >= 0 && receipt.fee() == Trade.getFee(receipt.meso());
        }

        private void wallet(Connection con) throws SQLException {
            boolean updated = BorrowedMapper.call(con, PlayerTradeMapper.class, mapper -> {
                Long stored = mapper.lockWallet(id, accountId);
                return stored != null && (stored == balance || mapper.saveWallet(id, accountId, balance) == 1);
            });
            if (!updated) throw new SQLException("Missing trade participant");
        }

        private void inventory(Connection con, ItemContainerVersion.Batch versions) throws SQLException {
            ItemFactory.INVENTORY.saveItems(items, id, con, version, versions);
            if (pendingStorage != null) {
                Storage storage = pendingStorage.storage();
                int key = storage.storageId();
                Integer locked = BorrowedMapper.call(con, PlayerTradeMapper.class,
                        mapper -> mapper.lockStorage(id, accountId, key));
                if (key <= 0 || locked == null || locked != key) throw new SQLException("Invalid storage owner");
                storage.saveToDB(con, versions);
            }
        }
    }

    static Outcome write(Snapshot first, Snapshot second, BooleanSupplier current) {
        Outcome result = Outcome.FAILED;
        try (Connection con = DatabaseConnection.getConnection()) {
            result = save(con, first, second, current);
        } catch (SQLException | RuntimeException failure) {
            // 连接归还失败不能推翻已确认的 commit。
            log.error("Trade connection {} / {} ({})", first.id, second.id, result, failure);
        }
        return result;
    }

    /** 调用方持双方角色、全部实物背包和钱包锁，连接必须独占并由调用方关闭。 */
    static Outcome save(Connection con, Snapshot first, Snapshot second, BooleanSupplier current) {
        if (first.id > second.id) return save(con, second, first, current);
        if (first.id == second.id || first.accountId == second.accountId
                || !first.validFor(second) || !second.validFor(first)) return Outcome.FAILED;
        boolean started = false;
        boolean committing = false;
        try {
            if (!con.getAutoCommit()) return Outcome.FAILED;
            con.setAutoCommit(false);
            started = true;
            var versions = new ItemContainerVersion.Batch();
            first.wallet(con);
            second.wallet(con);
            first.inventory(con, versions);
            second.inventory(con, versions);
            int rows = BorrowedMapper.call(con, PlayerTradeMapper.class,
                    mapper -> mapper.insertPair(first.receipt, second.receipt));
            if (rows != 2) throw new SQLException("Incomplete trade receipts");
            if (!current.getAsBoolean()) {
                con.rollback();
                return Outcome.FAILED;
            }

            committing = true;
            con.commit();
            versions.committed();
            return Outcome.COMMITTED;
        } catch (SQLException | RuntimeException | Error failure) {
            boolean unknown = committing;
            if (started) {
                try {
                    // commit 抛错后此操作只能释放尚未提交的事务，不能据此认定未成交。
                    con.rollback();
                } catch (SQLException | RuntimeException rollback) {
                    unknown = true;
                    failure.addSuppressed(rollback);
                }
            }
            log.error("Trade commit {} / {} ({})", first.id, second.id,
                    unknown ? Outcome.UNKNOWN : Outcome.FAILED, failure);
            return unknown ? Outcome.UNKNOWN : Outcome.FAILED;
        }
    }
}
