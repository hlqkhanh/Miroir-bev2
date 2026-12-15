package com.miroir.infrastructure.mongo;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.catalog.*;
import com.miroir.application.media.MediaPort;
import com.miroir.application.shared.UseCaseRequest.Upload;
import com.miroir.infrastructure.catalog.PoiWorkbookAdapter;
import com.miroir.infrastructure.mongo.catalog.MongoProductRepository;
import com.mongodb.client.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.*;

@EnabledIfEnvironmentVariable(
        named = "MIROIR_TEST_MONGO_URI",
        matches = "mongodb://(127\\.0\\.0\\.1|localhost):.*")
class ProductImportMongoTest {

    private MongoStore store;

    private MongoClient client;

    private String database;

    private ProductImportSupport imports;

    private PoiWorkbookAdapter workbook;

    @BeforeEach
    void setup() {
        String uri = System.getenv("MIROIR_TEST_MONGO_URI");
        database = "miroir_java_test_import_" + UUID.randomUUID().toString().replace("-", "");
        client = MongoClients.create(uri);
        store =
                com.miroir.infrastructure.mongo.TestTransactions.fixture(
                        new MongoStore(uri, database));
        workbook = new PoiWorkbookAdapter();
        var repository =
                new MongoProductRepository(
                        store, com.miroir.infrastructure.mongo.TestTransactions.template());
        imports =
                new ProductImportSupport(
                        store,
                        workbook,
                        new MediaPort() {

                            public com.miroir.application.media.UploadedMedia upload(Upload file) {
                                throw new AssertionError(
                                        "This fixture must not call a media provider");
                            }

                            public void delete(String id) {
                                throw new AssertionError("No provider deletion expected");
                            }
                        },
                        new CatalogSupport(store),
                        repository,
                        ExtendedDomainServices.jobs(store),
                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                new com.miroir.application.catalog.usecase.SaveProductUseCase(
                                        new com.miroir.infrastructure.mongo.catalog
                                                .MongoProductRepository(
                                                store,
                                                com.miroir.infrastructure.mongo.TestTransactions
                                                        .template()),
                                        new com.miroir.infrastructure.mongo.catalog
                                                .MongoProductRepository(
                                                store,
                                                com.miroir.infrastructure.mongo.TestTransactions
                                                        .template()))),
                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                new com.miroir.application.catalog.ImportProductRowUseCase(
                                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                                new com.miroir.application.catalog.usecase
                                                        .SaveProductUseCase(
                                                        new com.miroir.infrastructure.mongo.catalog
                                                                .MongoProductRepository(
                                                                store,
                                                                com.miroir.infrastructure.mongo
                                                                        .TestTransactions
                                                                        .template()),
                                                        new com.miroir.infrastructure.mongo.catalog
                                                                .MongoProductRepository(
                                                                store,
                                                                com.miroir.infrastructure.mongo
                                                                        .TestTransactions
                                                                        .template()))),
                                        repository)));
        store.insert("shops", m("id", "shop", "ownerId", "owner", "status", "active"));
    }

    @AfterEach
    void cleanup() {
        if (store != null) store.close();
        if (client != null) {
            assertTrue(database.startsWith("miroir_java_test_import_"));
            client.getDatabase(database).drop();
            client.close();
        }
    }

    private Map<String, Object> run(List<WorkbookPort.Sheet> sheets) {
        return imports.importFile(
                "owner",
                new Upload(
                        "file",
                        "products.xlsx",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        workbook.write(sheets)));
    }

    private WorkbookPort.Sheet products(double price) {
        return new WorkbookPort.Sheet(
                "Products",
                ProductImportSupport.COLUMNS,
                List.of(
                        m(
                                "id",
                                "product",
                                "name",
                                "Imported shirt",
                                "description",
                                "A test shirt",
                                "price",
                                price,
                                "availability",
                                "in_stock",
                                "colors",
                                "blue",
                                "sizes",
                                "M")),
                List.of());
    }

    @Test
    void excelCreationAndUpdatesPreserveDecimalPricesAndStoredSnapshots() {
        var result = run(List.of(products(120000.75)));
        assertEquals("completed", result.get("status"), result.toString());
        var first = store.one("products", m("id", "product"));
        assertEquals(120000.75, ((Number) first.get("price")).doubleValue());
        assertEquals("draft", first.get("status"));
        assertTrue(first.containsKey("embeddingTextHash"));
        assertNull(first.get("embeddingTextHash"));
        store.update(
                "products",
                m("id", "product"),
                m(
                        "$set",
                        m(
                                "customSnapshot",
                                m("keep", true),
                                "variants",
                                List.of(
                                        m(
                                                "id",
                                                "v",
                                                "sku",
                                                "SKU",
                                                "stockQuantity",
                                                3,
                                                "active",
                                                true,
                                                "costPrice",
                                                100)))),
                false,
                false);
        var costs =
                new WorkbookPort.Sheet(
                        "VariantCosts",
                        ProductImportSupport.COST,
                        List.of(m("productId", "product", "sku", "SKU", "costPrice", 70000)),
                        List.of());
        result = run(List.of(products(130000.25), costs));
        assertEquals("completed", result.get("status"), result.toString());
        var after = store.one("products", m("id", "product"));
        assertEquals(first.get("_id"), after.get("_id"));
        assertEquals(first.get("createdAt"), after.get("createdAt"));
        assertEquals(true, at(after, "customSnapshot.keep"));
        assertEquals(130000.25, ((Number) after.get("price")).doubleValue());
        assertEquals(70000, number(docs(after.get("variants")).getFirst().get("costPrice")));
        assertEquals(3, number(docs(after.get("variants")).getFirst().get("stockQuantity")));
    }

    @Test
    void invalidWorkbookDoesNotPartiallyCreateAProduct() {
        var result = run(List.of(products(-1)));
        assertEquals("failed", result.get("status"));
        assertEquals(0, store.count("products", m()));
        assertFalse(docs(result.get("errors")).isEmpty());
    }
}
