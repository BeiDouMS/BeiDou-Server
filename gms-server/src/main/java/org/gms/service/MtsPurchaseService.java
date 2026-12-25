package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.MtsPurchaseMapper;
import org.gms.dao.mapper.MtsPurchaseMapper.Offer;
import org.gms.dao.mapper.MtsPurchaseMapper.Wallet;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.server.CashShop;
import org.gms.service.MtsPurchaseStore.Connect;
import org.gms.service.MtsPurchaseStore.Order;
import org.gms.service.MtsPurchaseStore.Status;
import org.gms.service.MtsPurchaseStore.View;
import org.gms.util.DatabaseConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.function.BooleanSupplier;

/** 商城交易使用抵用券。仅在确认提交后发布在线余额，离线卖家下次进入时读取新版本。 */
public final class MtsPurchaseService {
    private static final Logger log = LoggerFactory.getLogger(MtsPurchaseService.class);

    private MtsPurchaseService() {}

    public static int cost(int price) {
        long total = price + 100L + price / 10;
        return price >= 110 && total <= Integer.MAX_VALUE ? (int) total : -1;
    }

    public static Wallet loadWallet(int account) {
        try (Connection con = DatabaseConnection.getConnection()) {
            Wallet row = BorrowedMapper.call(con, MtsPurchaseMapper.class, mapper -> mapper.load(account));
            if (row == null) throw new SQLException("Missing wallet");
            return row;
        } catch (SQLException e) {
            throw new IllegalStateException("Cash wallet unavailable", e);
        }
    }

    /** 锁一直保留到调用方提交存档，防止核验与原有钱包 UPDATE 之间发生离线成交。 */
    public static void checkSaveVersion(Connection con, int account, long version) throws SQLException {
        if (con.getAutoCommit()) throw new SQLException("Wallet save requires a transaction");
        Wallet wallet = BorrowedMapper.call(con, MtsPurchaseMapper.class, mapper -> mapper.lock(account));
        if (wallet == null || wallet.version() != version) throw new SQLException("Stale MTS wallet");
    }

    private record Online(Client client, Character player, CashShop shop, int account, int cid) {
        static Online capture(Client client) {
            Character player = client == null ? null : client.getPlayer();
            CashShop shop = player == null ? null : player.getCashShop();
            return shop == null ? null : new Online(client, player, shop, client.getAccID(), player.getId());
        }

        boolean current(SessionCoordinator sessions) {
            return account > 0 && cid > 0 && sessions.onlineClient(account) == client
                    && client.getPlayer() == player && player.getClient() == client
                    && player.getId() == cid && player.getAccountId() == account && client.getAccID() == account
                    && client.getWorld() == player.getWorld() && client.isLoggedIn()
                    && client.isSessionActive() && player.getCashShop() == shop && player.readyForSlotPurchase();
        }

        View view() {
            return new View(cid, shop.getCash(CashShop.NX_PREPAID), shop.mtsWalletVersion());
        }

        void disconnect() {
            try {
                if (client.isSessionActive()) client.closeSession();
            } catch (RuntimeException failure) {
                log.warn("MTS frozen session could not be closed, account={}", account, failure);
            }
        }
    }

    public static boolean purchase(Client client, int listing, boolean cart) {
        return purchase(client, listing, cart, SessionCoordinator.getInstance(), DatabaseConnection::getConnection);
    }

    static boolean purchase(Client client, int listing, boolean cart, SessionCoordinator sessions, Connect source) {
        Online buyer = Online.capture(client);
        if (buyer == null || listing <= 0) return false;
        Offer offer = buyer.shop.offer(listing, cart);
        if (offer == null || offer.id() != listing || buyer.cid == offer.seller() || cost(offer.price()) < 0) return false;
        // 仅预查可能需要锁定的会话，进入事务前归还连接。写入前再次锁定并核对角色归属。
        Integer sellerAccount;
        try (Connection con = source.open()) {
            sellerAccount = BorrowedMapper.call(con, MtsPurchaseMapper.class, mapper -> mapper.owner(offer.seller()));
        } catch (SQLException | RuntimeException failure) {
            log.warn("MTS seller lookup failed, listing={}", listing, failure);
            return false;
        }
        if (sellerAccount == null || sellerAccount <= 0 || buyer.account == sellerAccount) return false;
        Client sellerClient = sessions.onlineClient(sellerAccount);
        Online seller = Online.capture(sellerClient);
        if (sellerClient != null && (seller == null || seller.account != sellerAccount || seller.cid == buyer.cid)) return false;

        Status result;
        if (seller == null) {
            synchronized (buyer.player) {
                synchronized (buyer.shop) {
                    result = settle(source, sessions, buyer, sellerAccount, null, offer, cart);
                }
            }
        } else {
            // 和 Trade.settleBoth 保持相同的角色锁顺序，再按相同顺序获取钱包锁。
            Online first = buyer.cid < seller.cid ? buyer : seller;
            Online second = first == buyer ? seller : buyer;
            synchronized (first.player) {
                synchronized (second.player) {
                    synchronized (first.shop) {
                        synchronized (second.shop) {
                            result = settle(source, sessions, buyer, sellerAccount, seller, offer, cart);
                        }
                    }
                }
            }
        }
        if (result == Status.UNKNOWN) {
            buyer.disconnect();
            if (seller != null) seller.disconnect();
        }
        return result == Status.COMMITTED;
    }

    private static Status settle(Connect source, SessionCoordinator sessions, Online buyer, int sellerAccount,
                                 Online seller, Offer offer, boolean cart) {
        BooleanSupplier current = () -> buyer.current(sessions) && offer.equals(buyer.shop.offer(offer.id(), cart))
                && (seller == null ? sessions.onlineClient(sellerAccount) == null : seller.current(sessions));
        if (!current.getAsBoolean()) return Status.REJECTED;
        Order order = new Order(buyer.account, buyer.view(), sellerAccount, seller == null ? null : seller.view(), offer, cart);
        var result = MtsPurchaseStore.settle(source, order, current);
        if (result.status() == Status.REJECTED) return Status.REJECTED;
        var receipt = result.receipt();
        try {
            if (result.status() == Status.COMMITTED && current.getAsBoolean()
                    && buyer.shop.publishMts(receipt.buyerBefore(), receipt.buyerBefore() - receipt.cost(), receipt.buyerVersion())
                    && (seller == null || seller.shop.publishMts(receipt.sellerBefore(),
                    receipt.sellerBefore() + offer.price(), receipt.sellerVersion()))) return Status.COMMITTED;
        } catch (RuntimeException failure) {
            log.warn("MTS wallet publication failed, listing={}", offer.id(), failure);
        }
        // 无法确认结果或连接已被替换，旧对象禁止继续存档，释放监视器后才断开连接。
        buyer.player.requireInventoryReload();
        if (seller != null) seller.player.requireInventoryReload();
        log.warn("MTS wallet reload required, listing={}, status={}", offer.id(), result.status());
        return Status.UNKNOWN;
    }
}
