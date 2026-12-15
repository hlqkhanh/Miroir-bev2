package com.miroir.infrastructure.catalog.cache;

import com.miroir.application.catalog.CatalogReadCache;
import com.miroir.application.catalog.CatalogCacheUnavailable;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.*;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "MIROIR_TEST_REDIS_PORT", matches = "[0-9]+")
class RedisCacheLockIntegrationTest {
    private static final CatalogReadCache.Codec<String> TEXT = RedisCatalogReadCacheTest.TEXT;
    private LettuceConnectionFactory firstFactory;
    private LettuceConnectionFactory secondFactory;
    private StringRedisTemplate redis;
    private StringRedisTemplate otherRedis;
    private String namespace;
    private final java.util.List<RedisCatalogReadCache> caches = new java.util.ArrayList<>();
    private RedissonClient firstLocks;
    private RedissonClient secondLocks;
    private final SimpleMeterRegistry firstMetrics = new SimpleMeterRegistry();
    private final SimpleMeterRegistry secondMetrics = new SimpleMeterRegistry();

    @BeforeEach
    void connect() {
        firstLocks = locks();
        secondLocks = locks();
        firstFactory = factory();
        secondFactory = factory();
        redis = new StringRedisTemplate(firstFactory);
        otherRedis = new StringRedisTemplate(secondFactory);
        namespace = "miroir:lock-test:" + UUID.randomUUID();
    }

    static RedissonClient locks() {
        var config = new Config();
        config.setThreads(2);
        config.setNettyThreads(2);
        config.useSingleServer()
                .setAddress("redis://127.0.0.1:" + System.getenv("MIROIR_TEST_REDIS_PORT"))
                .setConnectionMinimumIdleSize(1).setConnectionPoolSize(8)
                .setSubscriptionConnectionMinimumIdleSize(1).setSubscriptionConnectionPoolSize(4)
                .setConnectTimeout(250).setTimeout(250).setRetryAttempts(0);
        return Redisson.create(config);
    }

    private LettuceConnectionFactory factory() {
        var factory = new LettuceConnectionFactory("127.0.0.1",
                Integer.parseInt(System.getenv("MIROIR_TEST_REDIS_PORT")));
        factory.afterPropertiesSet();
        factory.start();
        return factory;
    }

    private RedisCatalogReadCache cache(StringRedisTemplate client, SimpleMeterRegistry metrics, long leaseMs, long waitMs) {
        var cache = new RedisCatalogReadCache(client, client == redis ? firstLocks : secondLocks, metrics, Duration.ofSeconds(30), namespace,
                new HotProductAdmission(3, Duration.ofSeconds(60), 100), 65536,
                Duration.ofMillis(leaseMs), Duration.ofMillis(waitMs));
        caches.add(cache);
        return cache;
    }

    @AfterEach
    void disconnect() {
        caches.forEach(RedisCatalogReadCache::close);
        try (var keys = redis.scan(ScanOptions.scanOptions().match(namespace + ":*").count(100).build())) {
            while (keys.hasNext()) redis.delete(keys.next());
        } finally {
            firstLocks.shutdown();
            secondLocks.shutdown();
            firstFactory.destroy();
            secondFactory.destroy();
        }
    }

    @Test
    void twoIndependentRedisClientsShareOneLoaderAndDifferentKeysStayIndependent() throws Exception {
        var one = cache(redis, firstMetrics, 5000, 3000);
        var two = cache(otherRedis, secondMetrics, 5000, 3000);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var loads = new AtomicInteger();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var owner = pool.submit(() -> one.get("A", TEXT, () -> {
                loads.incrementAndGet(); entered.countDown(); await(release); return "payload";
            }));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            var follower = pool.submit(() -> two.get("A", TEXT, () -> {
                loads.incrementAndGet(); return "duplicate";
            }));
            until(() -> counter(secondMetrics, "attempt") > 0);
            assertEquals("independent", pool.submit(() -> two.get("B", TEXT, () -> "independent"))
                    .get(1, TimeUnit.SECONDS));
            release.countDown();
            assertEquals("payload", owner.get(2, TimeUnit.SECONDS));
            assertEquals("payload", follower.get(2, TimeUnit.SECONDS));
            assertEquals(1, loads.get());
            assertEquals(1, counter(secondMetrics, "reused"));
        } finally { release.countDown(); }
    }

    @Test
    void expiredOwnerCannotPublishOrDeleteNewOwnersLease() throws Exception {
        var one = cache(redis, firstMetrics, 150, 2000);
        var two = cache(otherRedis, secondMetrics, 5000, 2000);
        var entered = new CountDownLatch(1);
        var newEntered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var newRelease = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var old = pool.submit(() -> one.get("A", TEXT, () -> {
                entered.countDown(); await(release); return "old";
            }));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            String key = onlyLock();
            assertTrue(redis.getExpire(key, TimeUnit.MILLISECONDS) > 0);
            Thread.sleep(250);
            var current = pool.submit(() -> two.get("A", TEXT, () -> {
                newEntered.countDown(); await(newRelease); return "new";
            }));
            assertTrue(newEntered.await(2, TimeUnit.SECONDS));
            var token = redis.opsForHash().entries(key);
            assertFalse(token.isEmpty());
            release.countDown();
            assertEquals("old", old.get(2, TimeUnit.SECONDS));
            assertEquals(token, redis.opsForHash().entries(key), "Old unlock must not delete the new lease");
            assertEquals(1, counter(firstMetrics, "lost"));
            newRelease.countDown();
            assertEquals("new", current.get(2, TimeUnit.SECONDS));
            assertEquals("new", one.get("A", TEXT, () -> { throw new AssertionError("Old owner poisoned cache"); }));
            assertFalse(Boolean.TRUE.equals(redis.hasKey(key)));
        } finally { release.countDown(); newRelease.countDown(); }
    }

    @Test
    void boundedWaitReturnsUnavailableWithoutLoadingOrWritingAnotherOwnersCache() throws Exception {
        var one = cache(redis, firstMetrics, 5000, 2000);
        var two = cache(otherRedis, secondMetrics, 5000, 50);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var owner = pool.submit(() -> one.get("A", TEXT, () -> {
                entered.countDown(); await(release); return "owner";
            }));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            long start = System.nanoTime();
            assertThrows(CatalogCacheUnavailable.class, () -> two.get("A", TEXT,
                    () -> { throw new AssertionError("Timed-out request must not read DB"); }));
            assertTrue(Duration.ofNanos(System.nanoTime() - start).toMillis() < 1500);
            assertEquals(1, counter(secondMetrics, "timeout"));
            try (var keys = redis.scan(ScanOptions.scanOptions().match(namespace + ":v4:data:*").build())) {
                assertFalse(keys.hasNext(), "A non-owner must not publish its fallback result");
            }
            release.countDown();
            assertEquals("owner", owner.get(2, TimeUnit.SECONDS));
            assertEquals("owner", two.get("A", TEXT, () -> { throw new AssertionError(); }));
        } finally { release.countDown(); }
    }

    @Test
    void loaderFailureReleasesLeaseAndDoesNotPoisonRetry() {
        var one = cache(redis, firstMetrics, 5000, 2000);
        var two = cache(otherRedis, secondMetrics, 5000, 2000);
        var failure = new IllegalArgumentException("not found");
        assertSame(failure, assertThrows(IllegalArgumentException.class,
                () -> one.get("A", TEXT, () -> { throw failure; })));
        try (var keys = redis.scan(ScanOptions.scanOptions().match(namespace + ":v4:lock:*").build())) {
            assertFalse(keys.hasNext());
        }
        assertEquals("retry", two.get("A", TEXT, () -> "retry"));
    }

    @Test
    void generationChangeRejectsOldPublishEvenWhileItsLeaseStillExists() throws Exception {
        var one = cache(redis, firstMetrics, 5000, 2000);
        var two = cache(otherRedis, secondMetrics, 5000, 2000);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var old = pool.submit(() -> one.get("A", TEXT, () -> {
                entered.countDown(); await(release); return "old";
            }));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            two.invalidate();
            assertEquals("fresh", two.get("A", TEXT, () -> "fresh"));
            release.countDown();
            assertEquals("old", old.get(2, TimeUnit.SECONDS));
            assertEquals(1, counter(firstMetrics, "lost"));
            assertEquals("fresh", one.get("A", TEXT, () -> { throw new AssertionError(); }));
        } finally { release.countDown(); }
    }

    @Test
    void orphanedLeaseExpiresAndANewLoaderCanProceed() throws Exception {
        var cache = cache(redis, firstMetrics, 5000, 2000);
        cache.get("bootstrap", TEXT, () -> "ok");
        String revision = redis.opsForValue().get(namespace + ":v4:generation");
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest("orphan".getBytes(StandardCharsets.UTF_8)));
        String key = namespace + ":v4:lock:" + revision + ":" + hash;
        redis.opsForHash().put(key, "dead-process:123", "1");
        redis.expire(key, Duration.ofMillis(250));
        assertEquals("recovered", cache.get("orphan", TEXT, () -> "recovered"));
        assertTrue(counter(firstMetrics, "attempt") > 0);
        assertFalse(Boolean.TRUE.equals(redis.hasKey(key)));
    }

    @Test
    void sameJvmMissesAllAttemptRedissonWithoutSingleFlight() throws Exception {
        var one = cache(redis, firstMetrics, 5000, 3000);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var calls = new AtomicInteger();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var owner = pool.submit(() -> one.get("shared", TEXT, () -> {
                calls.incrementAndGet(); entered.countDown(); await(release); return "value";
            }));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            var followers = new java.util.ArrayList<Future<String>>();
            for (int i = 0; i < 19; i++) {
                followers.add(pool.submit(() -> one.get("shared", TEXT, () -> {
                    calls.incrementAndGet(); return "duplicate";
                })));
            }
            until(() -> counter(firstMetrics, "attempt") == 20);
            release.countDown();
            assertEquals("value", owner.get(3, TimeUnit.SECONDS));
            for (var follower : followers) assertEquals("value", follower.get(3, TimeUnit.SECONDS));
            assertEquals(1, calls.get());
            assertNull(firstMetrics.find("miroir.catalog.cache.requests").tag("result", "coalesced").counter());
        } finally { release.countDown(); }
    }

    @Test
    void failedOwnerDoesNotShareItsFailureWithOtherRequests() throws Exception {
        var one = cache(redis, firstMetrics, 5000, 3000);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var owner = pool.submit(() -> one.get("failure", TEXT, () -> {
                entered.countDown(); await(release); throw new IllegalArgumentException("first failed");
            }));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            var follower = pool.submit(() -> one.get("failure", TEXT, () -> "recovered"));
            until(() -> counter(firstMetrics, "attempt") == 2);
            release.countDown();
            assertInstanceOf(IllegalArgumentException.class, assertThrows(ExecutionException.class,
                    () -> owner.get(2, TimeUnit.SECONDS)).getCause());
            assertEquals("recovered", follower.get(2, TimeUnit.SECONDS));
        } finally { release.countDown(); }
    }

    private RedisCatalogReadCache swr(StringRedisTemplate client, SimpleMeterRegistry metrics, long waitMs) {
        var cache = new RedisCatalogReadCache(
                client, client == redis ? firstLocks : secondLocks, metrics,
                Duration.ofSeconds(30), namespace,
                new HotProductAdmission(3, Duration.ofSeconds(60), 100), 65536,
                Duration.ofSeconds(5), Duration.ofMillis(waitMs), Duration.ofSeconds(60), 2, 8);
        caches.add(cache);
        return cache;
    }

    private String onlyData() {
        try (var keys = redis.scan(ScanOptions.scanOptions().match(namespace + ":v4:data:*").build())) {
            assertTrue(keys.hasNext());
            String key = keys.next();
            assertFalse(keys.hasNext());
            return key;
        }
    }

    private void softExpire(String key) {
        String value = redis.opsForValue().get(key);
        long ttl = redis.getExpire(key, TimeUnit.MILLISECONDS);
        assertTrue(ttl > 0);
        redis.opsForValue().set(key, "0" + value.substring(value.indexOf('\n')), Duration.ofMillis(ttl));
    }

    private double refreshes(SimpleMeterRegistry metrics, String result) {
        var count = metrics.find("miroir.catalog.cache.refresh").tag("result", result).counter();
        return count == null ? 0 : count.count();
    }

    @Test
    void fortyStaleReadersReturnImmediatelyWhileOnlyOneDistributedRefreshLoads() throws Exception {
        var one = swr(redis, firstMetrics, 2000);
        var two = swr(otherRedis, secondMetrics, 2000);
        assertEquals("old", one.get("stale", TEXT, () -> "old"));
        String key = onlyData();
        softExpire(key);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var loads = new AtomicInteger();
        java.util.function.Supplier<String> refresh = () -> {
            loads.incrementAndGet(); entered.countDown(); await(release); return "new";
        };
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var readers = new java.util.ArrayList<Future<String>>();
            for (int i = 0; i < 40; i++) {
                var cache = i % 2 == 0 ? one : two;
                readers.add(pool.submit(() -> cache.get("stale", TEXT, refresh)));
            }
            for (var reader : readers) assertEquals("old", reader.get(1, TimeUnit.SECONDS));
            assertTrue(entered.await(1, TimeUnit.SECONDS));
            assertEquals(1, loads.get(), "No other reader/instance may load while the lease is held");
            release.countDown();
            until(() -> refreshes(firstMetrics, "completed") + refreshes(secondMetrics, "completed") > 0);
            assertEquals("new", one.get("stale", TEXT, () -> { throw new AssertionError(); }));
            assertEquals("new", two.get("stale", TEXT, () -> { throw new AssertionError(); }));
            assertEquals(1, loads.get());
        } finally { release.countDown(); }
    }

    @Test
    void fortyColdWaitersTimeoutWithoutAnyFallbackLoader() throws Exception {
        var one = swr(redis, firstMetrics, 2000);
        var two = swr(otherRedis, secondMetrics, 50);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var fallbacks = new AtomicInteger();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var owner = pool.submit(() -> one.get("cold", TEXT, () -> {
                entered.countDown(); await(release); return "owner";
            }));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            var readers = new java.util.ArrayList<Future<?>>();
            for (int i = 0; i < 40; i++) readers.add(pool.submit(() ->
                    assertThrows(CatalogCacheUnavailable.class, () -> two.get("cold", TEXT, () -> {
                        fallbacks.incrementAndGet(); return "forbidden";
                    }))));
            for (var reader : readers) reader.get(2, TimeUnit.SECONDS);
            assertEquals(0, fallbacks.get());
            assertEquals(40, counter(secondMetrics, "timeout"));
            release.countDown();
            assertEquals("owner", owner.get(2, TimeUnit.SECONDS));
        } finally { release.countDown(); }
    }

    @Test
    void invalidationRejectsStalePayloadAndInFlightBackgroundPublish() throws Exception {
        var one = swr(redis, firstMetrics, 2000);
        var two = swr(otherRedis, secondMetrics, 2000);
        one.get("stale", TEXT, () -> "old");
        softExpire(onlyData());
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try {
            assertEquals("old", one.get("stale", TEXT, () -> {
                entered.countDown(); await(release); return "obsolete-refresh";
            }));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            two.invalidate();
            assertEquals("new-generation", two.get("stale", TEXT, () -> "new-generation"));
            release.countDown();
            until(() -> refreshes(firstMetrics, "completed") > 0);
            assertEquals(1, counter(firstMetrics, "lost"));
            assertEquals("new-generation", one.get("stale", TEXT, () -> { throw new AssertionError(); }));
        } finally { release.countDown(); }
    }

    @Test
    void refreshFailureKeepsLastGoodValueWithoutExtendingItsHardExpiry() throws Exception {
        var one = swr(redis, firstMetrics, 2000);
        one.get("stale", TEXT, () -> "old");
        String key = onlyData();
        softExpire(key);
        long before = redis.getExpire(key, TimeUnit.MILLISECONDS);
        assertEquals("old", one.get("stale", TEXT, () -> { throw new IllegalStateException("DB down"); }));
        until(() -> refreshes(firstMetrics, "failed") == 1);
        assertEquals("0\nold", redis.opsForValue().get(key));
        assertTrue(redis.getExpire(key, TimeUnit.MILLISECONDS) <= before);
    }

    @Test
    void hardExpiredValueIsNotServedWhenAnotherOwnerBlocksColdLoad() throws Exception {
        var one = swr(redis, firstMetrics, 50);
        one.get("expired", TEXT, () -> "old");
        String key = onlyData();
        redis.expire(key, Duration.ofMillis(1));
        Thread.sleep(20);
        var lock = secondLocks.getLock(key.replace(":data:", ":lock:"));
        assertTrue(lock.tryLock(0, 5000, TimeUnit.MILLISECONDS));
        try {
            assertThrows(CatalogCacheUnavailable.class, () -> one.get("expired", TEXT,
                    () -> { throw new AssertionError("Cold timeout must not load"); }));
        } finally { lock.unlock(); }
    }

    @Test
    void payloadContainsRedisSoftExpiryAndHardTtlRetainsTheStaleWindow() {
        var one = swr(redis, firstMetrics, 2000);
        one.get("framed", TEXT, () -> "payload\nwith-newline");
        String key = onlyData();
        assertTrue(redis.getExpire(key, TimeUnit.MILLISECONDS) > 89_000);
        String raw = redis.opsForValue().get(key);
        assertTrue(raw.substring(raw.indexOf('\n') + 1).equals("payload\nwith-newline"));
        assertEquals("payload\nwith-newline", one.get("framed", TEXT, () -> { throw new AssertionError(); }));
    }

    private String onlyLock() {
        try (var keys = redis.scan(ScanOptions.scanOptions().match(namespace + ":v4:lock:*").build())) {
            assertTrue(keys.hasNext());
            return keys.next();
        }
    }

    private double counter(SimpleMeterRegistry metrics, String result) {
        var counter = metrics.find("miroir.catalog.cache.lock.requests").tag("result", result).counter();
        return counter == null ? 0 : counter.count();
    }

    private void until(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) fail("Other instance did not enter distributed wait");
            Thread.sleep(5);
        }
    }

    private static void await(CountDownLatch release) {
        try { if (!release.await(5, TimeUnit.SECONDS)) throw new AssertionError("Loader latch timed out"); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new RuntimeException(interrupted); }
    }
}
