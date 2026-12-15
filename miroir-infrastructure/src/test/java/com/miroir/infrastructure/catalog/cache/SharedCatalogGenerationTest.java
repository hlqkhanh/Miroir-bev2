package com.miroir.infrastructure.catalog.cache;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class SharedCatalogGenerationTest {
    @Test
    void evictedGenerationCannotResurrectOldPayloads() {
        var redis = new RedisCatalogReadCacheTest.MemoryRedis();
        var one = cache(redis);
        var two = cache(redis);
        one.get("p", RedisCatalogReadCacheTest.TEXT, () -> "old");
        redis.values.keySet().removeIf(key -> key.endsWith(":generation"));
        assertEquals("fresh", two.get("p", RedisCatalogReadCacheTest.TEXT, () -> "fresh"));
        assertEquals("fresh", one.get("p", RedisCatalogReadCacheTest.TEXT, () -> { throw new AssertionError(); }));
    }

    @Test
    void detailPayloadIsSharedButHotCountersRemainLocal() {
        var redis = new RedisCatalogReadCacheTest.MemoryRedis();
        var one = cache(redis);
        var two = cache(redis);
        for (int i = 0; i < 3; i++) one.getHotProduct("p", RedisCatalogReadCacheTest.TEXT, () -> "hot");
        assertEquals("hot", two.getHotProduct("p", RedisCatalogReadCacheTest.TEXT, () -> { throw new AssertionError(); }));
        one.invalidate();
        two.getHotProduct("p", RedisCatalogReadCacheTest.TEXT, () -> "cold-on-two");
        assertEquals("hot-on-one", one.getHotProduct("p", RedisCatalogReadCacheTest.TEXT, () -> "hot-on-one"));
        assertEquals("hot-on-one", two.getHotProduct("p", RedisCatalogReadCacheTest.TEXT, () -> { throw new AssertionError(); }));
    }

    @Test
    void anotherInstanceInvalidatingDuringLoadDoesNotPoisonFreshGeneration() throws Exception {
        var redis = new RedisCatalogReadCacheTest.MemoryRedis();
        var one = cache(redis);
        var two = cache(redis);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var old = pool.submit(() -> one.get("p", RedisCatalogReadCacheTest.TEXT, () -> {
                entered.countDown();
                try { if (!release.await(3, TimeUnit.SECONDS)) throw new AssertionError(); }
                catch (InterruptedException e) { throw new RuntimeException(e); }
                return "old";
            }));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            two.invalidate();
            two.get("p", RedisCatalogReadCacheTest.TEXT, () -> "new");
            release.countDown();
            assertEquals("old", old.get());
            assertEquals("new", one.get("p", RedisCatalogReadCacheTest.TEXT, () -> { throw new AssertionError(); }));
        } finally { release.countDown(); }
    }

    private RedisCatalogReadCache cache(RedisCatalogReadCacheTest.MemoryRedis redis) {
        return new RedisCatalogReadCache(redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "shared-test");
    }
}
