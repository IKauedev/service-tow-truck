package com.queuesystem;

import com.queuesystem.service.Bootstrap;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * Base class for tests that need Redis. Expects a Redis server at
 * {@code REDIS_HOST:REDIS_PORT} (default localhost:6379) and uses database 15, which is
 * wiped before each test and then gets the default location "centro" (queues P, N, R)
 * and the admin user. Start one with {@code docker compose up -d redis}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
    "spring.data.redis.database=15",
    "queue-system.bootstrap.admin.password=" + RedisIntegrationTest.ADMIN_PASSWORD
})
@Import(RedisIntegrationTest.TestClockConfig.class)
public abstract class RedisIntegrationTest {

    public static final Instant START = Instant.parse("2026-11-24T13:00:00Z");
    public static final String ADMIN_PASSWORD = "admin-secret-123";
    public static final String LOC = "centro";

    @Autowired
    protected StringRedisTemplate redis;

    @Autowired
    protected MutableClock clock;

    @Autowired
    private Bootstrap bootstrap;

    @BeforeEach
    void cleanRedis() {
        redis.execute((RedisCallback<Void>) (RedisConnection connection) -> {
            connection.serverCommands().flushDb();
            return null;
        });
        clock.set(START);
        bootstrap.ensureDefaults();
    }

    @TestConfiguration
    static class TestClockConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(START);
        }
    }
}
