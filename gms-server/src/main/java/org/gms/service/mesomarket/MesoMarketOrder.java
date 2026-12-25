package org.gms.service.mesomarket;

import org.gms.dao.model.StoreRow;
import java.sql.SQLException;
import java.sql.Timestamp;

/**
 * 金币市场订单（照搬 282 jar {@code net.swordie.ms.world.tms282.mesomarket.MesoMarketOrder} record）。
 *
 * <p><b>字节码依据（javap 逐行）</b>：
 * <ul>
 *   <li>14 字段顺序：{@code MesoMarketOrder.javap.txt:3-19} —— id / createdAt / worldId / userId /
 *       characterId / buy / price / count / tradeCount / receivedCount / escrowMeso /
 *       pendingMeso / pendingPoints / state，本类 field 顺序逐一致。</li>
 *   <li>状态常量：{@code MesoMarketOrder.javap.txt:33-36} —— OPEN / FILLED / CANCELLED。</li>
 *   <li>{@link #remaining()}：{@code MesoMarketOrder.javap.txt:85-92} —— count - tradeCount。</li>
 *   <li>{@link #open()}：{@code MesoMarketOrder.javap.txt:94-100} —— "OPEN".equals(state)。</li>
 *   <li>{@link #read(StoreRow)}：{@code MesoMarketOrder.javap.txt:102-149} —— 逐列 getLong/getTimestamp/
 *       getInt/getBoolean/getString，列名与 V1.11.39__mesomarket.sql 完全一致。</li>
 * </ul>
 *
 * <p>不可变值对象：撮合时先 {@code SELECT ... FOR UPDATE} 读快照（Store.lock），
 * 再以条件 UPDATE 落库，之后重新 lock 刷新内存，杜绝并发超卖/重复领取。
 */
public final class MesoMarketOrder {

    /** 282 MesoMarketOrder.OPEN（javap:34）。 */
    public static final String OPEN = "OPEN";
    /** 282 MesoMarketOrder.FILLED（javap:35）。 */
    public static final String FILLED = "FILLED";
    /** 282 MesoMarketOrder.CANCELLED（javap:36）。 */
    public static final String CANCELLED = "CANCELLED";

    private final long id;
    private final Timestamp createdAt;
    private final int worldId;
    private final int userId;
    private final int characterId;
    private final boolean buy;
    private final long price;
    private final long count;
    private final long tradeCount;
    private final long receivedCount;
    private final long escrowMeso;
    private final long pendingMeso;
    private final long pendingPoints;
    private final String state;

    public MesoMarketOrder(long id, Timestamp createdAt, int worldId, int userId, int characterId,
                           boolean buy, long price, long count, long tradeCount, long receivedCount,
                           long escrowMeso, long pendingMeso, long pendingPoints, String state) {
        this.id = id;
        this.createdAt = createdAt;
        this.worldId = worldId;
        this.userId = userId;
        this.characterId = characterId;
        this.buy = buy;
        this.price = price;
        this.count = count;
        this.tradeCount = tradeCount;
        this.receivedCount = receivedCount;
        this.escrowMeso = escrowMeso;
        this.pendingMeso = pendingMeso;
        this.pendingPoints = pendingPoints;
        this.state = state;
    }

    /** 282 MesoMarketOrder.remaining()（javap:85-92）：剩余未成交数量。 */
    public long remaining() {
        return count - tradeCount;
    }

    /** 282 MesoMarketOrder.open()（javap:94-100）：状态是否仍为 OPEN。 */
    public boolean open() {
        return OPEN.equals(state);
    }

    /** 282 MesoMarketOrder.read(StoreRow)（javap:102-149）：按列名读取一行订单。 */
    static MesoMarketOrder read(StoreRow rs) throws SQLException {
        return new MesoMarketOrder(
                rs.getLong("id"),
                rs.getTimestamp("created_at"),
                rs.getInt("world_id"),
                rs.getInt("user_id"),
                rs.getInt("character_id"),
                rs.getBoolean("is_buy"),
                rs.getLong("price"),
                rs.getLong("count"),
                rs.getLong("trade_count"),
                rs.getLong("received_count"),
                rs.getLong("escrow_meso"),
                rs.getLong("pending_meso"),
                rs.getLong("pending_points"),
                rs.getString("state"));
    }

    // 访问器：与 282 record 的 id()/createdAt()/... 一一对应。
    public long id() { return id; }
    public Timestamp createdAt() { return createdAt; }
    public int worldId() { return worldId; }
    public int userId() { return userId; }
    public int characterId() { return characterId; }
    public boolean buy() { return buy; }
    public long price() { return price; }
    public long count() { return count; }
    public long tradeCount() { return tradeCount; }
    public long receivedCount() { return receivedCount; }
    public long escrowMeso() { return escrowMeso; }
    public long pendingMeso() { return pendingMeso; }
    public long pendingPoints() { return pendingPoints; }
    public String state() { return state; }

    @Override
    public String toString() {
        return "MesoMarketOrder{id=" + id + ", world=" + worldId + ", user=" + userId
                + ", char=" + characterId + ", buy=" + buy + ", price=" + price
                + ", count=" + count + ", traded=" + tradeCount + ", received=" + receivedCount
                + ", escrow=" + escrowMeso + ", pendingMeso=" + pendingMeso
                + ", pendingPoints=" + pendingPoints + ", state=" + state + '}';
    }
}
