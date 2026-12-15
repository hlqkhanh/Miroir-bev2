package com.miroir.infrastructure.catalog.cache;

import com.miroir.application.catalog.CatalogReadCache;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "MIROIR_TEST_REDIS_PORT", matches = "[0-9]+")
class CatalogRedisIntegrationTest {
    @Test
    void actualRedisExpiresEntriesAndCorruptDataReloads() throws Exception {
        var factory = new LettuceConnectionFactory("127.0.0.1",
                Integer.parseInt(System.getenv("MIROIR_TEST_REDIS_PORT")));
        factory.afterPropertiesSet();
        factory.start();
        String namespace = "miroir:cache-test:" + UUID.randomUUID();
        var redis = new StringRedisTemplate(factory);
        var codec = new CatalogReadCache.Codec<Integer>() {
            public String encode(Integer value) { return value.toString(); }
            public Integer decode(String value) { return Integer.valueOf(value); }
        };
        var locks = RedisCacheLockIntegrationTest.locks();
        try {
            var calls = new AtomicInteger();
            var cache = new RedisCatalogReadCache(redis, locks, new SimpleMeterRegistry(),
                    Duration.ofMillis(300), namespace,
                    new HotProductAdmission(3, Duration.ofSeconds(60), 100), 65536,
                    Duration.ofSeconds(10), Duration.ofSeconds(2), Duration.ZERO, 1, 4);
            assertEquals(1, cache.get("key", codec, calls::incrementAndGet));
            assertEquals(1, cache.get("key", codec, calls::incrementAndGet));
            try (var keys = redis.scan(ScanOptions.scanOptions().match(namespace + ":v4:data:*").count(100).build())) {
                assertTrue(keys.hasNext());
                String key = keys.next();
                assertTrue(redis.getExpire(key, java.util.concurrent.TimeUnit.MILLISECONDS) > 0);
                redis.opsForValue().set(key, "corrupt", Duration.ofSeconds(1));
            }
            assertEquals(2, cache.get("key", codec, calls::incrementAndGet));
            Thread.sleep(450);
            assertEquals(3, cache.get("key", codec, calls::incrementAndGet));
        } finally {
            try (var keys = redis.scan(ScanOptions.scanOptions().match(namespace + ":*").count(100).build())) {
                while (keys.hasNext()) redis.delete(keys.next());
            }
            locks.shutdown();
            factory.destroy();
        }
    }
}
