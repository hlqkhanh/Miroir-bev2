package com.miroir.infrastructure.mongo;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.catalog.usecase.ClearProductFieldUseCase;
import com.miroir.infrastructure.mongo.catalog.MongoProductRepository;
import com.mongodb.client.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.*;

@EnabledIfEnvironmentVariable(
        named = "MIROIR_TEST_MONGO_URI",
        matches = "mongodb://(127\\.0\\.0\\.1|localhost):.*")
class ExplicitProductRemovalMongoTest {

    private String database;

    private MongoStore store;

    private MongoClient client;

    private ClearProductFieldUseCase clear;

    @BeforeEach
    void setup() {
        String uri = System.getenv("MIROIR_TEST_MONGO_URI");
        database = "miroir_java_test_remove_" + UUID.randomUUID().toString().replace("-", "");
        client = MongoClients.create(uri);
        store =
                com.miroir.infrastructure.mongo.TestTransactions.fixture(
                        new MongoStore(uri, database));
        var repo =
                new MongoProductRepository(
                        store, com.miroir.infrastructure.mongo.TestTransactions.template());
        clear =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new ClearProductFieldUseCase(repo, repo));
        store.insert(
                "products",
                m(
                        "id",
                        "p",
                        "shopId",
                        "s",
                        "name",
                        "Shirt",
                        "price",
                        1000,
                        "status",
                        "draft",
                        "updatedAt",
                        now(),
                        "imageUrl",
                        "https://example.test/image.png",
                        "imagePublicId",
                        "asset",
                        "variants",
                        List.of(m("id", "v", "stockQuantity", 7, "costPrice", 123))));
    }

    @AfterEach
    void cleanup() {
        if (store != null) store.close();
        if (client != null) {
            assertTrue(database.startsWith("miroir_java_test_remove_"));
            client.getDatabase(database).drop();
            client.close();
        }
    }

    @Test
    void costRemovalIsExplicitAndPreservesInventory() {
        clear.execute("s", "p", "v");
        var product = store.one("products", m("id", "p"));
        var variant = docs(product.get("variants")).getFirst();
        assertNull(variant.get("costPrice"));
        assertEquals(7, number(variant.get("stockQuantity")));
        assertNotNull(product.get("imageUrl"));
        assertDoesNotThrow(() -> clear.execute("s", "p", "v"));
    }

    @Test
    void missingVariantRollsBackAggregateWrite() {
        var before = store.one("products", m("id", "p"));
        assertThrows(RuntimeException.class, () -> clear.execute("s", "p", "missing"));
        assertEquals(before, store.one("products", m("id", "p")));
    }

    @Test
    void imageRemovalKeepsVariantsAndRejectsOtherShop() {
        assertThrows(RuntimeException.class, () -> clear.execute("other", "p", null));
        var product = clear.execute("s", "p", null);
        assertEquals("", product.get("imageUrl"));
        assertEquals("", product.get("imagePublicId"));
        assertEquals(123, number(docs(product.get("variants")).getFirst().get("costPrice")));
    }
}
