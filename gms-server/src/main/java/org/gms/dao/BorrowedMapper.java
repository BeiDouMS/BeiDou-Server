package org.gms.dao;

import org.apache.ibatis.exceptions.PersistenceException;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.ExecutorType;
import org.apache.ibatis.session.LocalCacheScope;
import org.apache.ibatis.session.defaults.DefaultSqlSession;
import org.apache.ibatis.transaction.Transaction;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.Objects;
import java.util.function.Function;

/**
 * 仅用于已有 JDBC 事务中的独立游戏 Mapper。调用方决定提交、回滚和连接生命周期。
 * Spring 管理的服务应直接注入 Mapper。这里不打开另一个数据源连接。
 */
public final class BorrowedMapper {
    private BorrowedMapper() {}

    private static final ClassValue<Configuration> METADATA = new ClassValue<>() {
        @Override protected Configuration computeValue(Class<?> mapper) {
            var config = new Configuration();
            config.setCacheEnabled(false);
            config.setCallSettersOnNulls(true);
            config.setReturnInstanceForEmptyRow(true);
            config.setLocalCacheScope(LocalCacheScope.STATEMENT);
            config.addMapper(mapper);
            return config;
        }
    };

    public static <M,R> R call(Connection connection, Class<M> mapperType,
                                Function<M,R> operation) throws SQLException {
        Objects.requireNonNull(connection);
        var config = METADATA.get(mapperType);
        // SIMPLE 不延迟批处理，行数与生成主键在调用点可用。会话仅释放自己的执行器。
        var executor = config.newExecutor(new Borrowed(connection), ExecutorType.SIMPLE);
        try (var session = new DefaultSqlSession(config, executor, true)) {
            return operation.apply(session.getMapper(mapperType));
        } catch (PersistenceException error) {
            for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException sql) throw sql;
            }
            throw new SQLException(mapperType.getName(), error);
        }
    }

    /** 只提交到驱动的批次队列。与普通调用一样，业务事务由外层拥有。 */
    public static <M,T> void batch(Connection connection, Class<M> type, List<T> rows,
                                   BiConsumer<M,T> write) throws SQLException {
        if (rows.isEmpty()) return;
        var config = METADATA.get(type);
        var executor = config.newExecutor(new Borrowed(connection), ExecutorType.BATCH);
        try (var session = new DefaultSqlSession(config, executor, true)) {
            var mapper = session.getMapper(type);
            int pending = 0;
            for (T row : rows) {
                write.accept(mapper, row);
                if (++pending == 256) {
                    flush(session, pending);
                    pending = 0;
                }
            }
            if (pending != 0) flush(session, pending);
        } catch (PersistenceException error) {
            throw new SQLException(type.getName(), error);
        }
    }

    private static void flush(DefaultSqlSession session, int expected) throws SQLException {
        int received = 0;
        for (var batch : session.flushStatements()) {
            for (int count : batch.getUpdateCounts()) {
                if (count == Statement.EXECUTE_FAILED) throw new SQLException(batch.getMappedStatement().getId());
                received++;
            }
        }
        if (received != expected) throw new SQLException("Incomplete batch", "HY000");
    }

    private record Borrowed(Connection connection) implements Transaction {
        @Override public Connection getConnection() { return connection; }
        @Override public void commit() {}
        @Override public void rollback() {}
        @Override public void close() {}
        @Override public Integer getTimeout() { return null; }
    }
}
