package com.miroir.infrastructure.catalog.cache;

import com.miroir.infrastructure.mongo.MongoStore;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.bson.Document;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static com.miroir.domain.shared.Values.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "MIROIR_TEST_MONGO_URI", matches = "mongodb://(127\\.0\\.0\\.1|localhost):.*")
class CatalogInvalidationMongoTest {
    @Test
    void templateAndStoreWritesInvalidateAndCommitInvalidatesPreCommitRefill() {
        String database = "miroir_cache_test_" + UUID.randomUUID().toString().replace("-", "");
        var redis = new RedisCatalogReadCacheTest.MemoryRedis();
        var cache = new RedisCatalogReadCache(redis, redis.locks,
                new SimpleMeterRegistry(), Duration.ofSeconds(30), "test");
        var listener = new CatalogCacheInvalidationListener(database, cache::invalidate);
        try (var store = new MongoStore(System.getenv("MIROIR_TEST_MONGO_URI"), database,
                settings -> settings.addCommandListener(listener))) {
            try {
                store.insert("products", m("id", "p", "name", "old"));
                var loads = new AtomicInteger();
                java.util.function.Supplier<String> read = () -> {
                    loads.incrementAndGet(); return text(store.one("products", m("id", "p")), "name");
                };
                assertEquals("old", cache.get("p", RedisCatalogReadCacheTest.TEXT, read));
                cache.get("p", RedisCatalogReadCacheTest.TEXT, read);
                assertEquals(1, loads.get());
                store.template().updateFirst(Query.query(Criteria.where("id").is("p")),
                        new Update().set("name", "template"), "products");
                assertEquals("template", cache.get("p", RedisCatalogReadCacheTest.TEXT, read));
                var tx = new TransactionTemplate(store.transactionManager());
                tx.executeWithoutResult(status -> {
                    store.update("products", m("id", "p"), m("$set", m("name", "committed")), false, false);
                    // Simulate a different request refilling a pre-commit snapshot.
                    assertEquals("precommit", cache.get("p", RedisCatalogReadCacheTest.TEXT, () -> "precommit"));
                });
                assertEquals("committed", cache.get("p", RedisCatalogReadCacheTest.TEXT, read));
                tx.executeWithoutResult(status -> {
                    store.update("products", m("id", "p"), m("$set", m("name", "rollback")), false, false);
                    status.setRollbackOnly();
                });
                assertEquals("committed", cache.get("p", RedisCatalogReadCacheTest.TEXT, read));
                store.template().getDb().getCollection("products").deleteOne(new Document("id", "p"));
                assertNull(store.one("products", m("id", "p")));
                assertEquals("removed", cache.get("p", RedisCatalogReadCacheTest.TEXT, () -> "removed"));
            } finally { store.template().getDb().drop(); }
        }
    }
}
