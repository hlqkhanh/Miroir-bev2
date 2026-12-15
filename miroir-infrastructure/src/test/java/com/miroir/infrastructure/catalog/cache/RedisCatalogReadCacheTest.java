package com.miroir.infrastructure.catalog.cache;

import com.miroir.application.catalog.CatalogReadCache;
import com.miroir.application.catalog.CatalogCacheUnavailable;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class RedisCatalogReadCacheTest {
    static final CatalogReadCache.Codec<String> TEXT = new CatalogReadCache.Codec<>() {
        public String encode(String value) { return value; }
        public String decode(String value) { return value; }
    };

    static final class MemoryRedis extends StringRedisTemplate {
        final ConcurrentHashMap<String, String> values = new ConcurrentHashMap<>();
        final ConcurrentHashMap<String, Long> hardExpiry = new ConcurrentHashMap<>();
        volatile boolean available = true;
        volatile Duration lastTtl;

        final String clientId = java.util.UUID.randomUUID().toString();
        final ConcurrentHashMap<String, java.util.concurrent.locks.ReentrantLock> mutexes = new ConcurrentHashMap<>();
        final RedissonClient locks = (RedissonClient) Proxy.newProxyInstance(
                RedissonClient.class.getClassLoader(), new Class<?>[]{RedissonClient.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getId" -> clientId;
                    case "getLock" -> lock((String) args[0]);
                    default -> throw new AssertionError(method.getName());
                });

        private RLock lock(String key) {
            var mutex = mutexes.computeIfAbsent(key, ignored -> new java.util.concurrent.locks.ReentrantLock());
            return (RLock) Proxy.newProxyInstance(RLock.class.getClassLoader(), new Class<?>[]{RLock.class},
                    (proxy, method, args) -> {
                        if (!available) throw new IllegalStateException("Injected Redis outage");
                        String owner = clientId + ":" + Thread.currentThread().threadId();
                        return switch (method.getName()) {
                            case "tryLock" -> {
                                boolean acquired = mutex.tryLock((long) args[0], (TimeUnit) args[2]);
                                if (acquired) values.put(key, owner);
                                yield acquired;
                            }
                            case "unlock" -> {
                                values.remove(key, owner);
                                mutex.unlock();
                                yield null;
                            }
                            default -> throw new AssertionError(method.getName());
                        };
                    });
        }

        @Override
        @SuppressWarnings("unchecked")
        public synchronized <T> T execute(RedisScript<T> script, List<String> keys, Object... args) {
            if (!available) throw new IllegalStateException("Injected Redis outage");
            if (keys.size() == 2) {
                if (!java.util.Objects.equals(values.get(keys.get(0)), args[0])) return null;
                String value = values.get(keys.get(1));
                if (value == null || hardExpiry.getOrDefault(keys.get(1), Long.MAX_VALUE) <= System.currentTimeMillis()) {
                    return null;
                }
                int split = value.indexOf('\n');
                if (split < 0) return (T) "C";
                long freshUntil = Long.parseLong(value.substring(0, split));
                return (T) ((System.currentTimeMillis() < freshUntil ? "F" : "S") + value.substring(split + 1));
            }
            long result = 0;
            if (java.util.Objects.equals(values.get(keys.get(0)), args[0])
                    && java.util.Objects.equals(values.get(keys.get(1)), args[1])) {
                long softMs = Long.parseLong((String) args[3]);
                long hardMs = Long.parseLong((String) args[4]);
                values.put(keys.get(2), (System.currentTimeMillis() + softMs) + "\n" + args[2]);
                hardExpiry.put(keys.get(2), System.currentTimeMillis() + hardMs);
                lastTtl = Duration.ofMillis(hardMs);
                result = 1;
            }
            return (T) Long.valueOf(result);
        }

        @Override
        @SuppressWarnings("unchecked")
        public ValueOperations<String, String> opsForValue() {
            return (ValueOperations<String, String>) Proxy.newProxyInstance(
                    ValueOperations.class.getClassLoader(), new Class<?>[]{ValueOperations.class},
                    (proxy, method, args) -> {
                        if (!available) throw new IllegalStateException("Injected Redis outage");
                        return switch (method.getName()) {
                            case "get" -> values.get(args[0]);
                            case "setIfAbsent" -> values.putIfAbsent((String) args[0], (String) args[1]) == null;
                            case "set" -> {
                                values.put((String) args[0], (String) args[1]);
                                if (args.length > 2) lastTtl = (Duration) args[2];
                                yield null;
                            }
                            default -> throw new AssertionError(method.getName());
                        };
                    });
        }
    }

    @Test
    void hitUsesRedisAndEveryEntryHasBoundedTtl() {
        var redis = new MemoryRedis();
        var cache = new RedisCatalogReadCache(redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "test");
        var calls = new AtomicInteger();
        assertEquals("result", cache.get("key", TEXT, () -> { calls.incrementAndGet(); return "result"; }));
        assertEquals("result", cache.get("key", TEXT, () -> { throw new AssertionError("DB read on hit"); }));
        assertEquals(1, calls.get());
        assertTrue(redis.lastTtl.compareTo(Duration.ofSeconds(90)) >= 0);
        assertTrue(redis.lastTtl.compareTo(Duration.ofSeconds(93)) < 0);
    }

    @Test
    void eachConcurrentMissAttemptsALockAndDifferentKeysDoNotBlock() throws Exception {
        var metrics = new SimpleMeterRegistry();
        var redis = new MemoryRedis();
        var cache = new RedisCatalogReadCache(redis, redis.locks, metrics, Duration.ofSeconds(30), "test");
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var calls = new AtomicInteger();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> cache.get("one", TEXT, () -> {
                calls.incrementAndGet(); entered.countDown(); waitFor(release); return "one";
            }));
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            var followers = new ArrayList<Future<String>>();
            for (int i = 0; i < 49; i++) followers.add(executor.submit(() ->
                    cache.get("one", TEXT, () -> { throw new AssertionError("Duplicate DB load"); })));
            assertEquals("two", executor.submit(() -> cache.get("two", TEXT, () -> "two"))
                    .get(2, TimeUnit.SECONDS));
            long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
            while (metrics.find("miroir.catalog.cache.lock.requests").tag("result", "attempt").counter() == null
                    || metrics.find("miroir.catalog.cache.lock.requests").tag("result", "attempt").counter().count() < 51) {
                if (System.nanoTime() > deadline) fail("Every request must attempt the distributed lock");
                Thread.sleep(5);
            }
            release.countDown();
            assertEquals("one", first.get(2, TimeUnit.SECONDS));
            for (var follower : followers) assertEquals("one", follower.get(2, TimeUnit.SECONDS));
            assertEquals(1, calls.get());
        } finally { release.countDown(); }
    }

    @Test
    void writeDuringLoadCannotPopulateTheNewGenerationWithOldData() throws Exception {
        var redis = new MemoryRedis();
        var cache = new RedisCatalogReadCache(redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "test");
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var old = executor.submit(() -> cache.get("key", TEXT, () -> {
                entered.countDown(); waitFor(release); return "old";
            }));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            cache.invalidate();
            assertEquals("new", cache.get("key", TEXT, () -> "new"));
            release.countDown();
            assertEquals("old", old.get(2, TimeUnit.SECONDS));
            assertEquals("new", cache.get("key", TEXT, () -> { throw new AssertionError(); }));
        } finally { release.countDown(); }
    }

    @Test
    void outageReturnsUnavailableWithoutDbLoadAndInvalidationWorksAfterRecovery() throws Exception {
        var redis = new MemoryRedis();
        var cache = new RedisCatalogReadCache(redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "test");
        assertEquals("old", cache.get("key", TEXT, () -> "old"));
        redis.available = false;
        cache.invalidate();
        assertThrows(CatalogCacheUnavailable.class,
                () -> cache.get("key", TEXT, () -> { throw new AssertionError("DB fallback during outage"); }));
        redis.available = true;
        Thread.sleep(1100);
        assertEquals("new", cache.get("key", TEXT, () -> "new"));
        assertEquals("new", cache.get("key", TEXT, () -> { throw new AssertionError(); }));
    }

    @Test
    void failedLoadDoesNotPoisonFutureRequests() {
        var redis = new MemoryRedis();
        var cache = new RedisCatalogReadCache(redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "test");
        var failure = new IllegalArgumentException("not found");
        assertSame(failure, assertThrows(IllegalArgumentException.class,
                () -> cache.get("key", TEXT, () -> { throw failure; })));
        assertEquals("retry", cache.get("key", TEXT, () -> "retry"));
    }

    @Test
    void processesShareEntriesAndInvalidation() {
        var redis = new MemoryRedis();
        var first = new RedisCatalogReadCache(redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "same");
        first.get("key", TEXT, () -> "old");
        var restarted = new RedisCatalogReadCache(redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "same");
        assertEquals("old", restarted.get("key", TEXT, () -> { throw new AssertionError("Shared hit expected"); }));
        first.invalidate();
        assertEquals("new", restarted.get("key", TEXT, () -> "new"));
    }

    @Test
    void unlockFailureDoesNotReplaceTheOriginalLoaderFailure() {
        var redis = new MemoryRedis();
        var metrics = new SimpleMeterRegistry();
        var cache = new RedisCatalogReadCache(redis, redis.locks, metrics, Duration.ofSeconds(30), "release-failure");
        var failure = new IllegalArgumentException("Business error must survive Redis outage");
        assertSame(failure, assertThrows(IllegalArgumentException.class, () -> cache.get("key", TEXT, () -> {
            redis.available = false;
            throw failure;
        })));
        assertEquals(1, metrics.get("miroir.catalog.cache.lock.requests").tag("result", "release_error")
                .counter().count());
    }

    @Test
    void fullRefreshQueueStillReturnsStaleAndQueuedOldGenerationDoesNotLoad() throws Exception {
        var redis = new MemoryRedis();
        var metrics = new SimpleMeterRegistry();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var queuedLoads = new AtomicInteger();
        try (var cache = new RedisCatalogReadCache(
                redis, redis.locks, metrics, Duration.ofSeconds(30), "bounded-refresh",
                new HotProductAdmission(3, Duration.ofSeconds(60), 100), 65536,
                Duration.ofSeconds(10), Duration.ofSeconds(2), Duration.ofSeconds(60), 1, 1)) {
            for (String key : List.of("A", "B", "C")) {
                cache.get(key, TEXT, () -> "old-" + key);
            }
            redis.values.replaceAll((key, value) -> key.contains(":data:")
                    ? "0" + value.substring(value.indexOf('\n')) : value);

            assertEquals("old-A", cache.get("A", TEXT, () -> {
                entered.countDown();
                waitFor(release);
                return "refreshed-A";
            }));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            assertEquals("old-B", cache.get("B", TEXT, () -> {
                queuedLoads.incrementAndGet();
                return "refreshed-B";
            }));
            assertEquals("old-C", cache.get("C", TEXT, () -> {
                throw new AssertionError("Rejected refresh must not run");
            }));
            assertEquals(1, metrics.get("miroir.catalog.cache.refresh")
                    .tag("result", "rejected").counter().count());
            cache.invalidate();
            release.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (metrics.find("miroir.catalog.cache.refresh")
                    .tag("result", "generation_changed").counter() == null) {
                if (System.nanoTime() > deadline) fail("Queued refresh did not observe invalidation");
                Thread.sleep(5);
            }
            assertEquals(0, queuedLoads.get());
            assertEquals(1, metrics.get("miroir.catalog.cache.lock.requests")
                    .tag("result", "lost").counter().count());
        } finally {
            release.countDown();
        }
    }

    private static void waitFor(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) throw new AssertionError("Latch timeout");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); throw new AssertionError(e);
        }
    }
}
