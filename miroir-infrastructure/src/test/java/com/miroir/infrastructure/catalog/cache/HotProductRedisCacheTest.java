package com.miroir.infrastructure.catalog.cache;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class HotProductRedisCacheTest {
    private static final com.miroir.application.catalog.CatalogReadCache.Codec<String> TEXT =
            RedisCatalogReadCacheTest.TEXT;

    @Test
    void coldIdsAreNotStoredAndThirdReadPromotesOnlyThatProduct() {
        var redis = new RedisCatalogReadCacheTest.MemoryRedis();
        var cache = new RedisCatalogReadCache(redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "test");
        var loads = new AtomicInteger();
        for (int i = 0; i < 2; i++) cache.getHotProduct("hot", TEXT, () -> "v" + loads.incrementAndGet());
        for (int i = 0; i < 500; i++) cache.getHotProduct("cold-" + i, TEXT, () -> "cold");
        assertEquals(0, redis.values.keySet().stream().filter(k -> k.contains(":data:")).count());
        assertEquals("v3", cache.getHotProduct("hot", TEXT, () -> "v" + loads.incrementAndGet()));
        assertEquals(1, redis.values.keySet().stream().filter(k -> k.contains(":data:")).count());
        assertEquals("v3", cache.getHotProduct("hot", TEXT, () -> { throw new AssertionError("DB on hit"); }));
        cache.invalidate();
        assertEquals("updated", cache.getHotProduct("hot", TEXT, () -> "updated"));
        assertEquals("updated", cache.getHotProduct("hot", TEXT, () -> { throw new AssertionError(); }));
    }

    @Test
    void missingProductsAndOversizedPayloadsNeverBecomeRedisEntries() {
        var redis = new RedisCatalogReadCacheTest.MemoryRedis();
        var cache = new RedisCatalogReadCache(redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "test",
                new HotProductAdmission(3, Duration.ofMinutes(1), 100), 8);
        for (int i = 0; i < 4; i++) {
            assertThrows(IllegalArgumentException.class,
                    () -> cache.getHotProduct("missing", TEXT, () -> { throw new IllegalArgumentException("404"); }));
            assertEquals("payload-too-large", cache.getHotProduct("large", TEXT, () -> "payload-too-large"));
        }
        assertTrue(redis.values.keySet().stream().noneMatch(k -> k.contains(":data:")));
    }

    @Test
    void concurrentColdReadsEachAttemptLockAndPromoteOneRedisPayload() throws Exception {
        var redis = new RedisCatalogReadCacheTest.MemoryRedis();
        var metrics = new SimpleMeterRegistry();
        var cache = new RedisCatalogReadCache(redis, redis.locks, metrics, Duration.ofSeconds(30), "test");
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> cache.getHotProduct("p", TEXT, () -> {
                entered.countDown(); waitFor(release); return "old";
            }));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            var followers = new ArrayList<Future<String>>();
            for (int i = 0; i < 19; i++) followers.add(executor.submit(() -> cache.getHotProduct("p", TEXT,
                    () -> { throw new AssertionError("Duplicate loader"); })));
            long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
            while (metrics.find("miroir.catalog.cache.lock.requests").tag("result", "attempt").counter() == null
                    || metrics.find("miroir.catalog.cache.lock.requests").tag("result", "attempt").counter().count() < 20) {
                if (System.nanoTime() > deadline) fail("Followers did not attempt locks");
                Thread.sleep(5);
            }
            release.countDown();
            assertEquals("old", first.get(2, TimeUnit.SECONDS));
            for (var future : followers) assertEquals("old", future.get(2, TimeUnit.SECONDS));
            assertEquals("old", cache.getHotProduct("p", TEXT, () -> { throw new AssertionError(); }));
        } finally { release.countDown(); }
    }

    @Test
    void redisOutageReturnsUnavailableWithoutHotProductDbFallback() {
        var redis = new RedisCatalogReadCacheTest.MemoryRedis();
        redis.available = false;
        var cache = new RedisCatalogReadCache(redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "test");
        for (int i = 0; i < 5; i++) assertThrows(
                com.miroir.application.catalog.CatalogCacheUnavailable.class,
                () -> cache.getHotProduct("p", TEXT, () -> { throw new AssertionError("DB fallback"); }));
    }

    private static void waitFor(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) throw new AssertionError("Latch timeout");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError(failure);
        }
    }
}
