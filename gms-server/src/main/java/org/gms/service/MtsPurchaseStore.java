package org.gms.service;

import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.MtsPurchaseMapper;
import org.gms.dao.mapper.MtsPurchaseMapper.Offer;
import org.gms.dao.mapper.MtsPurchaseMapper.Receipt;
import org.gms.dao.mapper.MtsPurchaseMapper.Wallet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** 购买和购物车共用一笔结算。JDBC 事务外只允许查找原卖家账号和核验本次提交的回执。 */
final class MtsPurchaseStore {
    private static final Logger log = LoggerFactory.getLogger(MtsPurchaseStore.class);

    @FunctionalInterface interface Connect {
        Connection open() throws SQLException;
    }

    record View(int character, int prepaid, long version) {}
    record Order(int buyer, View buyerView, int seller, View sellerView, Offer offer, boolean cart) {}
    enum Status { REJECTED, COMMITTED, UNKNOWN }
    record Result(Status status, Receipt receipt) {}

    private static final Result REJECTED = new Result(Status.REJECTED, null);
    private MtsPurchaseStore() {}

    static Result settle(Connect source, Order order, BooleanSupplier current) {
        Offer offer = order.offer();
        if (offer == null || order.buyer() <= 0 || order.seller() <= 0 || order.buyer() == order.seller()
                || order.buyerView() == null || order.buyerView().character() <= 0
                || offer.seller() == order.buyerView().character() || offer.seller() <= 0
                || offer.id() <= 0 || offer.itemId() <= 0 || offer.quantity() <= 0 || offer.quantity() > Short.MAX_VALUE
                || MtsPurchaseService.cost(offer.price()) < 0) return REJECTED;

        Receipt pending = null;
        boolean committed = false;
        try (Connection con = source.open()) {
            if (!con.getAutoCommit()) return REJECTED;
            con.setAutoCommit(false);
            try {
                Receipt row = BorrowedMapper.call(con, MtsPurchaseMapper.class, mapper -> write(mapper, order));
                if (row == null || !current.getAsBoolean()) return REJECTED;
                pending = row;
                con.commit();
                committed = true;
            } finally {
                // 未提交时先回滚。回滚失败则直接释放，不得切换到自动提交。
                if (!committed) con.rollback();
                con.setAutoCommit(true);
            }
        } catch (SQLException | RuntimeException e) {
            log.warn("MTS settlement interrupted, listing={}, commitStarted={}, committed={}",
                    offer.id(), pending != null, committed, e);
        }
        if (pending == null) return REJECTED;
        if (committed || confirmed(source, pending)) return new Result(Status.COMMITTED, pending);
        return new Result(Status.UNKNOWN, pending);
    }

    private static boolean confirmed(Connect source, Receipt receipt) {
        // 必须归还第一条连接后才能借用第二条。缺失或他人的回执不能证明本次已成交。
        try (Connection con = source.open()) {
            return BorrowedMapper.call(con, MtsPurchaseMapper.class,
                    m -> m.confirmed(receipt.offer().id(), receipt.request()) != null);
        } catch (SQLException | RuntimeException e) {
            log.warn("MTS receipt lookup failed, listing={}", receipt.offer().id(), e);
            return false;
        }
    }

    private static Receipt write(MtsPurchaseMapper mapper, Order order) {
        Offer offer = order.offer();
        int buyerId = order.buyer(), sellerId = order.seller();
        // 先锁账号再锁角色，账号固定升序。卖家可能登录的是同账号的另一个角色。
        Wallet first = mapper.lock(Math.min(buyerId, sellerId));
        Wallet second = mapper.lock(Math.max(buyerId, sellerId));
        Wallet buyer = buyerId < sellerId ? first : second;
        Wallet seller = buyerId < sellerId ? second : first;
        if (!matches(buyer, buyerId, order.buyerView()) || !matches(seller, sellerId, order.sellerView())) return null;
        int cid = order.buyerView().character();
        if (!Integer.valueOf(buyerId).equals(mapper.lockOwner(cid))
                || !Integer.valueOf(sellerId).equals(mapper.lockOwner(offer.seller()))) return null;
        if (order.sellerView() != null && order.sellerView().character() != offer.seller()
                && !Integer.valueOf(sellerId).equals(mapper.lockOwner(order.sellerView().character()))) return null;
        int cost = MtsPurchaseService.cost(offer.price());
        if (buyer.prepaid() < cost || seller.prepaid() > Integer.MAX_VALUE - offer.price()) return null;
        if (mapper.transfer(offer, cid, LocalDate.now().toString(), System.currentTimeMillis()) != 1) return null;
        if (order.cart() && mapper.lockCart(offer.id(), cid) == null) return null;
        if (mapper.adjust(buyer, buyer.prepaid() - cost) != 1
                || mapper.adjust(seller, seller.prepaid() + offer.price()) != 1) return null;
        mapper.removeCarts(offer.id());
        var receipt = new Receipt(UUID.randomUUID().toString(), buyerId, cid, sellerId, offer, cost,
                buyer.prepaid(), seller.prepaid(), buyer.version() + 1, seller.version() + 1, order.cart());
        return mapper.record(receipt) == 1 ? receipt : null;
    }

    private static boolean matches(Wallet wallet, int account, View view) {
        if (wallet == null || wallet.account() != account || wallet.prepaid() < 0
                || wallet.version() < 0 || wallet.version() == Long.MAX_VALUE) return false;
        if (view == null) return wallet.loggedIn() == 0;
        return wallet.loggedIn() == 2 && view.character() > 0 && wallet.prepaid() == view.prepaid()
                && wallet.version() == view.version();
    }
}
