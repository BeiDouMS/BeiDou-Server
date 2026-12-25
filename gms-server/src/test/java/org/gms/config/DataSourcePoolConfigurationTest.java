package org.gms.config;

import com.alibaba.druid.mock.MockDriver;
import com.alibaba.druid.pool.DruidDataSource;
import com.alibaba.druid.pool.GetConnectionTimeoutException;
import com.mybatisflex.core.datasource.FlexDataSource;
import com.mybatisflex.spring.boot.MultiDataSourceAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.Connection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(30)
class DataSourcePoolConfigurationTest {
    private static final String PREFIX = "mybatis-flex.datasource.mysql.";

    @Test
    void actualFlexAutoConfigurationBindsDruidWithoutOpeningConnections() throws IOException {
        try (var context = isolatedContext(Map.of());
             var pool = pool(context)) {
            assertEquals(MockDriver.class.getName(), pool.getDriverClassName());
            assertEquals("jdbc:mock:pool-test", pool.getUrl());
            assertFalse(pool.isInited());
            assertEquals(0, pool.getConnectCount());
            assertEquals(0, pool.getCreateCount());
            assertEquals(0, pool.getActiveCount());
            assertEquals(0, pool.getPoolingCount());
            assertEquals(2, pool.getInitialSize());
            assertEquals(2, pool.getMinIdle());
            assertEquals(24, pool.getMaxActive());
            assertEquals(3000, pool.getConnectTimeout());
            assertEquals(3000, pool.getMaxWait());
            assertEquals(96, pool.getMaxWaitThreadCount());
            assertEquals("SELECT 1", pool.getValidationQuery());
            assertEquals(2, pool.getValidationQueryTimeout());
            assertFalse(pool.isTestOnBorrow());
            assertFalse(pool.isTestOnReturn());
            assertTrue(pool.isTestWhileIdle());
            assertTrue(pool.isKeepAlive());
            assertEquals(60_000, pool.getTimeBetweenEvictionRunsMillis());
            assertEquals(120_000, pool.getKeepAliveBetweenTimeMillis());
            assertEquals(300_000, pool.getMinEvictableIdleTimeMillis());
            assertEquals(900_000, pool.getMaxEvictableIdleTimeMillis());
            assertFalse(pool.isRemoveAbandoned());
        }
    }

    @Test
    void environmentOverridesEnforceCapacityTimeoutAndReuseWithInMemoryDriver() throws Exception {
        try (var context = isolatedContext(Map.of("BD_DB_MAX_ACTIVE", "2", "BD_DB_MAX_WAIT_MS", "80"));
             var pool = pool(context)) {
            assertEquals(2, pool.getMaxActive());
            assertEquals(80, pool.getMaxWait());
            assertEquals(MockDriver.class.getName(), pool.getDriverClassName());
            assertEquals("jdbc:mock:pool-test", pool.getUrl());
            try (Connection first = pool.getConnection();
                 Connection second = pool.getConnection()) {
                assertFalse(first.isClosed());
                assertFalse(second.isClosed());
                assertEquals(2, pool.getActiveCount());
                assertThrows(GetConnectionTimeoutException.class, () -> {
                    try (Connection ignored = pool.getConnection()) {
                        fail("连接池不应超出容量");
                    }
                });
            }
            assertEquals(0, pool.getActiveCount());
            try (Connection reused = pool.getConnection()) {
                assertFalse(reused.isClosed());
                assertEquals(1, pool.getActiveCount());
                assertEquals(2, pool.getCreateCount());
            }
        }
    }

    private static DruidDataSource pool(AnnotationConfigApplicationContext context) {
        var flex = assertInstanceOf(FlexDataSource.class, context.getBean(DataSource.class));
        assertEquals("mysql", flex.getDefaultDataSourceKey());
        return assertInstanceOf(DruidDataSource.class, flex.getDefaultDataSource());
    }

    private static AnnotationConfigApplicationContext isolatedContext(Map<String, String> overrides) throws IOException {
        // 只加载池参数和类型，不复制真实地址、驱动、账号、密码或其他业务配置。
        var keys = List.of("type", "initial-size", "min-idle", "max-active", "connect-timeout", "max-wait",
                "max-wait-thread-count", "validation-query", "validation-query-timeout", "test-on-borrow",
                "test-on-return", "test-while-idle", "keep-alive", "time-between-eviction-runs-millis",
                "keep-alive-between-time-millis", "min-evictable-idle-time-millis", "max-evictable-idle-time-millis",
                "remove-abandoned");
        var settings = new HashMap<String, Object>();
        var yaml = new YamlPropertySourceLoader().load("pool", new ClassPathResource("application.yml"));
        for (var source : yaml) {
            for (var key : keys) {
                Object value = source.getProperty(PREFIX + key);
                if (value != null) {
                    settings.put(PREFIX + key, value);
                }
            }
        }
        for (var key : keys) {
            assertTrue(settings.containsKey(PREFIX + key), key);
        }
        settings.put(PREFIX + "driver-class-name", MockDriver.class.getName());
        settings.put(PREFIX + "url", "jdbc:mock:pool-test");
        settings.putAll(overrides);
        var context = new AnnotationConfigApplicationContext();
        var sources = context.getEnvironment().getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        sources.addFirst(new MapPropertySource("isolated", settings));
        context.register(MultiDataSourceAutoConfiguration.class);
        context.refresh();
        return context;
    }
}
