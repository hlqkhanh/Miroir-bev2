package com.miroir.infrastructure.catalog;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.catalog.image.*;
import com.miroir.application.styling.AiFailure;
import com.miroir.domain.catalog.model.ProductImageSuggestions;
import com.mongodb.client.MongoClients;

import org.bson.Document;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

@EnabledIfEnvironmentVariable(named = "MIROIR_TEST_MONGO_URI", matches = ".+")
class MongoProductImageWorkTest {
    private com.mongodb.client.MongoClient client;
    private MongoTemplate mongo;
    private MongoProductImageWork work;
    private final Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);

    @BeforeEach
    void setup() {
        client = MongoClients.create(System.getenv("MIROIR_TEST_MONGO_URI"));
        mongo =
                new MongoTemplate(
                        client,
                        "miroir_image_test_" + UUID.randomUUID().toString().replace("-", ""));
        work = new MongoProductImageWork(mongo, "pipeline-v1", true);
        mongo.insert(
                new Document("id", "p")
                        .append("shopId", "shop")
                        .append("name", "Manual name")
                        .append("price", 120000)
                        .append("imageUrl", "https://images.example/a.jpg")
                        .append("updatedAt", Date.from(now)),
                "products");
    }

    @AfterEach
    void cleanup() {
        mongo.getDb().drop();
        client.close();
    }

    private Query product() {
        return Query.query(Criteria.where("id").is("p"));
    }

    private ProductImageSuggestions suggestions() {
        return new ProductImageSuggestions(
                "shirt",
                List.of("white"),
                "solid",
                "Áo trắng dài tay",
                List.of("minimal"),
                List.of("office"),
                false);
    }

    @Test
    void deduplicatesSameImageAndFencesChangedOrRemovedImages() {
        var first = work.enqueue("p", false, now);
        assertEquals(first.jobId(), work.enqueue("p", false, now).jobId());
        assertEquals(1, mongo.getCollection(MongoProductImageWork.COLLECTION).countDocuments());
        var lease = work.claim(now).orElseThrow();
        mongo.updateFirst(
                product(),
                new Update().set("imageUrl", "https://images.example/b.jpg"),
                "products");
        var second = work.enqueue("p", false, now.plusSeconds(1));
        assertNotEquals(first.imageVersion(), second.imageVersion());
        work.analysisReady(lease, suggestions(), "hash-a", now.plusSeconds(2));
        work.embeddingReady(
                lease,
                new ProductImageWork.Embedding("model", 3, List.of(.1, .2, .3)),
                "hash-a",
                now.plusSeconds(2));
        assertNull(work.current("p").orElseThrow().suggestions());
        assertFalse(
                mongo.findOne(product(), Document.class, "products").containsKey("imageEmbedding"));
        mongo.updateFirst(product(), new Update().set("imageUrl", ""), "products");
        assertNull(work.enqueue("p", false, now.plusSeconds(3)));
        assertTrue(work.current("p").isEmpty());
    }

    @Test
    void sharedWorkersClaimOnceAndExpiredLeaseCannotWriteResults() throws Exception {
        work.enqueue("p", false, now);
        var other = new MongoProductImageWork(mongo, "pipeline-v1", true);
        ProductImageWork.Lease lease;
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var a = executor.submit(() -> work.claim(now));
            var b = executor.submit(() -> other.claim(now));
            var first = a.get();
            var second = b.get();
            assertNotEquals(first.isPresent(), second.isPresent());
            lease = first.orElseGet(second::orElseThrow);
        }
        var replacement = other.claim(now.plusSeconds(601)).orElseThrow();
        work.analysisReady(lease, suggestions(), "old", now.plusSeconds(602));
        assertNull(work.current("p").orElseThrow().suggestions());
        other.analysisReady(replacement, suggestions(), "new", now.plusSeconds(602));
        other.embeddingReady(
                replacement,
                new ProductImageWork.Embedding("model", 3, List.of(.1, .2, .3)),
                "new",
                now.plusSeconds(603));
        other.finish(replacement, now.plusSeconds(604));
        var product = mongo.findOne(product(), Document.class, "products");
        assertEquals("Manual name", product.getString("name"));
        assertEquals(120000, product.getInteger("price"));
        assertEquals("new", product.getString("imageEmbeddingSourceHash"));
        assertTrue(product.getBoolean("imageEmbeddingUsable"));
        assertEquals("pending", work.current("p").orElseThrow().reviewStatus());
    }

    @Test
    void partialFailureRetriesOnlyUnfinishedBranchAndSupportsExplicitReview() {
        work.enqueue("p", false, now);
        AtomicInteger analyses = new AtomicInteger(), embeddings = new AtomicInteger();
        var gateway =
                new ProductImageGateway() {
                    public Image load(String url) {
                        return new Image(new byte[] {1}, "image/jpeg", "hash");
                    }

                    public ProductImageSuggestions analyze(Image image) {
                        analyses.incrementAndGet();
                        return suggestions();
                    }

                    public ProductImageWork.Embedding embed(Image image) {
                        if (embeddings.incrementAndGet() == 1)
                            throw new AiFailure(503, "OPEN", "fixture", true);
                        return new ProductImageWork.Embedding("model", 3, List.of(.1, .2, .3));
                    }
                };
        new ProductImageService(
                        work, gateway, null, null, null, Clock.fixed(now, ZoneOffset.UTC), true)
                .runPending();
        assertEquals("ready", work.current("p").orElseThrow().analysisStatus());
        assertEquals("pending", work.current("p").orElseThrow().embeddingStatus());
        new ProductImageService(
                        work,
                        gateway,
                        null,
                        null,
                        null,
                        Clock.fixed(now.plusSeconds(31), ZoneOffset.UTC),
                        true)
                .runPending();
        assertEquals(1, analyses.get());
        assertEquals(2, embeddings.get());
        var current = work.current("p").orElseThrow();
        assertEquals("completed", current.status());
        assertTrue(work.review("p", current.imageVersion(), "dismissed", now.plusSeconds(32)));
        assertFalse(work.review("p", current.imageVersion(), "applied", now.plusSeconds(33)));
    }

    @Test
    void multiGarmentSuggestionsNeverEnableVisualRetrieval() {
        work.enqueue("p", false, now);
        var lease = work.claim(now).orElseThrow();
        work.embeddingReady(
                lease,
                new ProductImageWork.Embedding("model", 3, List.of(.1, .2, .3)),
                "hash",
                now);
        work.analysisReady(
                lease,
                new ProductImageSuggestions(
                        "other", List.of(), "", "Nhiều món", List.of(), List.of(), true),
                "hash",
                now);
        assertFalse(
                mongo.findOne(product(), Document.class, "products")
                        .getBoolean("imageEmbeddingUsable"));
    }

    @Test
    void productAndJobEnqueueRollbackTogether() {
        mongo.createCollection(MongoProductImageWork.COLLECTION);
        var transactions =
                new TransactionTemplate(
                        new MongoTransactionManager(mongo.getMongoDatabaseFactory()));
        assertThrows(
                IllegalStateException.class,
                () ->
                        transactions.execute(
                                status -> {
                                    mongo.updateFirst(
                                            product(),
                                            new Update()
                                                    .set(
                                                            "imageUrl",
                                                            "https://images.example/rollback.jpg"),
                                            "products");
                                    work.enqueue("p", false, now);
                                    throw new IllegalStateException("fixture rollback");
                                }));
        assertEquals(
                "https://images.example/a.jpg",
                mongo.findOne(product(), Document.class, "products").getString("imageUrl"));
        assertEquals(0, mongo.getCollection(MongoProductImageWork.COLLECTION).countDocuments());
    }

    @Test
    void persistentFailureIsBoundedAndManualRetryPreservesCompletedBranch() {
        work.enqueue("p", false, now);
        for (int i = 0; i < 3; i++) {
            Instant time = now.plusSeconds(i * 150L);
            var lease = work.claim(time).orElseThrow();
            if (i == 0) work.analysisReady(lease, suggestions(), "hash", time);
            work.branchFailed(lease, "embedding", true, time);
            work.finish(lease, time);
        }
        var failed = work.current("p").orElseThrow();
        assertEquals("failed", failed.embeddingStatus());
        assertEquals("completed", failed.status());
        var retry = work.enqueue("p", true, now.plusSeconds(1000));
        assertEquals("ready", retry.analysisStatus());
        assertEquals("pending", retry.embeddingStatus());
        assertNotNull(retry.suggestions());
    }
}
