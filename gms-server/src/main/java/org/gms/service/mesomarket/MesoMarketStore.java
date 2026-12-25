package org.gms.service.mesomarket;

import org.gms.dao.JdbcStatements;
import org.gms.util.DatabaseConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * 金币市场数据层（照搬 282 jar {@code net.swordie.ms.world.tms282.mesomarket.MesoMarketStore}）。
 *
 * <p><b>字节码依据（evidence/javap/MesoMarketStore.javap.txt，逐方法）</b>：
 * <ol>
 *   <li>{@code placeAndMatch} :253-399 —— getConnection → setAutoCommit(false) → INSERT 订单 OPEN
 *       （escrow = is_buy ? price*count : 0，:292-299）→ getGeneratedKeys → match → commit，
 *       异常 rollback（:371-375）+ finally close。</li>
 *   <li>{@code lock} :400-462 —— {@code SELECT * ... WHERE id=? FOR UPDATE}，行锁防并发。</li>
 *   <li>{@code match} :463-783 —— 价格优先时间优先：买单 {@code price<=? ORDER BY price ASC,id ASC}、
 *       卖单 {@code price>=? ORDER BY price DESC,id ASC}（:484-489）；跳过同账号（:503-513）；
 *       gross=makerPrice*qty、tax=config.tax(gross)（:572-583）；卖方 UPDATE（:608-651）
 *       递减 escrow/累加 pendingPoints/pendingMeso，买方 UPDATE（:653-690）只累加 pendingMeso；
 *       INSERT 成交 gross_meso/tax_meso（:692-745）；循环 lock 刷新 taker 直到无剩余（:746-768）。</li>
 *   <li>{@code cancel} :784-886 —— 单连接事务 + lock + 归属/OPEN 校验，退 escrow 转 pending、
 *       pendingPoints 累加未成交卖方额度、state=CANCELLED（:815-825）。</li>
 *   <li>{@code claim} :887-1140 —— {@code SELECT ... FOR UPDATE} 汇总 pending，
 *       按可领取额度上限决定 mesoOk/pointsOk（:971-994），条件 UPDATE 清零已领字段 +
 *       received_count 累加（:1028-1047），commit；不可领取则 rollback 并回 deferred 标记。</li>
 *   <li>{@code restorePending} :1141-1216 —— 补偿回滚 pending（异常发给玩家后 DB 回滚）。</li>
 *   <li>{@code book} :1217-1332 —— 按 price 聚合 SUM(count-trade_count)/COUNT(*)，
 *       买单 DESC / 卖单 ASC（BootstrapMethods recipe :2705/#306）。</li>
 *   <li>{@code ordersOf} :1333-1399 —— 我的订单（OPEN 或有 pending），LIMIT 50。</li>
 *   <li>{@code lastTradePrice} :1424-1508 —— 最近成交价。</li>
 * </ol>
 *
 * <p><b>本端差异（严格执行用户约束）</b>：282 在 java 常量里 CREATE TABLE（javap:7-9），
 * 本端<b>禁止</b>——DDL 全部落 {@code db/migration/V1.11.39__mesomarket.sql}，由 Flyway 随部署执行。
 * DAO 只做 SELECT/INSERT/UPDATE，不 CREATE。连接源改为本端 {@link DatabaseConnection}。
 * 在 282 未做条件 UPDATE 的地方（卖方/买方结算）本端追加 {@code executeUpdate()!=1 → rollback}，
 * 与本端 AuctionService:495/561 的防超卖范式一致，提升并发安全。
 */
public final class MesoMarketStore {

    private static final Logger log = LoggerFactory.getLogger(MesoMarketStore.class);

    // ---------------------------------------------------------------- SQL 常量（与 282 字节码逐字对齐）
    /** 282 placeAndMatch INSERT（javap:262）。 */
    private static final String INSERT_ORDER =
            JdbcStatements.sql(MesoMarketStore.class, "insertOrder");
    /** 282 lock SELECT（javap:403）。 */
    private static final String SELECT_LOCK =
            JdbcStatements.sql(MesoMarketStore.class, "selectLock");
    /** 282 match 撮合候选（BootstrapMethods #300，javap -v:2705）：买单价降、卖单价升，时间优先 id ASC。 */
    private static final String SELECT_MATCH_PREFIX =
            JdbcStatements.sql(MesoMarketStore.class, "selectMatchPrefix");
    /** 282 match 卖方结算（javap:608）：escrow 递减，pendingPoints/pendingMeso 累加，满额置 FILLED。 */
    private static final String UPDATE_SELLER =
            JdbcStatements.sql(MesoMarketStore.class, "updateSeller");
    /** 282 match 买方结算（javap:653）：只累加 pendingMeso，满额置 FILLED。 */
    private static final String UPDATE_BUYER =
            JdbcStatements.sql(MesoMarketStore.class, "updateBuyer");
    /** 282 match 成交记录（javap:692）：gross_meso / tax_meso。 */
    private static final String INSERT_TRADE =
            JdbcStatements.sql(MesoMarketStore.class, "insertTrade");
    /** 282 countCreatedToday（javap:87）。 */
    private static final String COUNT_TODAY =
            JdbcStatements.sql(MesoMarketStore.class, "countToday");
    /** 282 countOpen（javap:173）。 */
    private static final String COUNT_OPEN =
            JdbcStatements.sql(MesoMarketStore.class, "countOpen");
    /** 282 cancel（javap:816）。 */
    private static final String UPDATE_CANCEL =
            JdbcStatements.sql(MesoMarketStore.class, "updateCancel");
    /** 282 claim 汇总（javap:904）。 */
    private static final String SELECT_PENDING =
            JdbcStatements.sql(MesoMarketStore.class, "selectPending");
    /** 282 restorePending（javap:1146）。 */
    private static final String UPDATE_RESTORE =
            JdbcStatements.sql(MesoMarketStore.class, "updateRestore");
    /** 282 book（BootstrapMethods #306，javap -v:2712）：{@code ORDER BY price <DIR>} 由参数拼入。 */
    private static final String SELECT_BOOK_PREFIX =
            JdbcStatements.sql(MesoMarketStore.class, "selectBookPrefix");
    /** 282 ordersOf（javap:1343）。 */
    private static final String SELECT_ORDERS =
            JdbcStatements.sql(MesoMarketStore.class, "selectOrders");
    /** 282 lastTradePrice（javap:1430）。 */
    private static final String SELECT_LAST_PRICE =
            JdbcStatements.sql(MesoMarketStore.class, "selectLastPrice");

    private MesoMarketStore() {
    }

    /** 282 Fill record（javap MesoMarketStore$Fill.javap.txt:19-110）：一次撮合的成交明细。 */
    public static final class Fill {
        private final long takerId;
        private final long makerId;
        private final int makerCharacterId;
        private final boolean makerIsBuy;
        private final long price;
        private final long count;
        private final long grossMeso;
        private final long taxMeso;

        public Fill(long takerId, long makerId, int makerCharacterId, boolean makerIsBuy,
                    long price, long count, long grossMeso, long taxMeso) {
            this.takerId = takerId;
            this.makerId = makerId;
            this.makerCharacterId = makerCharacterId;
            this.makerIsBuy = makerIsBuy;
            this.price = price;
            this.count = count;
            this.grossMeso = grossMeso;
            this.taxMeso = taxMeso;
        }

        public long takerId() { return takerId; }
        public long makerId() { return makerId; }
        public int makerCharacterId() { return makerCharacterId; }
        public boolean makerIsBuy() { return makerIsBuy; }
        public long price() { return price; }
        public long count() { return count; }
        public long grossMeso() { return grossMeso; }
        public long taxMeso() { return taxMeso; }
    }

    /** 282 PlaceResult record（javap MesoMarketStore$PlaceResult.javap.txt:7-54）。 */
    public static final class PlaceResult {
        private final long orderId;
        private final List<Fill> fills;

        public PlaceResult(long orderId, List<Fill> fills) {
            this.orderId = orderId;
            this.fills = fills;
        }

        public long orderId() { return orderId; }
        public List<Fill> fills() { return fills; }

        /** 282 PlaceResult.filled()（javap:19-28）：fills 的 count 求和。 */
        public long filled() {
            long total = 0;
            for (Fill f : fills) {
                total += f.count();
            }
            return total;
        }
    }

    /** 282 Claim record（javap MesoMarketStore$Claim.javap.txt:13-94）。 */
    public static final class Claim {
        private final long meso;
        private final long points;
        private final List<Long> orderIds;
        private final boolean mesoDeferred;
        private final boolean pointsDeferred;

        public Claim(long meso, long points, List<Long> orderIds, boolean mesoDeferred, boolean pointsDeferred) {
            this.meso = meso;
            this.points = points;
            this.orderIds = orderIds;
            this.mesoDeferred = mesoDeferred;
            this.pointsDeferred = pointsDeferred;
        }

        /** 282 Claim.empty()（javap:34-49）：无可发且无 deferred。 */
        public boolean empty() {
            return meso == 0 && points == 0 && !mesoDeferred && !pointsDeferred;
        }

        public long meso() { return meso; }
        public long points() { return points; }
        public List<Long> orderIds() { return orderIds; }
        public boolean mesoDeferred() { return mesoDeferred; }
        public boolean pointsDeferred() { return pointsDeferred; }
    }

    /** 282 PriceLevel record（javap MesoMarketStore$PriceLevel.javap.txt:9-55）。 */
    public static final class PriceLevel {
        private final long price;
        private final long count;
        private final int orders;

        public PriceLevel(long price, long count, int orders) {
            this.price = price;
            this.count = count;
            this.orders = orders;
        }

        public long price() { return price; }
        public long count() { return count; }
        public int orders() { return orders; }
    }

    /** 282 countCreatedToday（javap:81-166）。 */
    public static int countCreatedToday(int userId) throws SQLException {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(COUNT_TODAY)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /** 282 countOpen（javap:167-252）。 */
    public static int countOpen(int userId) throws SQLException {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(COUNT_OPEN)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /**
     * 282 placeAndMatch（javap:253-399）：单连接事务 INSERT 订单 + escrow 托管 + match 撮合 + commit。
     * 异常 rollback（:371-375），枫币/点券由 Service 层在 DB 失败时 refundEscrow（Service:409-442）。
     *
     * @param buy true=买单（escrow=price*count），false=卖单（escrow=0，托管的是背包物品，由 handler 层扣除）
     */
    public static PlaceResult placeAndMatch(MesoMarketConfig cfg, int worldId, int userId, int characterId,
                                            boolean buy, long price, long count) throws SQLException {
        Connection con = null;
        boolean prevAutoCommit = true;
        try {
            con = DatabaseConnection.getConnection();
            prevAutoCommit = con.getAutoCommit();
            con.setAutoCommit(false); // 282 javap:258-260

            long orderId;
            try (PreparedStatement ps = con.prepareStatement(INSERT_ORDER, PreparedStatement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, worldId);
                ps.setInt(2, userId);
                ps.setInt(3, characterId);
                ps.setBoolean(4, buy);
                ps.setLong(5, price);
                ps.setLong(6, count);
                // 282 javap:290-299：is_buy ? multiplyExact(price,count) : 0
                ps.setLong(7, buy ? Math.multiplyExact(price, count) : 0L);
                if (ps.executeUpdate() != 1) { // 本端追加防超卖/落库失败判定（AuctionService:495 同款）
                    con.rollback();
                    throw new SQLException("insert meso market order affected 0 row");
                }
                try (ResultSet keys = ps.getGeneratedKeys()) { // 282 javap:303-317
                    if (!keys.next()) {
                        throw new SQLException("no generated order id");
                    }
                    orderId = keys.getLong(1);
                }
            }

            List<Fill> fills = match(con, cfg, orderId); // 282 javap:352-355
            con.commit(); // 282 javap:357
            log.info("[金币市场] 上架+撮合提交 orderId={} world={} user={} char={} buy={} price={} count={} fills={}",
                    orderId, worldId, userId, characterId, buy, price, count, fills.size());
            return new PlaceResult(orderId, fills);
        } catch (SQLException | RuntimeException e) {
            if (con != null) {
                try { con.rollback(); } catch (SQLException ignore) { /* 回滚失败不覆盖原异常 */ }
            }
            log.warn("[金币市场] 上架+撮合失败 user={} buy={} price={} count={}: {}",
                    userId, buy, price, count, e.toString());
            throw e;
        } finally {
            if (con != null) {
                try { con.setAutoCommit(prevAutoCommit); } catch (SQLException ignore) { /* 恢复连接默认态 */ }
            }
        }
    }

    /** 282 lock（javap:400-462）：行锁读订单。 */
    private static MesoMarketOrder lock(Connection con, long orderId) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT_LOCK)) {
            ps.setLong(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? MesoMarketOrder.read(rs) : null;
            }
        }
    }

    /**
     * 282 match（javap:463-783）：价格优先时间优先撮合，双方结算 + 成交记录在同一连接事务内完成。
     * 条件 UPDATE 命中数校验（本端强化，AuctionService:561 范式）确保并发下卖方结算不超卖。
     */
    private static List<Fill> match(Connection con, MesoMarketConfig cfg, long takerOrderId) throws SQLException {
        List<Fill> fills = new ArrayList<>();
        MesoMarketOrder taker = lock(con, takerOrderId); // 282 javap:469-477
        while (taker != null && taker.open() && taker.remaining() > 0) {
            // 282 javap:484-489：买单找最低卖价，卖单找最高买价，同价按 id 升序（时间优先）。
            String sql = SELECT_MATCH_PREFIX
                    + (taker.buy() ? JdbcStatements.sql(MesoMarketStore.class, "matchPriceOrderByPriceAscIdAsc") : JdbcStatements.sql(MesoMarketStore.class, "matchPriceOrderByPriceDescIdAsc"))
                    + JdbcStatements.sql(MesoMarketStore.class, "matchLimit1ForUpdate");
            MesoMarketOrder maker;
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setInt(1, taker.worldId());
                ps.setBoolean(2, !taker.buy());
                ps.setInt(3, taker.userId()); // 282 javap:510-513：跳过同账号自成交
                ps.setLong(4, taker.price());
                try (ResultSet rs = ps.executeQuery()) {
                    maker = rs.next() ? MesoMarketOrder.read(rs) : null;
                }
            }
            if (maker == null) {
                break; // 282 javap:564-566
            }

            long qty = Math.min(taker.remaining(), maker.remaining()); // 282 javap:567-572
            long makerPrice = maker.price();
            long gross = Math.multiplyExact(makerPrice, qty);   // 282 javap:573-579
            long tax = cfg.tax(gross);                          // 282 javap:580-583
            MesoMarketOrder buyOrder = taker.buy() ? taker : maker;   // 282 javap:584-590
            MesoMarketOrder sellOrder = taker.buy() ? maker : taker;  // 282 javap:591-597
            long sellPriceTotal = Math.multiplyExact(buyOrder.price(), qty); // 282 javap:598-602
            long sellerRefund = sellPriceTotal - gross;               // 282 javap:603-606
            // 282 javap:608-651：卖方 escrow 递减 + pendingPoints + pendingMeso + 满额 FILLED
            try (PreparedStatement ps = con.prepareStatement(UPDATE_SELLER)) {
                ps.setLong(1, qty);
                ps.setLong(2, qty);
                ps.setLong(3, sellPriceTotal);
                ps.setLong(4, sellerRefund);
                ps.setLong(5, sellOrder.id());
                if (ps.executeUpdate() != 1) {
                    con.rollback();
                    throw new SQLException("seller settlement lost, sellOrder=" + sellOrder.id());
                }
            }
            // 282 javap:653-690：买方 pendingMeso 累加 + 满额 FILLED
            try (PreparedStatement ps = con.prepareStatement(UPDATE_BUYER)) {
                ps.setLong(1, qty);
                ps.setLong(2, gross - tax);
                ps.setLong(3, buyOrder.id());
                if (ps.executeUpdate() != 1) {
                    con.rollback();
                    throw new SQLException("buyer settlement lost, buyOrder=" + buyOrder.id());
                }
            }
            // 282 javap:692-745：成交记录 gross_meso / tax_meso
            try (PreparedStatement ps = con.prepareStatement(INSERT_TRADE)) {
                ps.setInt(1, taker.worldId());
                ps.setLong(2, buyOrder.id());
                ps.setLong(3, sellOrder.id());
                ps.setLong(4, makerPrice);
                ps.setLong(5, qty);
                ps.setLong(6, gross);
                ps.setLong(7, tax);
                if (ps.executeUpdate() != 1) {
                    con.rollback();
                    throw new SQLException("insert meso market trade affected 0 row");
                }
            }

            fills.add(new Fill(taker.id(), maker.id(), maker.characterId(), maker.buy(),
                    makerPrice, qty, gross, tax)); // 282 javap:746-763
            taker = lock(con, takerOrderId); // 282 javap:764-768：刷新剩余量继续撮合
        }
        return fills;
    }

    /**
     * 282 cancel（javap:784-886）：单连接事务，退 escrow + 未成交卖方额度转 pending + CANCELLED。
     * 归属/状态不符时 rollback 返回 null（282 javap:796-814）。
     */
    public static MesoMarketOrder cancel(int characterId, long orderId) throws SQLException {
        Connection con = null;
        boolean prevAutoCommit = true;
        try {
            con = DatabaseConnection.getConnection();
            prevAutoCommit = con.getAutoCommit();
            con.setAutoCommit(false);
            MesoMarketOrder order = lock(con, orderId);
            if (order == null || order.characterId() != characterId || !order.open()) {
                con.rollback();
                return null;
            }
            try (PreparedStatement ps = con.prepareStatement(UPDATE_CANCEL)) {
                ps.setLong(1, orderId);
                if (ps.executeUpdate() != 1) { // 本端追加条件命中校验
                    con.rollback();
                    return null;
                }
            }
            MesoMarketOrder updated = lock(con, orderId);
            con.commit();
            log.info("[金币市场] 撤单提交 orderId={} char={} state={}", orderId, characterId,
                    updated == null ? "?" : updated.state());
            return updated;
        } catch (SQLException | RuntimeException e) {
            if (con != null) {
                try { con.rollback(); } catch (SQLException ignore) { /* 不覆盖原异常 */ }
            }
            log.warn("[金币市场] 撤单失败 orderId={} char={}: {}", orderId, characterId, e.toString());
            throw e;
        } finally {
            if (con != null) {
                try { con.setAutoCommit(prevAutoCommit); } catch (SQLException ignore) { /* 恢复默认态 */ }
            }
        }
    }

    /**
     * 282 claim（javap:887-1140）：单连接事务，行锁汇总 pending，
     * 在可发额度内标记已领（pending_meso=0 / received_count+=pending_points / pending_points=0），
     * 超出额度部分保留并回 deferred 标记（282 javap:971-1020）。
     *
     * @param characterId 角色 ID
     * @param mesoRoom    玩家当前可容纳枫币额度（282: 499999999999 - getMoney）
     * @param pointsRoom  玩家当前可容纳点数额度（282: Integer.MAX_VALUE - getMaplePoints）
     */
    public static Claim claim(int characterId, long mesoRoom, long pointsRoom) throws SQLException {
        Connection con = null;
        boolean prevAutoCommit = true;
        try {
            con = DatabaseConnection.getConnection();
            prevAutoCommit = con.getAutoCommit();
            con.setAutoCommit(false); // 282 javap:891-894

            List<Long> orderIds = new ArrayList<>();
            long totalMeso = 0;
            long totalPoints = 0;
            try (PreparedStatement ps = con.prepareStatement(SELECT_PENDING)) {
                ps.setInt(1, characterId);
                try (ResultSet rs = ps.executeQuery()) { // 282 javap:903-936
                    while (rs.next()) {
                        orderIds.add(rs.getLong(1));
                        totalMeso = Math.addExact(totalMeso, rs.getLong(2));
                        totalPoints = Math.addExact(totalPoints, rs.getLong(3));
                    }
                }
            }

            boolean mesoOk = totalMeso > 0 && totalMeso <= mesoRoom;   // 282 javap:971-982
            boolean pointsOk = totalPoints > 0 && totalPoints <= pointsRoom; // 282 javap:983-994
            if (!mesoOk && !pointsOk) {
                con.rollback(); // 282 javap:999-1000：无可发额度，整笔回滚
                return new Claim(0, 0, orderIds, totalMeso > 0, totalPoints > 0);
            }

            // 282 javap:1028-1040：拼出的 UPDATE ... SET <meso部分><points部分> updated_at=CURRENT_TIMESTAMP(3)
            //   WHERE character_id=? AND (pending_meso>0 OR pending_points>0)
            String set = (mesoOk ? JdbcStatements.sql(MesoMarketStore.class, "claimPendingMeso0") : "")
                    + (pointsOk ? JdbcStatements.sql(MesoMarketStore.class, "claimReceivedCountReceivedCountPendingPointsPendi") : "");
            try (PreparedStatement ps = con.prepareStatement(
                    JdbcStatements.sql(MesoMarketStore.class, "claimUpdateTms282MesoMarket") + set + JdbcStatements.sql(MesoMarketStore.class, "claimUpdatedAtCurrentTimestamp3WhereCharacterId"))) {
                ps.setInt(1, characterId);
                if (ps.executeUpdate() < 1) { // 本端追加：并发下已被他人领取则回滚
                    con.rollback();
                    throw new SQLException("claim affected 0 row, char=" + characterId);
                }
            }
            con.commit(); // 282 javap:1066-1067
            log.info("[金币市场] 领取提交 char={} meso={} points={} mesoOk={} pointsOk={} orders={}",
                    characterId, totalMeso, totalPoints, mesoOk, pointsOk, orderIds.size());
            return new Claim(mesoOk ? totalMeso : 0, pointsOk ? totalPoints : 0, orderIds,
                    totalMeso > 0 && !mesoOk, totalPoints > 0 && !pointsOk);
        } catch (SQLException | RuntimeException e) {
            if (con != null) {
                try { con.rollback(); } catch (SQLException ignore) { /* 不覆盖原异常 */ }
            }
            log.warn("[金币市场] 领取失败 char={}: {}", characterId, e.toString());
            throw e;
        } finally {
            if (con != null) {
                try { con.setAutoCommit(prevAutoCommit); } catch (SQLException ignore) { /* 恢复默认态 */ }
            }
        }
    }

    /** 282 restorePending（javap:1141-1216）：补偿把已清零的 pending 退回订单。 */
    public static void restorePending(long orderId, long meso, long points) throws SQLException {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(UPDATE_RESTORE)) {
            ps.setLong(1, meso);
            ps.setLong(2, points);
            ps.setLong(3, points);
            ps.setLong(4, orderId);
            if (ps.executeUpdate() != 1) { // 282 javap:1166-1174 原判定
                throw new SQLException("restore pending order " + orderId + " vanished");
            }
            log.warn("[金币市场] 补偿回滚 pending orderId={} meso={} points={}", orderId, meso, points);
        }
    }

    /** 282 book（javap:1217-1332）：按价格聚合挂单量/笔数。buy=true 价格降序（买单在前）。 */
    public static List<PriceLevel> book(int worldId, boolean buy, int depth) throws SQLException {
        List<PriceLevel> levels = new ArrayList<>();
        String sql = SELECT_BOOK_PREFIX + (buy ? JdbcStatements.sql(MesoMarketStore.class, "bookDesc") : JdbcStatements.sql(MesoMarketStore.class, "bookAsc")) + JdbcStatements.sql(MesoMarketStore.class, "bookLimit"); // BootstrapMethods #306
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, worldId);
            ps.setBoolean(2, buy);
            ps.setInt(3, Math.max(1, depth)); // 282 javap:1242-1248
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    levels.add(new PriceLevel(rs.getLong(1), rs.getLong(2), rs.getInt(3)));
                }
            }
        }
        return levels;
    }

    /** 282 ordersOf（javap:1333-1399）：我的订单（OPEN 或有 pending），最多 50 条。 */
    public static List<MesoMarketOrder> ordersOf(int characterId) throws SQLException {
        List<MesoMarketOrder> orders = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(SELECT_ORDERS)) {
            ps.setInt(1, characterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    orders.add(MesoMarketOrder.read(rs));
                }
            }
        }
        return orders;
    }

    /** 282 lastTradePrice（javap:1424-1508）：最近一次成交价，无成交返回 0。 */
    public static long lastTradePrice(int worldId) throws SQLException {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(SELECT_LAST_PRICE)) {
            ps.setInt(1, worldId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }
}
