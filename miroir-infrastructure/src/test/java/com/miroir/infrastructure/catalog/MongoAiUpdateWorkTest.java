package com.miroir.infrastructure.catalog;

import com.mongodb.client.MongoClients;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.mongodb.core.MongoTemplate;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "MIROIR_TEST_MONGO_URI", matches = ".+")
class MongoAiUpdateWorkTest {
    @Test
    void sharedDatabaseClaimsOnlyOnceAndFencesAnExpiredWorker() throws Exception {
        String database = "miroir_worker_test_" + UUID.randomUUID().toString().replace("-", "");
        try (var client = MongoClients.create(System.getenv("MIROIR_TEST_MONGO_URI"))) {
            var mongo = new MongoTemplate(client, database);
            try {
                mongo.insert(new Document("id", "legacy").append("status", "pending"), "ai_update_jobs");
                mongo.insert(new Document("id", "job").append("status", "pending")
                        .append("executionMode", "worker").append("productIds", List.of("p")), "ai_update_jobs");
                var one = new MongoAiUpdateWorkAdapter(mongo);
                var two = new MongoAiUpdateWorkAdapter(mongo);
                var now = Instant.now();
                try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
                    var a = pool.submit(() -> one.claim(now));
                    var b = pool.submit(() -> two.claim(now));
                    var first = a.get();
                    var second = b.get();
                    assertNotEquals(first.isPresent(), second.isPresent());
                    var work = first.orElseGet(second::orElseThrow);
                    assertEquals(List.of("p"), work.productIds());
                    assertTrue(one.renew(work, now.plusSeconds(1)));
                    assertTrue(two.claim(now.plusSeconds(2)).isEmpty());
                    var replacement = two.claim(now.plusSeconds(602)).orElseThrow();
                    assertNotEquals(work.token(), replacement.token());
                    assertFalse(one.renew(work, now.plusSeconds(603)));
                    assertTrue(two.renew(replacement, now.plusSeconds(603)));
                }
            } finally { mongo.getDb().drop(); }
        }
    }
}
