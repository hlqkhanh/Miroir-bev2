package com.miroir.infrastructure.mongo;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.billing.BillingSupport;
import com.miroir.application.catalog.CatalogSupport;
import com.miroir.application.notification.NotificationSupport;
import com.miroir.application.reporting.ShopAnalyticsSupport;
import com.miroir.application.shared.*;
import com.miroir.application.styling.*;
import com.miroir.application.styling.usecase.RecommendOutfitUseCase;
import com.miroir.infrastructure.json.JacksonJsonAdapter;
import com.mongodb.client.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

@EnabledIfEnvironmentVariable(
        named = "MIROIR_TEST_MONGO_URI",
        matches = "mongodb://(127\\.0\\.0\\.1|localhost):.*")
class StylingWorkflowMongoTest {

    private MongoStore store;

    private MongoClient client;

    private String database;

    private final Map<String, Object> request =
            m(
                    "prompt",
                    "A casual shirt and pants for office",
                    "gender",
                    "female",
                    "desiredOutfitCount",
                    1,
                    "budget",
                    m("max", 500000));

    @BeforeEach
    void seed() {
        String uri = System.getenv("MIROIR_TEST_MONGO_URI");
        database = "miroir_java_test_" + UUID.randomUUID().toString().replace("-", "");
        store =
                com.miroir.infrastructure.mongo.TestTransactions.fixture(
                        new MongoStore(uri, database));
        client = MongoClients.create(uri);
        owner("growth", "GROWTH", new Date(System.currentTimeMillis() + 86400000));
        owner("starter", "STARTER_A", new Date(System.currentTimeMillis() + 86400000));
        owner("expired", "GROWTH", new Date(1));
        product("top", "growth", "Top", 150000, 5, "published", "female");
        product("bottom", "growth", "Pants", 200000, 5, "published", "unisex");
        product("starter-item", "starter", "Top", 100000, 5, "published", "female");
        product("expired-item", "expired", "Top", 100000, 5, "published", "female");
        product("sold-out", "growth", "Top", 100000, 0, "published", "female");
        product("archived", "growth", "Top", 100000, 5, "archived", "female");
        product("male-item", "growth", "Top", 100000, 5, "published", "male");
        product("too-expensive", "growth", "Top", 900000, 5, "published", "female");
    }

    private void owner(String id, String plan, Date expiry) {
        store.insert(
                "shop_owners",
                m(
                        "id",
                        id,
                        "status",
                        "active",
                        "subscription",
                        m(
                                "planCode",
                                plan,
                                "status",
                                "active",
                                "expiresAt",
                                expiry,
                                "cycleId",
                                "cycle",
                                "overagePrice",
                                2500)));
        store.insert("shops", m("id", id, "ownerId", id, "name", id, "status", "active"));
    }

    private void product(
            String id,
            String shop,
            String category,
            long price,
            long stock,
            String status,
            String gender) {
        store.insert(
                "products",
                m(
                        "id",
                        id,
                        "shopId",
                        shop,
                        "name",
                        id,
                        "category",
                        category,
                        "description",
                        "Casual office clothing",
                        "price",
                        price,
                        "gender",
                        gender,
                        "availability",
                        "in_stock",
                        "status",
                        status,
                        "imageUrl",
                        "https://fixture.invalid/" + id + ".jpg",
                        "colors",
                        List.of("white"),
                        "variants",
                        List.of(
                                m(
                                        "id",
                                        id + "-M",
                                        "active",
                                        true,
                                        "stockQuantity",
                                        stock,
                                        "costPrice",
                                        50000)),
                        "updatedAt",
                        now()));
    }

    private static final class FixtureAi implements AiGateway {

        final AtomicInteger embeddings = new AtomicInteger(), generations = new AtomicInteger();
        boolean invalidFirst, invalidAlways, invalidKey;

        Map<String, Object> received;

        public List<Object> embed(String query) {
            embeddings.incrementAndGet();
            throw new AiFailure(
                    invalidKey ? 400 : 429,
                    invalidKey ? "GEMINI_REQUEST_FAILED" : "GEMINI_RATE_LIMITED",
                    "Fixture provider response",
                    !invalidKey);
        }

        public Map<String, Object> recommend(
                com.miroir.application.styling.model.OutfitGenerationInput input) {
            return recommend(com.miroir.infrastructure.styling.OutfitPromptEncoder.encode(input));
        }

        public Map<String, Object> recommend(Map<String, Object> payload) {
            received = payload;
            int count = generations.incrementAndGet();
            String top =
                    (invalidAlways || (invalidFirst && count == 1))
                            ? "hallucinated-product"
                            : "top";
            var outfit =
                    m(
                            "id",
                            "fixture",
                            "title",
                            "Fixture outfit",
                            "score",
                            90,
                            "items",
                            List.of(
                                    m("productId", top, "role", "top"),
                                    m("productId", "bottom", "role", "bottom")),
                            "whyItMatches",
                            "Fixture");
            return m(
                    "outfits",
                    List.of(outfit),
                    "recommended_outfit",
                    outfit,
                    "alternatives",
                    List.of());
        }

        public String generate(String prompt, boolean asJson, int timeout) {
            throw new UnsupportedOperationException();
        }
    }

    private RetrievalSupport retrieval(AiGateway ai) {
        return new RetrievalSupport(
                store, ai, false, Map.of("products", "p", "outfits", "o", "fashion_rules", "r"));
    }

    private RecommendOutfitUseCase workflow(FixtureAi ai) {
        return new RecommendOutfitUseCase(
                retrieval(ai),
                new FashionMemorySupport(store, ExtendedDomainServices.fashionFeedback(store)),
                ai,
                new ShopAnalyticsSupport(
                        store,
                        new com.miroir.infrastructure.mongo.reporting
                                .MongoAnalyticsProjectionAdapter(store)));
    }

    @AfterEach
    void cleanup() {
        if (store != null) store.close();
        if (client != null) {
            assertTrue(database.startsWith("miroir_java_test_"));
            client.getDatabase(database).drop();
            client.close();
        }
    }

    @Test
    void eligibleGrowthCatalogExcludesExpiredStarterStockAndGenderMismatches() {
        var result =
                retrieval(new FixtureAi())
                        .retrieve(
                                com.miroir.application.styling.model.OutfitRequest.normalize(
                                        com.miroir.application.shared.input.SnapshotInputReaders
                                                .readOutfitRecommendationCommand(request)),
                                m());
        assertEquals(
                Set.of("top", "bottom"),
                new HashSet<>(
                        docs(result.get("products")).stream().map(p -> text(p, "id")).toList()));
        assertEquals("catalog_fallback", result.get("retrievalMode"));
        for (var p : docs(result.get("products")))
            assertFalse(docs(p.get("variants")).getFirst().containsKey("costPrice"));
    }

    @Test
    void imageCandidatesStillRespectShopPlanStockGenderBudgetAndPublicationFilters() {
        var calls = new AtomicInteger();
        var retrieval =
                new RetrievalSupport(
                        store,
                        new FixtureAi(),
                        false,
                        Map.of("products", "p", "outfits", "o", "fashion_rules", "r"),
                        input -> {
                            calls.incrementAndGet();
                            assertEquals(List.of("growth"), input.shopIds());
                            assertEquals(500000, input.maximumPrice());
                            assertEquals("female", input.gender());
                            return List.of(
                                    "top",
                                    "bottom",
                                    "starter-item",
                                    "expired-item",
                                    "sold-out",
                                    "archived",
                                    "male-item",
                                    "too-expensive");
                        });
        store.update(
                "products",
                m("id", "top"),
                m("$set", m("imageEmbedding", List.of(.1, .2), "imageAi", m("version", "private"))),
                false,
                false);
        var result =
                retrieval.retrieve(
                        com.miroir.application.styling.model.OutfitRequest.normalize(
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readOutfitRecommendationCommand(request)),
                        m());
        assertEquals(1, calls.get());
        var products = docs(result.get("products"));
        assertEquals(
                Set.of("top", "bottom"),
                new HashSet<>(products.stream().map(p -> text(p, "id")).toList()));
        assertEquals("catalog_fallback_image", result.get("retrievalMode"));
        assertTrue(
                products.stream()
                        .noneMatch(
                                p -> p.containsKey("imageEmbedding") || p.containsKey("imageAi")));
        assertTrue(products.stream().allMatch(p -> number(p.get("price")) <= 500000));
    }

    @Test
    void noGrowthProducesNoMatchWithoutCallingGeneration() {
        store.update(
                "shop_owners",
                m("id", "growth"),
                m("$set", m("subscription.planCode", "STARTER_B")),
                false,
                false);
        var ai = new FixtureAi();
        var result =
                workflow(ai)
                        .execute(
                                null,
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readOutfitRecommendationCommand(request));
        assertEquals(true, result.get("noMatch"));
        assertTrue(docs(result.get("outfits")).isEmpty());
        assertEquals(0, ai.generations.get());
        assertEquals(0, ai.embeddings.get());
    }

    @Test
    void recommendationsAreGroundedAndTrackOnlyReturnedProducts() {
        var ai = new FixtureAi();
        var result =
                workflow(ai)
                        .execute(
                                null,
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readOutfitRecommendationCommand(request));
        assertEquals(true, result.get("success"));
        assertFalse(docs(result.get("outfits")).isEmpty());
        assertEquals(1, ai.generations.get());
        assertEquals(
                Set.of("top", "bottom"),
                new HashSet<>(
                        docs(ai.received.get("retrievedProducts")).stream()
                                .map(p -> text(p, "id"))
                                .toList()));
        assertFalse(new JacksonJsonAdapter().encode(result).contains("costPrice"));
        assertEquals(2, store.count("shop_events", m("eventType", "stylist_product_recommended")));
    }

    @Test
    void hallucinatedProductTriggersCorrectionBeforeReturningResults() {
        var ai = new FixtureAi();
        ai.invalidFirst = true;
        var result =
                workflow(ai)
                        .execute(
                                null,
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readOutfitRecommendationCommand(request));
        assertEquals(2, ai.generations.get());
        assertTrue(ai.received.containsKey("correction"));
        assertFalse(new JacksonJsonAdapter().encode(result).contains("hallucinated-product"));
    }

    @Test
    void repeatedHallucinationFailsWithoutWritingRecommendationEvents() {
        var ai = new FixtureAi();
        ai.invalidAlways = true;
        assertThrows(
                RecommendOutfitUseCase.GroundingFailure.class,
                () ->
                        workflow(ai)
                                .execute(
                                        null,
                                        com.miroir.application.shared.input.SnapshotInputReaders
                                                .readOutfitRecommendationCommand(request)));
        assertEquals(0, store.count("shop_events", m()));
    }

    @Test
    void invalidGeminiKeyIsNotReportedAsSuccessfulRecommendation() {
        var ai = new FixtureAi();
        ai.invalidKey = true;
        var error =
                assertThrows(
                        AiFailure.class,
                        () ->
                                workflow(ai)
                                        .execute(
                                                null,
                                                com.miroir.application.shared.input
                                                        .SnapshotInputReaders
                                                        .readOutfitRecommendationCommand(request)));
        assertEquals(400, error.status());
        assertEquals(0, ai.generations.get());
    }

    @Test
    void piapiInternalFailureNeverConsumesTryOnUsage() {
        store.insert("billing_cycles", m("id", "cycle", "usedTryOns", 0, "tryOnQuota", 60));
        store.insert(
                "billing_tryon_tasks",
                m("taskId", "failed-task", "cycleId", "cycle", "settledCount", 0));
        TryOnGateway gateway =
                new TryOnGateway() {

                    public Map<String, Object> create(
                            String type, int batch, Map<String, Object> images) {
                        throw new UnsupportedOperationException();
                    }

                    public Map<String, Object> status(String id) {
                        return m(
                                "data",
                                m(
                                        "task_id",
                                        id,
                                        "status",
                                        "failed",
                                        "error",
                                        m("code", 10000, "message", "Internal error.")));
                    }
                };
        var billing =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new BillingSupport(
                                new NotificationSupport(
                                        new com.miroir.infrastructure.mongo.notification
                                                .MongoNotificationRepository(store),
                                        new com.miroir.infrastructure.mongo.notification
                                                .MongoNotificationRepository(store)),
                                com.miroir.infrastructure.mongo.billing.MongoBillingServices
                                        .commands(store),
                                new com.miroir.infrastructure.mongo.billing.MongoBillingQueries(
                                        store)));
        var tryOn =
                new TryOnSupport(
                        store,
                        null,
                        null,
                        gateway,
                        new CatalogSupport(store),
                        billing,
                        new com.miroir.infrastructure.mongo.billing.MongoTryOnTaskOutcomeAdapter(
                                store),
                        new com.miroir.infrastructure.mongo.reporting
                                .MongoAnalyticsProjectionAdapter(store));
        var result = tryOn.status("failed-task");
        assertEquals(false, result.get("success"));
        assertEquals(10000, number(result.get("providerErrorCode")));
        assertTrue(text(result, "errorMessage").contains("PiAPI 10000"));
        tryOn.reconcile("failed-task", now());
        assertEquals(0, number(store.one("billing_cycles", m("id", "cycle")).get("usedTryOns")));
        assertEquals(
                0,
                number(
                        store.one("billing_tryon_tasks", m("taskId", "failed-task"))
                                .get("settledCount")));
        assertEquals(0, store.count("billing_entries", m()));
    }
}
