package org.gms.service.persistence;

import org.gms.dao.BorrowedMapper;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Spring 入口注入受管 Mapper。旧游戏对象可在现有事务内借用 Mapper，外层仍负责事务边界。
 * open 持有的短连接仅在操作结束时释放。using 不接管调用方的连接。
 */
public abstract class MapperService<M> implements AutoCloseable {
    private final Class<M> type;
    private final M mapper;
    private final Connection connection;
    private final boolean owned;

    protected MapperService(Class<M> type, M mapper) {
        this.type = type;
        this.mapper = Objects.requireNonNull(mapper);
        this.connection = null;
        this.owned = false;
    }

    protected MapperService(Class<M> type, Connection connection, boolean owned) {
        this.type = type;
        this.mapper = null;
        this.connection = Objects.requireNonNull(connection);
        this.owned = owned;
    }

    protected final <R> R mapped(Function<M, R> operation) throws SQLException {
        if (mapper != null) return operation.apply(mapper);
        return BorrowedMapper.call(connection, type, operation);
    }

    protected final <T> void batch(List<T> rows, BiConsumer<M,T> write) throws SQLException {
        if (mapper != null) {
            for (T row : rows) write.accept(mapper, row);
        } else {
            BorrowedMapper.batch(connection, type, rows, write);
        }
    }

    protected final boolean ownsConnection() { return owned; }

    /** 仅供需要共享同一连接的存档及结算接口。 */
    public final Connection connection() {
        if (connection == null) throw new IllegalStateException(type.getName());
        return connection;
    }

    @Override public final void close() throws SQLException {
        if (owned) connection.close();
    }
}
