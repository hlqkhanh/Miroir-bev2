package com.miroir.infrastructure.catalog.cache;

import com.miroir.application.catalog.usecase.ProcessCatalogCacheOutboxUseCase;
import com.miroir.infrastructure.json.JacksonJsonAdapter;
import com.miroir.infrastructure.mongo.MongoStore;
import com.miroir.infrastructure.mongo.catalog.MongoProductRepository;
import com.miroir.domain.catalog.model.Product;
import com.miroir.domain.catalog.model.ProductPrice;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(
        named = "MIROIR_TEST_MONGO_URI",
        matches = "mongodb://(127\\.0\\.0\\.1|localhost):.*")
class CatalogCacheOutboxMongoTest {

    @Test
    void transactionalWriteCommitsAndRollsBackOutboxAtomicallyAndWorkerDrainsWithoutLoopingListener()
            throws Exception {
        String database = "miroir_outbox_test_" + UUID.randomUUID().toString().replace("-", "");
        var listenerCalls = new AtomicInteger();
        var listener = new CatalogCacheInvalidationListener(database, listenerCalls::incrementAndGet);
        try (var store =
                new MongoStore(
                        System.getenv("MIROIR_TEST_MONGO_URI"),
                        database,
                        settings -> settings.addCommandListener(listener))) {
            try {
                store.ensureIndexes(new JacksonJsonAdapter());
                store.ensureIndexes(new JacksonJsonAdapter());

                var metrics = new SimpleMeterRegistry();
                var outbox = new MongoCatalogCacheOutbox(store.template(), metrics);
                var products = new MongoProductRepository(store, store.template(), null, outbox);
                var tx = new TransactionTemplate(store.transactionManager());
                Instant now = Instant.parse("2026-12-13T08:00:00Z");

                // Rolled-back transaction leaves neither product nor outbox row.
                tx.executeWithoutResult(status -> {
                    var product = Product.create(
                            "p-rollback", "shop-1", "Jacket", new ProductPrice(200_000), "published", true, now);
                    products.save(product);
                    status.setRollbackOnly();
                });
                assertEquals(0, store.count(MongoCatalogCacheOutbox.COLLECTION, java.util.Map.of()));

                // Committed transaction persists product and outbox row atomically.
                tx.executeWithoutResult(status -> {
                    var product = Product.create(
                            "p-commit", "shop-1", "Coat", new ProductPrice(250_000), "published", true, now);
                    products.save(product);
                });
                assertEquals(1, store.count(MongoCatalogCacheOutbox.COLLECTION, java.util.Map.of("status", "pending")));

                // Worker drains outbox without opening a Mongo transaction, so listener does not fire again.
                int listenerBeforeWorker = listenerCalls.get();
                var redis = new RedisCatalogReadCacheTest.MemoryRedis();
                var workerCache = new RedisCatalogReadCache(
                        redis, redis.locks, new SimpleMeterRegistry(), Duration.ofSeconds(30), "mongo-outbox");
                var processor = new ProcessCatalogCacheOutboxUseCase(
                        outbox, workerCache, Clock.fixed(now.plusSeconds(1), ZoneOffset.UTC));
                assertEquals(1, processor.runPending());
                assertEquals(listenerBeforeWorker, listenerCalls.get());
                assertEquals(1, store.count(MongoCatalogCacheOutbox.COLLECTION, java.util.Map.of("status", "completed")));

                // Concurrent workers claim disjoint rows, and expired leases fence stale owners.
                for (int i = 0; i < 10; i++) {
                    outbox.recordInvalidation("products", "p-" + i, now);
                }
                var ready = new CountDownLatch(2);
                var go = new CountDownLatch(1);
                try (var pool = Executors.newFixedThreadPool(2)) {
                    var f1 = pool.submit(() -> {
                        ready.countDown();
                        go.await(2, TimeUnit.SECONDS);
                        return outbox.claimBatch(now.plusSeconds(1), 5, Duration.ofSeconds(30));
                    });
                    var f2 = pool.submit(() -> {
                        ready.countDown();
                        go.await(2, TimeUnit.SECONDS);
                        return outbox.claimBatch(now.plusSeconds(1), 5, Duration.ofSeconds(30));
                    });
                    assertTrue(ready.await(2, TimeUnit.SECONDS));
                    go.countDown();
                    var b1 = f1.get(5, TimeUnit.SECONDS).orElseThrow();
                    var b2 = f2.get(5, TimeUnit.SECONDS).orElseThrow();
                    Set<String> overlap = new HashSet<>(b1.eventIds());
                    overlap.retainAll(b2.eventIds());
                    assertTrue(overlap.isEmpty(), "Workers must claim disjoint outbox entries");

                    // After lease expires, another worker can reclaim b1 and fence b1 out.
                    var reclaimed = outbox.claimBatch(now.plusSeconds(35), 10, Duration.ofSeconds(30)).orElseThrow();
                    assertFalse(outbox.completeBatch(b1, now.plusSeconds(35)));
                    assertTrue(outbox.completeBatch(reclaimed, now.plusSeconds(35)));
                }

                // Verify completedAt TTL index is registered on catalog_cache_outbox.
                boolean hasTtlIndex = false;
                for (Document idx : store.template().getCollection(MongoCatalogCacheOutbox.COLLECTION).listIndexes()) {
                    Document key = idx.get("key", Document.class);
                    if (key != null && Integer.valueOf(1).equals(key.getInteger("completedAt"))
                            && Long.valueOf(604800L).equals(idx.get("expireAfterSeconds", Number.class) == null
                                    ? null : idx.get("expireAfterSeconds", Number.class).longValue())) {
                        hasTtlIndex = true;
                    }
                }
                assertTrue(hasTtlIndex, "completedAt TTL index should be created by ensureIndexes");
            } finally {
                store.template().getDb().drop();
            }
        }
    }
}
