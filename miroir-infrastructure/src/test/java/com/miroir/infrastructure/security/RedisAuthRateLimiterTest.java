package com.miroir.infrastructure.security;

import com.miroir.application.shared.AuthRateLimiter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "MIROIR_TEST_AUTH_REDIS_PORT", matches = "[0-9]+")
class RedisAuthRateLimiterTest {
    private LettuceConnectionFactory first, second;
    private StringRedisTemplate redis, other;
    private String prefix;

    @BeforeEach
    void connect() {
        first = connection(); second = connection();
        redis = new StringRedisTemplate(first); other = new StringRedisTemplate(second);
        prefix = "miroir:auth-test:" + UUID.randomUUID();
    }

    private LettuceConnectionFactory connection() {
        var factory = new LettuceConnectionFactory("127.0.0.1", Integer.parseInt(System.getenv("MIROIR_TEST_AUTH_REDIS_PORT")));
        factory.afterPropertiesSet(); return factory;
    }

    @AfterEach
    void close() {
        try (var cursor = redis.scan(ScanOptions.scanOptions().match(prefix + "*").count(100).build())) {
            cursor.forEachRemaining(redis::delete);
        } finally { first.destroy(); second.destroy(); }
    }

    private RedisAuthRateLimiter limiter(StringRedisTemplate template, int global, int subject, Duration period) {
        var policy = new RedisAuthRateLimiter.Policy(global, period, subject, period);
        return new RedisAuthRateLimiter(template, prefix, "test-key-secret", Map.of(
                AuthRateLimiter.Action.LOGIN, RedisAuthRateLimiter.Policy.subjectOnly(subject, period), AuthRateLimiter.Action.RESET_REQUEST, policy,
                AuthRateLimiter.Action.RESET_CODE, policy), new SimpleMeterRegistry());
    }

    @Test
    void independentClientsShareSubjectQuotaAndKeysExpireWithoutEmailExposure() {
        var a = limiter(redis, 100, 2, Duration.ofSeconds(60));
        var b = limiter(other, 100, 2, Duration.ofSeconds(60));
        assertTrue(a.acquire(AuthRateLimiter.Action.LOGIN, "person@example.com").allowed());
        assertTrue(b.acquire(AuthRateLimiter.Action.LOGIN, "person@example.com").allowed());
        var denied = a.acquire(AuthRateLimiter.Action.LOGIN, "person@example.com");
        assertFalse(denied.allowed()); assertTrue(denied.retryAfterSeconds() > 0);
        try (var keys = redis.scan(ScanOptions.scanOptions().match(prefix + "*").build())) {
            keys.forEachRemaining(key -> {
                assertFalse(key.contains("person")); assertFalse(key.contains("@"));
                assertTrue(redis.getExpire(key, TimeUnit.MILLISECONDS) > 0);
            });
        }
    }

    @Test
    void concurrentDistinctSubjectsCannotExceedGlobalCapacityOrCreateRejectedSubjectKeys() throws Exception {
        var a = limiter(redis, 7, 100, Duration.ofMinutes(10));
        var b = limiter(other, 7, 100, Duration.ofMinutes(10));
        try (var executor = Executors.newFixedThreadPool(16)) {
            var start = new CountDownLatch(1);
            var futures = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 80; i++) {
                final int number = i;
                futures.add(executor.submit(() -> {
                    start.await(); return (number % 2 == 0 ? a : b)
                            .acquire(AuthRateLimiter.Action.RESET_REQUEST, "person-" + number).allowed();
                }));
            }
            start.countDown(); int allowed = 0;
            for (var future : futures) if (future.get(10, TimeUnit.SECONDS)) allowed++;
            assertEquals(7, allowed);
        }
        int count = 0;
        try (var keys = redis.scan(ScanOptions.scanOptions().match(prefix + "*").build())) {
            while (keys.hasNext()) { keys.next(); count++; }
        }
        assertEquals(8, count); // One global bucket and seven admitted subjects.
    }

    @Test
    void rejectedSubjectDoesNotSpendGlobalTokenAndOtherFlowsRemainIndependent() {
        var limit = limiter(redis, 2, 1, Duration.ofMinutes(10));
        assertTrue(limit.acquire(AuthRateLimiter.Action.RESET_REQUEST, "a").allowed());
        assertFalse(limit.acquire(AuthRateLimiter.Action.RESET_REQUEST, "a").allowed());
        assertTrue(limit.acquire(AuthRateLimiter.Action.RESET_REQUEST, "b").allowed());
        assertFalse(limit.acquire(AuthRateLimiter.Action.RESET_REQUEST, "c").allowed());
        assertTrue(limit.acquire(AuthRateLimiter.Action.LOGIN, "a").allowed());
        assertTrue(limit.acquire(AuthRateLimiter.Action.RESET_CODE, "a").allowed());
    }

    @Test
    void redisTimeRefillsTokensAndExpiredBucketsRecover() throws Exception {
        var limit = limiter(redis, 100, 1, Duration.ofMillis(120));
        assertTrue(limit.acquire(AuthRateLimiter.Action.LOGIN, "a").allowed());
        assertFalse(limit.acquire(AuthRateLimiter.Action.LOGIN, "a").allowed());
        Thread.sleep(170);
        assertTrue(limit.acquire(AuthRateLimiter.Action.LOGIN, "a").allowed());
    }

    @Test
    void loginHasNoGlobalQuotaAndIgnoresLegacyGlobalKeysAcrossClients() {
        redis.opsForValue().set(prefix + ":{login}:global", "wrong-type", Duration.ofSeconds(60));
        var a = limiter(redis, 1, 2, Duration.ofMinutes(10));
        var b = limiter(other, 1, 2, Duration.ofMinutes(10));
        for (int i = 0; i < 100; i++) {
            assertTrue((i % 2 == 0 ? a : b)
                    .acquire(AuthRateLimiter.Action.LOGIN, "unique-" + i).allowed());
        }
        assertTrue(a.acquire(AuthRateLimiter.Action.LOGIN, "same").allowed());
        assertTrue(b.acquire(AuthRateLimiter.Action.LOGIN, "same").allowed());
        assertFalse(a.acquire(AuthRateLimiter.Action.LOGIN, "same").allowed());
        assertEquals("wrong-type", redis.opsForValue().get(prefix + ":{login}:global"));
        redis.delete(prefix + ":{login}:global");
        assertTrue(a.acquire(AuthRateLimiter.Action.LOGIN, "another").allowed());
        assertFalse(redis.hasKey(prefix + ":{login}:global"));
    }

    @Test
    void redisErrorsFailClosedInsteadOfPermittingBusinessWork() {
        redis.opsForValue().set(prefix + ":{reset_request}:global", "wrong-type", Duration.ofSeconds(60));
        assertThrows(AuthRateLimiter.Unavailable.class, () -> limiter(redis, 10, 10, Duration.ofSeconds(60))
                .acquire(AuthRateLimiter.Action.RESET_REQUEST, "a"));
    }
}
