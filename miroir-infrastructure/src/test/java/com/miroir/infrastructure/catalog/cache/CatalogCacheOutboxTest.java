package com.miroir.infrastructure.catalog.cache;

import com.miroir.application.catalog.CatalogCacheOutboxPort;
import com.miroir.application.catalog.usecase.ProcessCatalogCacheOutboxUseCase;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CatalogCacheOutboxTest {
    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        void advance(Duration delta) {
            current.updateAndGet(now -> now.plus(delta));
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }

    private static final class MemoryOutbox implements CatalogCacheOutboxPort {
        static final class Row {
            final String id;
            final String source;
            final String entityId;
            String status = "pending";
            int attempts;
            Instant nextAttemptAt;
            String workerToken;
            Instant workerLeaseUntil;
            String lastError;
            Instant completedAt;

            Row(String source, String entityId, Instant now) {
                this.id = UUID.randomUUID().toString();
                this.source = source;
                this.entityId = entityId;
                this.nextAttemptAt = now;
            }
        }

        final Map<String, Row> rows = new LinkedHashMap<>();

        @Override
        public synchronized void recordInvalidation(String source, String entityId, Instant now) {
            var row = new Row(source, entityId, now);
            rows.put(row.id, row);
        }

        @Override
        public synchronized Optional<Batch> claimBatch(Instant now, int limit, Duration lease) {
            List<String> ids = new ArrayList<>();
            int maxAttempts = 0;
            String token = UUID.randomUUID().toString();
            for (Row row : rows.values()) {
                if (ids.size() >= limit) break;
                boolean pendingDue = "pending".equals(row.status) && !row.nextAttemptAt.isAfter(now);
                boolean leaseExpired = "processing".equals(row.status)
                        && row.workerLeaseUntil != null
                        && row.workerLeaseUntil.isBefore(now);
                if (pendingDue || leaseExpired) {
                    row.status = "processing";
                    row.workerToken = token;
                    row.workerLeaseUntil = now.plus(lease);
                    ids.add(row.id);
                    maxAttempts = Math.max(maxAttempts, row.attempts);
                }
            }
            return ids.isEmpty() ? Optional.empty() : Optional.of(new Batch(token, List.copyOf(ids), maxAttempts));
        }

        @Override
        public synchronized boolean completeBatch(Batch batch, Instant now) {
            int modified = 0;
            for (String id : batch.eventIds()) {
                Row row = rows.get(id);
                if (row != null
                        && "processing".equals(row.status)
                        && batch.token().equals(row.workerToken)
                        && row.workerLeaseUntil != null
                        && row.workerLeaseUntil.isAfter(now)) {
                    row.status = "completed";
                    row.completedAt = now;
                    row.workerToken = null;
                    row.workerLeaseUntil = null;
                    row.lastError = null;
                    modified++;
                }
            }
            return modified > 0;
        }

        @Override
        public synchronized void failBatch(Batch batch, String error, Instant nextAttemptAt) {
            for (String id : batch.eventIds()) {
                Row row = rows.get(id);
                if (row != null
                        && "processing".equals(row.status)
                        && batch.token().equals(row.workerToken)) {
                    row.status = "pending";
                    row.attempts++;
                    row.nextAttemptAt = nextAttemptAt;
                    row.workerToken = null;
                    row.workerLeaseUntil = null;
                    row.lastError = error;
                }
            }
        }
    }

    @Test
    void coalescesMultipleSourcesIntoSingleGenerationRotationAndRecoversMissedApiInvalidation() {
        var redis = new RedisCatalogReadCacheTest.MemoryRedis();
        var apiTwo = new RedisCatalogReadCache(
                redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "cluster");
        var workerCache = new RedisCatalogReadCache(
                redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "cluster");

        assertEquals("price-200k", apiTwo.get("product-A", RedisCatalogReadCacheTest.TEXT, () -> "price-200k"));

        // Simulate API 1 committing DB changes + outbox rows and crashing before rotating Redis.
        var clock = new MutableClock(Instant.parse("2026-12-13T08:00:00Z"));
        var outbox = new MemoryOutbox();
        outbox.recordInvalidation("products", "product-A", clock.instant());
        outbox.recordInvalidation("orders", "order-1", clock.instant());
        outbox.recordInvalidation("shops", "shop-1", clock.instant());
        outbox.recordInvalidation("shop_owners", "owner-1", clock.instant());
        outbox.recordInvalidation("product_reviews", "product-A", clock.instant());

        // Before the worker runs, API 2 still observes the cached value in the old generation.
        assertEquals("price-200k", apiTwo.get("product-A", RedisCatalogReadCacheTest.TEXT,
                () -> { throw new AssertionError("Should still hit pre-outbox generation"); }));

        var rotations = new AtomicInteger();
        var processor = new ProcessCatalogCacheOutboxUseCase(
                outbox,
                () -> {
                    rotations.incrementAndGet();
                    return workerCache.invalidateNow();
                },
                clock);

        assertEquals(5, processor.runPending());
        assertEquals(1, rotations.get());
        assertTrue(outbox.rows.values().stream().allMatch(row -> "completed".equals(row.status)));

        // After the worker rotates generation, API 2 misses the old generation and loads the new value.
        assertEquals("price-250k", apiTwo.get("product-A", RedisCatalogReadCacheTest.TEXT, () -> "price-250k"));
    }

    @Test
    void redisOutageReschedulesWithBackoffAndCompletesAfterRecovery() throws Exception {
        var redis = new RedisCatalogReadCacheTest.MemoryRedis();
        var workerCache = new RedisCatalogReadCache(
                redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "outage");
        var clock = new MutableClock(Instant.parse("2026-12-13T08:00:00Z"));
        var outbox = new MemoryOutbox();
        outbox.recordInvalidation("products", "product-A", clock.instant());

        var processor = new ProcessCatalogCacheOutboxUseCase(outbox, workerCache, clock);

        redis.available = false;
        assertEquals(0, processor.runPending());
        var row = outbox.rows.values().iterator().next();
        assertEquals("pending", row.status);
        assertEquals(1, row.attempts);
        assertEquals(clock.instant().plusSeconds(2), row.nextAttemptAt);

        // Before backoff elapses, nothing is claimed.
        assertEquals(0, processor.runPending());

        // Second failure doubles the backoff to 4 seconds.
        clock.advance(Duration.ofSeconds(2));
        assertEquals(0, processor.runPending());
        assertEquals(2, row.attempts);
        assertEquals(clock.instant().plusSeconds(4), row.nextAttemptAt);

        // Once Redis recovers and the 1s Redis cooldown + outbox backoff pass, rotation completes.
        redis.available = true;
        Thread.sleep(1100);
        clock.advance(Duration.ofSeconds(4));
        assertEquals(1, processor.runPending());
        assertEquals("completed", row.status);
        assertNotNull(row.completedAt);
    }

    @Test
    void expiredLeaseCanBeReclaimedAndStaleWorkerCannotOverwriteNewOwner() {
        var clock = new MutableClock(Instant.parse("2026-12-13T08:00:00Z"));
        var outbox = new MemoryOutbox();
        outbox.recordInvalidation("products", "product-A", clock.instant());

        var firstBatch = outbox.claimBatch(clock.instant(), 10, Duration.ofSeconds(30)).orElseThrow();
        clock.advance(Duration.ofSeconds(31));

        // Worker 2 reclaims the expired lease with a new token.
        var secondBatch = outbox.claimBatch(clock.instant(), 10, Duration.ofSeconds(30)).orElseThrow();
        assertNotEquals(firstBatch.token(), secondBatch.token());

        // Stale Worker 1 cannot complete or fail the batch owned by Worker 2.
        assertFalse(outbox.completeBatch(firstBatch, clock.instant()));
        outbox.failBatch(firstBatch, "stale failure", clock.instant().plusSeconds(5));
        var row = outbox.rows.values().iterator().next();
        assertEquals("processing", row.status);
        assertEquals(secondBatch.token(), row.workerToken);

        // Worker 2 completes cleanly.
        assertTrue(outbox.completeBatch(secondBatch, clock.instant()));
        assertEquals("completed", row.status);
    }

    @Test
    void invalidateNowReportsFailureDuringOutageAndSucceedsWhenRedisIsHealthy() throws Exception {
        var redis = new RedisCatalogReadCacheTest.MemoryRedis();
        var cache = new RedisCatalogReadCache(
                redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "health");
        assertEquals("v1", cache.get("k", RedisCatalogReadCacheTest.TEXT, () -> "v1"));

        redis.available = false;
        assertFalse(cache.invalidateNow());
        // Cooldown keeps returning false without hammering Redis.
        redis.available = true;
        assertFalse(cache.invalidateNow());

        Thread.sleep(1100);
        assertTrue(cache.invalidateNow());
        assertEquals("v2", cache.get("k", RedisCatalogReadCacheTest.TEXT, () -> "v2"));
    }

    @Test
    void rejectsInvalidProcessorParameters() {
        var outbox = CatalogCacheOutboxPort.disabled();
        var clock = Clock.systemUTC();
        assertThrows(IllegalArgumentException.class,
                () -> new ProcessCatalogCacheOutboxUseCase(outbox, () -> true, clock, 0, Duration.ofSeconds(60), 1));
        assertThrows(IllegalArgumentException.class,
                () -> new ProcessCatalogCacheOutboxUseCase(outbox, () -> true, clock, 10, Duration.ZERO, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new ProcessCatalogCacheOutboxUseCase(outbox, () -> true, clock, 10, Duration.ofSeconds(60), 0));
    }
}
