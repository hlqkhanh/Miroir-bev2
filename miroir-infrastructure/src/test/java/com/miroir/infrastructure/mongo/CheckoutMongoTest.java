package com.miroir.infrastructure.mongo;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.catalog.*;
import com.miroir.application.commerce.*;
import com.miroir.application.commerce.usecase.*;
import com.miroir.application.identity.*;
import com.miroir.application.notification.*;
import com.miroir.application.shared.*;
import com.miroir.application.shipping.*;
import com.miroir.infrastructure.json.*;
import com.miroir.infrastructure.security.*;
import com.miroir.infrastructure.shipping.*;
import com.mongodb.client.*;
import com.mongodb.client.model.*;

import org.bson.Document;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.*;
import java.util.concurrent.*;

@EnabledIfEnvironmentVariable(
        named = "MIROIR_TEST_MONGO_URI",
        matches = "mongodb://(127\\.0\\.0\\.1|localhost):.*")
class CheckoutMongoTest {

    private MongoStore store;

    private MongoClient client;

    private String dbName;

    private CheckoutUseCase checkout;

    private OrderSupport orders;

    private String uri;

    @BeforeEach
    void seed() {
        uri = System.getenv("MIROIR_TEST_MONGO_URI");
        dbName = "miroir_java_test_" + UUID.randomUUID().toString().replace("-", "");
        store =
                com.miroir.infrastructure.mongo.TestTransactions.fixture(
                        new MongoStore(uri, dbName));
        client = MongoClients.create(uri);
        assertEquals(
                "rs0",
                client.getDatabase("admin")
                        .runCommand(new Document("hello", 1))
                        .getString("setName"));
        client.getDatabase(dbName)
                .getCollection("checkout_batches")
                .createIndex(
                        new Document("userId", 1).append("idempotencyKey", 1),
                        new IndexOptions().unique(true));
        Date now = now();
        store.insert(
                "users",
                m(
                        "id",
                        "u",
                        "status",
                        "active",
                        "welcomeOffer",
                        m("status", "available", "percent", 50)));
        store.insert(
                "shop_owners",
                m(
                        "id",
                        "owner",
                        "status",
                        "active",
                        "subscription",
                        m(
                                "planCode",
                                "GROWTH",
                                "status",
                                "active",
                                "expiresAt",
                                new Date(now.getTime() + 86400000),
                                "cycleId",
                                "cycle")));
        store.insert(
                "shops", m("id", "s", "ownerId", "owner", "name", "Test Shop", "status", "active"));
        store.insert(
                "products",
                m(
                        "id",
                        "p",
                        "shopId",
                        "s",
                        "name",
                        "Test Shirt",
                        "status",
                        "published",
                        "availability",
                        "in_stock",
                        "price",
                        200000,
                        "variants",
                        List.of(
                                m(
                                        "id",
                                        "v",
                                        "sku",
                                        "TEST-M",
                                        "active",
                                        true,
                                        "stockQuantity",
                                        3,
                                        "costPrice",
                                        100000))));
        store.insert(
                "user_addresses",
                m(
                        "id",
                        "a",
                        "userId",
                        "u",
                        "recipientName",
                        "Customer",
                        "phone",
                        "0901234567",
                        "addressVersion",
                        "v2",
                        "provinceCode",
                        "1",
                        "wardCode",
                        "4",
                        "carrierLegacyWardCode",
                        "4",
                        "addressLine",
                        "Test 123",
                        "fullAddress",
                        "Test 123"));
        checkout = workflow(store);
        var security = new JwtSecurityAdapter("test-secret", null, 3600, 3600);
        orders =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new OrderSupport(
                                new IdentitySupport(
                                        new com.miroir.infrastructure.mongo.identity
                                                .MongoIdentityQueries(
                                                com.miroir.infrastructure.mongo.TestTransactions
                                                        .template()),
                                        security,
                                        new com.miroir.infrastructure.mongo.identity
                                                .MongoAccountRepository(
                                                com.miroir.infrastructure.mongo.TestTransactions
                                                        .template()),
                                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                                new com.miroir.application.identity.usecase
                                                        .RegisterAccountUseCase(
                                                        new com.miroir.infrastructure.mongo.identity
                                                                .MongoAccountRepository(
                                                                com.miroir.infrastructure.mongo
                                                                        .TestTransactions
                                                                        .template()),
                                                        security)),
                                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                                new com.miroir.application.identity.usecase
                                                        .UpdateAccountProfileUseCase(
                                                        new com.miroir.infrastructure.mongo.identity
                                                                .MongoAccountRepository(
                                                                com.miroir.infrastructure.mongo
                                                                        .TestTransactions
                                                                        .template()),
                                                        new com.miroir.infrastructure.mongo.identity
                                                                .MongoAccountRepository(
                                                                com.miroir.infrastructure.mongo
                                                                        .TestTransactions
                                                                        .template())))),
                                new NotificationSupport(
                                        new com.miroir.infrastructure.mongo.notification
                                                .MongoNotificationRepository(store),
                                        new com.miroir.infrastructure.mongo.notification
                                                .MongoNotificationRepository(store)),
                                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                        new OrderCommandContext(
                                                new com.miroir.infrastructure.mongo.commerce
                                                        .MongoOrderRepository(
                                                        com.miroir.infrastructure.mongo
                                                                .TestTransactions.template()),
                                                new com.miroir.infrastructure.mongo.inventory
                                                        .MongoInventoryRepository(
                                                        com.miroir.infrastructure.mongo
                                                                .TestTransactions.template()),
                                                new com.miroir.infrastructure.mongo.commerce
                                                        .MongoWelcomeOfferAdapter(store),
                                                owner ->
                                                        text(
                                                                store.one(
                                                                        "shops",
                                                                        m("ownerId", owner)),
                                                                "id"))),
                                new com.miroir.infrastructure.mongo.commerce.MongoOrderRepository(
                                        com.miroir.infrastructure.mongo.TestTransactions
                                                .template()),
                                new com.miroir.infrastructure.mongo.commerce
                                        .MongoOrderMaintenanceAdapter(store),
                                new com.miroir.infrastructure.mongo.commerce
                                        .MongoOrderEvidenceAdapter(
                                        com.miroir.infrastructure.mongo.TestTransactions
                                                .template()),
                                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                        new com.miroir.application.commerce.usecase
                                                .NotifyOverdueTransferUseCase(
                                                new com.miroir.infrastructure.mongo.commerce
                                                        .MongoOrderMaintenanceAdapter(store),
                                                new NotificationSupport(
                                                        new com.miroir.infrastructure.mongo
                                                                .notification
                                                                .MongoNotificationRepository(store),
                                                        new com.miroir.infrastructure.mongo
                                                                .notification
                                                                .MongoNotificationRepository(
                                                                store)))),
                                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                        new com.miroir.application.commerce
                                                .ExpireAndNotifyOrderUseCase(
                                                com.miroir.infrastructure.mongo.TestTransactions
                                                        .proxy(
                                                                new OrderCommandContext(
                                                                        new com.miroir
                                                                                .infrastructure
                                                                                .mongo.commerce
                                                                                .MongoOrderRepository(
                                                                                com.miroir
                                                                                        .infrastructure
                                                                                        .mongo
                                                                                        .TestTransactions
                                                                                        .template()),
                                                                        new com.miroir
                                                                                .infrastructure
                                                                                .mongo.inventory
                                                                                .MongoInventoryRepository(
                                                                                com.miroir
                                                                                        .infrastructure
                                                                                        .mongo
                                                                                        .TestTransactions
                                                                                        .template()),
                                                                        new com.miroir
                                                                                .infrastructure
                                                                                .mongo.commerce
                                                                                .MongoWelcomeOfferAdapter(
                                                                                store),
                                                                        owner ->
                                                                                text(
                                                                                        store.one(
                                                                                                "shops",
                                                                                                m(
                                                                                                        "ownerId",
                                                                                                        owner)),
                                                                                        "id"))),
                                                new NotificationSupport(
                                                        new com.miroir.infrastructure.mongo
                                                                .notification
                                                                .MongoNotificationRepository(store),
                                                        new com.miroir.infrastructure.mongo
                                                                .notification
                                                                .MongoNotificationRepository(
                                                                store))))));
    }

    private CheckoutUseCase workflow(
            Store storage, org.springframework.data.mongodb.core.MongoTemplate orderMongo) {
        var catalog = new CatalogSupport(storage);
        return com.miroir.infrastructure.mongo.TestTransactions.proxy(
                new CheckoutUseCase(
                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                new CartSupport(
                                        new com.miroir.infrastructure.mongo.commerce
                                                .MongoCartReadAdapter(
                                                com.miroir.infrastructure.mongo.TestTransactions
                                                        .template(),
                                                catalog),
                                        new com.miroir.infrastructure.mongo.commerce
                                                .MongoCartRepository(
                                                com.miroir.infrastructure.mongo.TestTransactions
                                                        .template()),
                                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                                new com.miroir.application.commerce.usecase
                                                        .AddCartItemUseCase(
                                                        new com.miroir.infrastructure.mongo.commerce
                                                                .MongoCartRepository(
                                                                com.miroir.infrastructure.mongo
                                                                        .TestTransactions
                                                                        .template()),
                                                        new com.miroir.infrastructure.mongo
                                                                .inventory.MongoInventoryRepository(
                                                                com.miroir.infrastructure.mongo
                                                                        .TestTransactions
                                                                        .template()),
                                                        shopId ->
                                                                new com.miroir.application.catalog
                                                                                .CatalogSupport(
                                                                                storage)
                                                                        .eligibleShops().stream()
                                                                                .anyMatch(
                                                                                        shop ->
                                                                                                java
                                                                                                        .util
                                                                                                        .Objects
                                                                                                        .equals(
                                                                                                                shopId,
                                                                                                                shop
                                                                                                                        .get(
                                                                                                                                "id"))))),
                                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                                new com.miroir.application.commerce.usecase
                                                        .ChangeCartItemUseCase(
                                                        new com.miroir.infrastructure.mongo.commerce
                                                                .MongoCartRepository(
                                                                com.miroir.infrastructure.mongo
                                                                        .TestTransactions
                                                                        .template()),
                                                        new com.miroir.infrastructure.mongo
                                                                .inventory.MongoInventoryRepository(
                                                                com.miroir.infrastructure.mongo
                                                                        .TestTransactions
                                                                        .template()))))),
                        new AddressSupport(
                                storage,
                                new StaticLocationsAdapter(new JacksonJsonAdapter()),
                                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                        new com.miroir.application.shipping.AddressCommands(
                                                new com.miroir.infrastructure.mongo.shipping
                                                        .MongoAddressBookRepository(storage),
                                                new com.miroir.infrastructure.mongo.shipping
                                                        .MongoAddressBookRepository(storage)))),
                        new DefaultShippingSupport(storage),
                        new NotificationSupport(
                                new com.miroir.infrastructure.mongo.notification
                                        .MongoNotificationRepository(storage),
                                new com.miroir.infrastructure.mongo.notification
                                        .MongoNotificationRepository(storage)),
                        new com.miroir.infrastructure.mongo.inventory.MongoInventoryRepository(
                                com.miroir.infrastructure.mongo.TestTransactions.template()),
                        new com.miroir.infrastructure.mongo.commerce.MongoCartRepository(
                                com.miroir.infrastructure.mongo.TestTransactions.template()),
                        new com.miroir.infrastructure.mongo.commerce.MongoOrderRepository(
                                orderMongo),
                        new com.miroir.infrastructure.mongo.commerce.MongoCheckoutAdapter(storage),
                        new com.miroir.infrastructure.mongo.commerce.MongoCheckoutAdapter(storage),
                        new com.miroir.infrastructure.mongo.commerce.MongoCheckoutAdapter(storage),
                        new com.miroir.infrastructure.mongo.commerce.MongoWelcomeOfferAdapter(
                                storage)));
    }

    private com.miroir.application.commerce.command.CheckoutCommand command(String key) {
        return new com.miroir.application.commerce.command.CheckoutCommand(
                "u",
                key,
                "a",
                true,
                "v2",
                "",
                "",
                false,
                false,
                null,
                List.of(
                        new com.miroir.application.commerce.command.CheckoutCommand.BuyNowItem(
                                "p",
                                "v",
                                com.miroir.application.commerce.command.CheckoutCommand.Quantity.of(
                                        1))),
                Map.of(),
                Map.of());
    }

    private long stock() {
        return number(
                docs(store.one("products", m("id", "p")).get("variants"))
                        .getFirst()
                        .get("stockQuantity"));
    }

    @AfterEach
    void cleanup() {
        if (store != null) store.close();
        if (client != null) {
            assertTrue(dbName.startsWith("miroir_java_test_"));
            client.getDatabase(dbName).drop();
            client.close();
        }
    }

    @Test
    void checkoutAndCancellationAreAtomicAndIdempotent() {
        var created = checkout.execute(command("one"));
        assertEquals(1, created.size());
        assertEquals(2, stock());
        assertEquals(110000L, number(created.getFirst().get("total")));
        assertEquals("redeemed", at(store.one("users", m("id", "u")), "welcomeOffer.status"));
        assertEquals(
                created.getFirst().get("id"),
                checkout.execute(command("one")).getFirst().get("id"));
        assertEquals(2, stock());
        orders.cancel("u", text(created.getFirst(), "id"), "test cancellation");
        assertEquals(3, stock());
        assertEquals("available", at(store.one("users", m("id", "u")), "welcomeOffer.status"));
        assertThrows(
                ApiFailure.class,
                () -> orders.cancel("u", text(created.getFirst(), "id"), "again"));
        assertEquals(3, stock());
    }

    @Test
    void insertOrderFailureRollsBackStockClaimAndCheckoutBatch() {
        assertThrows(
                IllegalStateException.class,
                () ->
                        workflow(store, TestTransactions.rejectInserts("orders"))
                                .execute(command("fail")));
        assertEquals(3, stock());
        assertEquals(0, store.count("orders", m()));
        assertEquals(0, store.count("checkout_batches", m()));
        assertEquals("available", at(store.one("users", m("id", "u")), "welcomeOffer.status"));
    }

    @Test
    void typedRefundEvidencePreservesLegacyDetailsAndExplicitNullProof() {
        store.insert(
                "orders",
                m(
                        "id",
                        "refund-evidence",
                        "refund",
                        m(
                                "amount",
                                90000,
                                "requestedAt",
                                new Date(1),
                                "extension",
                                m("keep", true))));
        var adapter =
                new com.miroir.infrastructure.mongo.commerce.MongoOrderEvidenceAdapter(
                        store.template());
        var response =
                adapter.refundProof(
                        "refund-evidence",
                        new com.miroir.application.commerce.OrderEvidencePort.RefundProof(
                                "Refund settled", null, "owner", java.time.Instant.now()));
        assertEquals(90000, response.get("amount"));
        assertEquals(true, at(response, "extension.keep"));
        assertTrue(response.containsKey("proof"));
        assertNull(response.get("proof"));
        var stored = obj(store.one("orders", m("id", "refund-evidence")).get("refund"));
        assertEquals(response, stored);
    }

    @Test
    void concurrentCheckoutsCannotOversell() throws Exception {
        store.update(
                "products",
                m("id", "p"),
                m("$set", m("variants.0.stockQuantity", 1)),
                false,
                false);
        store.update(
                "users",
                m("id", "u"),
                m("$set", m("welcomeOffer.status", "redeemed")),
                false,
                false);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Boolean>> work = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                String key = "race-" + i;
                work.add(
                        () -> {
                            try {
                                checkout.execute(command(key));
                                return true;
                            } catch (ApiFailure e) {
                                assertEquals(409, e.status());
                                return false;
                            }
                        });
            }
            long success = 0;
            for (var result : pool.invokeAll(work)) if (result.get()) success++;
            assertEquals(1, success);
            assertEquals(0, stock());
            assertEquals(1, store.count("orders", m()));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void bsonIdentityAndUnknownFieldsSurviveTargetedWrites() {
        store.update(
                "users",
                m("id", "u"),
                m("$set", m("unknownLegacyField", m("keep", true))),
                false,
                false);
        var before = store.one("users", m("id", "u"));
        store.update("users", m("id", "u"), m("$set", m("name", "changed")), false, false);
        var after = store.one("users", m("id", "u"));
        assertEquals(before.get("_id"), after.get("_id"));
        assertEquals(true, at(after, "unknownLegacyField.keep"));
        assertFalse(after.containsKey("_class"));
    }

    @Test
    void accountMediaCleanupRetainsReferencedAssetsAndRetriesFailures() {
        var deleted = new ArrayList<String>();
        com.miroir.application.media.MediaPort media =
                new com.miroir.application.media.MediaPort() {

                    public com.miroir.application.media.UploadedMedia upload(
                            UseCaseRequest.Upload file) {
                        throw new UnsupportedOperationException();
                    }

                    public void delete(String publicId) {
                        if (publicId.equals("fail"))
                            throw new IllegalStateException("provider unavailable");
                        deleted.add(publicId);
                    }
                };
        store.insert(
                "orders",
                m(
                        "id",
                        "historical",
                        "items",
                        List.of(m("imageUrl", "https://images.invalid/retained"))));
        for (String id : List.of("retained", "free", "fail"))
            store.insert(
                    "account_media_deletions",
                    m(
                            "id",
                            id,
                            "publicId",
                            id,
                            "url",
                            "https://images.invalid/" + id,
                            "status",
                            "pending",
                            "attempts",
                            0,
                            "nextAttemptAt",
                            new Date(1)));
        var cleanup =
                new com.miroir.application.identity.usecase.ProcessAccountMediaDeletionJobsUseCase(
                        new com.miroir.infrastructure.mongo.identity.MongoMediaDeletionRepository(
                                store),
                        media);
        cleanup.execute();
        assertEquals(List.of("free"), deleted);
        assertNull(store.one("account_media_deletions", m("id", "free")));
        var retained = store.one("account_media_deletions", m("id", "retained"));
        assertEquals(true, retained.get("retainedReference"));
        assertEquals("pending", retained.get("status"));
        assertEquals(
                "pending", store.one("account_media_deletions", m("id", "fail")).get("status"));
        cleanup.execute();
        assertEquals(List.of("free"), deleted);
    }

    @Test
    void ownerDeletionClosesShopAndKeepsTransactionHistoryAndBsonIdentity() {
        var security = new JwtSecurityAdapter("test-secret", null, 3600, 3600);
        store.update(
                "shop_owners",
                m("id", "owner"),
                m(
                        "$set",
                        m(
                                "email",
                                "delete@test.invalid",
                                "passwordHash",
                                security.hash("Delete-2026!"))),
                false,
                false);
        store.update(
                "shops",
                m("id", "s"),
                m(
                        "$set",
                        m(
                                "privateAddress",
                                "sensitive",
                                "paymentSettings",
                                m("accountNumber", "000000"))),
                false,
                false);
        store.update(
                "products",
                m("id", "p"),
                m("$set", m("imagePublicId", "asset-p", "imageUrl", "https://images.invalid/p")),
                false,
                false);
        store.insert("orders", m("id", "retained-order", "shopId", "s"));
        Object bson = store.one("shops", m("id", "s")).get("_id");
        var rooms = new ArrayList<String>();
        var realtime =
                new com.miroir.application.conversation.RealtimePort() {

                    public void emit(String room, String event, Object payload) {}

                    public void disconnect(String room) {
                        rooms.add(room);
                    }
                };
        var deletion =
                new com.miroir.application.identity.usecase.DeleteShopOwnerAccountUseCase(
                        new com.miroir.infrastructure.mongo.identity.MongoAccountRepository(
                                com.miroir.infrastructure.mongo.TestTransactions.template()),
                        new com.miroir.infrastructure.mongo.identity
                                .MongoAccountMaintenanceRepository(store),
                        new com.miroir.infrastructure.mongo.identity.MongoMediaDeletionRepository(
                                store),
                        security,
                        realtime,
                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                new com.miroir.application.identity.usecase
                                        .CloseShopOwnerAccountUseCase(
                                        new com.miroir.infrastructure.mongo.identity
                                                .MongoAccountRepository(
                                                com.miroir.infrastructure.mongo.TestTransactions
                                                        .template()),
                                        new com.miroir.infrastructure.mongo.identity
                                                .MongoAccountMaintenanceRepository(store),
                                        new com.miroir.infrastructure.mongo.identity
                                                .MongoMediaDeletionRepository(store),
                                        security)));
        assertThrows(
                ApiFailure.class,
                () ->
                        deletion.execute(
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readOwnerDeletionCommand(
                                                m(
                                                        "email",
                                                        "delete@test.invalid",
                                                        "password",
                                                        "wrong",
                                                        "confirmation",
                                                        "DELETE"))));
        assertEquals(
                true,
                deletion.execute(
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readOwnerDeletionCommand(
                                                m(
                                                        "email",
                                                        "delete@test.invalid",
                                                        "password",
                                                        "Delete-2026!",
                                                        "confirmation",
                                                        "DELETE")))
                        .get("success"));
        assertNull(store.one("shop_owners", m("id", "owner")));
        assertEquals(0, store.count("products", m("shopId", "s")));
        var shop = store.one("shops", m("id", "s"));
        assertEquals(bson, shop.get("_id"));
        assertEquals("inactive", shop.get("status"));
        assertFalse(shop.containsKey("privateAddress"));
        assertFalse(shop.containsKey("paymentSettings"));
        assertFalse(shop.containsKey("ownerId"));
        assertNotNull(store.one("orders", m("id", "retained-order")));
        assertEquals(1, store.count("account_media_deletions", m("publicId", "asset-p")));
        assertEquals(List.of("shop:s"), rooms);
    }

    @Test
    void concurrentCartAddsDoNotLoseQuantity() throws Exception {
        store.update(
                "products",
                m("id", "p"),
                m("$set", m("variants.0.stockQuantity", 100)),
                false,
                false);
        store.insert("carts", m("id", "cart", "userId", "u", "items", List.of()));
        var cart =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new CartSupport(
                                new com.miroir.infrastructure.mongo.commerce.MongoCartReadAdapter(
                                        com.miroir.infrastructure.mongo.TestTransactions.template(),
                                        new CatalogSupport(store)),
                                new com.miroir.infrastructure.mongo.commerce.MongoCartRepository(
                                        com.miroir.infrastructure.mongo.TestTransactions
                                                .template()),
                                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                        new com.miroir.application.commerce.usecase
                                                .AddCartItemUseCase(
                                                new com.miroir.infrastructure.mongo.commerce
                                                        .MongoCartRepository(
                                                        com.miroir.infrastructure.mongo
                                                                .TestTransactions.template()),
                                                new com.miroir.infrastructure.mongo.inventory
                                                        .MongoInventoryRepository(
                                                        com.miroir.infrastructure.mongo
                                                                .TestTransactions.template()),
                                                shopId ->
                                                        new com.miroir.application.catalog
                                                                        .CatalogSupport(store)
                                                                .eligibleShops().stream()
                                                                        .anyMatch(
                                                                                shop ->
                                                                                        java.util
                                                                                                .Objects
                                                                                                .equals(
                                                                                                        shopId,
                                                                                                        shop
                                                                                                                .get(
                                                                                                                        "id"))))),
                                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                        new com.miroir.application.commerce.usecase
                                                .ChangeCartItemUseCase(
                                                new com.miroir.infrastructure.mongo.commerce
                                                        .MongoCartRepository(
                                                        com.miroir.infrastructure.mongo
                                                                .TestTransactions.template()),
                                                new com.miroir.infrastructure.mongo.inventory
                                                        .MongoInventoryRepository(
                                                        com.miroir.infrastructure.mongo
                                                                .TestTransactions.template())))));
        try (var pool = Executors.newFixedThreadPool(4)) {
            List<Callable<Map<String, Object>>> calls = new ArrayList<>();
            for (int i = 0; i < 12; i++)
                calls.add(
                        () ->
                                cart.add(
                                        "u",
                                        com.miroir.application.shared.input.SnapshotInputReaders
                                                .readCartItemCommand(
                                                        m(
                                                                "productId",
                                                                "p",
                                                                "variantId",
                                                                "v",
                                                                "quantity",
                                                                1))));
            for (var future : pool.invokeAll(calls)) future.get();
        }
        assertEquals(
                12,
                number(
                        docs(store.one("carts", m("userId", "u")).get("items"))
                                .getFirst()
                                .get("quantity")));
    }

    @Test
    void sourceIndexDefinitionsAreIdempotentAndEnforceCheckoutAndChatUniqueness() {
        store.ensureIndexes(new JacksonJsonAdapter());
        store.ensureIndexes(new JacksonJsonAdapter());
        store.insert("chat_conversations", m("userId", "u", "shopId", "s"));
        assertThrows(
                org.springframework.dao.DuplicateKeyException.class,
                () -> store.insert("chat_conversations", m("userId", "u", "shopId", "s")));
        store.insert("checkout_batches", m("userId", "u", "idempotencyKey", "once"));
        assertThrows(
                org.springframework.dao.DuplicateKeyException.class,
                () -> store.insert("checkout_batches", m("userId", "u", "idempotencyKey", "once")));
    }

    @Test
    void expiryRestoresOnceAndPendingBankVerificationIsNeverAutoCancelled() {
        var first = checkout.execute(command("expiring")).getFirst();
        store.update(
                "orders",
                m("id", first.get("id")),
                m("$set", m("expiresAt", new Date(1))),
                false,
                false);
        assertEquals(1, orders.expire());
        assertEquals(3, stock());
        assertEquals(0, orders.expire());
        assertEquals(3, stock());
        var second = checkout.execute(command("verification")).getFirst();
        store.update(
                "orders",
                m("id", second.get("id")),
                m("$set", m("expiresAt", new Date(1), "paymentStatus", "pending_verification")),
                false,
                false);
        assertEquals(0, orders.expire());
        assertEquals(
                "pending_confirmation",
                store.one("orders", m("id", second.get("id"))).get("orderStatus"));
        assertEquals(2, stock());
        assertEquals(1, store.count("notifications", m("type", "transfer_overdue")));
        orders.expire();
        assertEquals(1, store.count("notifications", m("type", "transfer_overdue")));
    }

    @Test
    void typedCartMappingPreservesBsonIdentityUnknownFieldsAndNullAddress() {
        var legacy =
                m(
                        "id",
                        "legacy-cart",
                        "userId",
                        "u",
                        "extension",
                        m("keep", true),
                        "items",
                        List.of(
                                m(
                                        "productId",
                                        "p",
                                        "variantId",
                                        "v",
                                        "quantity",
                                        2,
                                        "legacyOption",
                                        "keep")));
        store.insert("carts", legacy);
        var repository =
                new com.miroir.infrastructure.mongo.commerce.MongoCartRepository(
                        com.miroir.infrastructure.mongo.TestTransactions.template());
        var cart = repository.findByUserId("u").orElseThrow();
        cart.change("p", "v", 1, 3, java.time.Instant.now());
        cart.selectAddress(null, java.time.Instant.now());
        repository.save(cart);
        var saved = store.one("carts", m("userId", "u"));
        assertEquals(legacy.get("_id"), saved.get("_id"));
        assertEquals(true, at(saved, "extension.keep"));
        assertEquals("keep", docs(saved.get("items")).getFirst().get("legacyOption"));
        assertTrue(saved.containsKey("addressId"));
        assertNull(saved.get("addressId"));
    }

    @Test
    void repositoryRejectsAStaleOrderPaymentWithoutOverwritingTheWinner() {
        var created = checkout.execute(command("stale-aggregate")).getFirst();
        var repository =
                new com.miroir.infrastructure.mongo.commerce.MongoOrderRepository(
                        com.miroir.infrastructure.mongo.TestTransactions.template());
        var first = repository.findById(text(created, "id")).orElseThrow();
        var stale = repository.findById(first.id()).orElseThrow();
        var firstTime = java.time.Instant.parse("2026-01-01T00:00:00Z");
        first.confirmPayment(firstTime);
        repository.save(first);
        stale.confirmPayment(firstTime.plusSeconds(10));
        assertThrows(com.miroir.domain.shared.DomainViolation.class, () -> repository.save(stale));
        var saved = store.one("orders", m("id", first.id()));
        assertEquals("paid", saved.get("paymentStatus"));
        assertEquals(Date.from(firstTime), saved.get("paidAt"));
        assertEquals(created.get("_id"), saved.get("_id"));
        assertEquals(created.get("recipient"), saved.get("recipient"));
    }

    @Test
    void concurrentCreationOfTheFirstCartDoesNotLoseItemsOrCreateDuplicates() throws Exception {
        store.ensureIndexes(new JacksonJsonAdapter());
        store.update(
                "products",
                m("id", "p"),
                m("$set", m("variants.0.stockQuantity", 100)),
                false,
                false);
        var carts =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new CartSupport(
                                new com.miroir.infrastructure.mongo.commerce.MongoCartReadAdapter(
                                        com.miroir.infrastructure.mongo.TestTransactions.template(),
                                        new CatalogSupport(store)),
                                new com.miroir.infrastructure.mongo.commerce.MongoCartRepository(
                                        com.miroir.infrastructure.mongo.TestTransactions
                                                .template()),
                                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                        new com.miroir.application.commerce.usecase
                                                .AddCartItemUseCase(
                                                new com.miroir.infrastructure.mongo.commerce
                                                        .MongoCartRepository(
                                                        com.miroir.infrastructure.mongo
                                                                .TestTransactions.template()),
                                                new com.miroir.infrastructure.mongo.inventory
                                                        .MongoInventoryRepository(
                                                        com.miroir.infrastructure.mongo
                                                                .TestTransactions.template()),
                                                shopId ->
                                                        new com.miroir.application.catalog
                                                                        .CatalogSupport(store)
                                                                .eligibleShops().stream()
                                                                        .anyMatch(
                                                                                shop ->
                                                                                        java.util
                                                                                                .Objects
                                                                                                .equals(
                                                                                                        shopId,
                                                                                                        shop
                                                                                                                .get(
                                                                                                                        "id"))))),
                                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                        new com.miroir.application.commerce.usecase
                                                .ChangeCartItemUseCase(
                                                new com.miroir.infrastructure.mongo.commerce
                                                        .MongoCartRepository(
                                                        com.miroir.infrastructure.mongo
                                                                .TestTransactions.template()),
                                                new com.miroir.infrastructure.mongo.inventory
                                                        .MongoInventoryRepository(
                                                        com.miroir.infrastructure.mongo
                                                                .TestTransactions.template())))));
        try (var pool = Executors.newFixedThreadPool(4)) {
            var tasks = new ArrayList<Callable<Map<String, Object>>>();
            for (int i = 0; i < 8; i++)
                tasks.add(
                        () ->
                                carts.add(
                                        "u",
                                        com.miroir.application.shared.input.SnapshotInputReaders
                                                .readCartItemCommand(
                                                        m(
                                                                "productId",
                                                                "p",
                                                                "variantId",
                                                                "v",
                                                                "quantity",
                                                                1))));
            for (var result : pool.invokeAll(tasks)) result.get();
        }
        assertEquals(1, store.count("carts", m("userId", "u")));
        assertEquals(
                8,
                number(
                        docs(store.one("carts", m("userId", "u")).get("items"))
                                .getFirst()
                                .get("quantity")));
    }

    @Test
    void orderUseCasesEnforceOwnershipEvenWhenCalledWithoutTheHttpFacade() {
        var created = checkout.execute(command("ownership-guard")).getFirst();
        String id = text(created, "id");
        var repo =
                new com.miroir.infrastructure.mongo.commerce.MongoOrderRepository(
                        com.miroir.infrastructure.mongo.TestTransactions.template());
        var context =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new OrderCommandContext(
                                repo,
                                new com.miroir.infrastructure.mongo.inventory
                                        .MongoInventoryRepository(
                                        com.miroir.infrastructure.mongo.TestTransactions
                                                .template()),
                                new com.miroir.infrastructure.mongo.commerce
                                        .MongoWelcomeOfferAdapter(store),
                                owner -> "another-shop"));
        var customerError =
                assertThrows(
                        ApiFailure.class,
                        () ->
                                new com.miroir.application.commerce.usecase.CancelOrderUseCase(
                                                context)
                                        .execute(id, "another-user", ""));
        assertEquals(404, customerError.status());
        var ownerError =
                assertThrows(
                        ApiFailure.class,
                        () ->
                                new com.miroir.application.commerce.usecase.TransitionOrderUseCase(
                                                context)
                                        .execute(id, "another-owner", "confirmed", ""));
        assertEquals(404, ownerError.status());
        assertEquals("pending_confirmation", store.one("orders", m("id", id)).get("orderStatus"));
        assertEquals(2, stock());
    }

    private CheckoutUseCase workflow(Store storage) {
        return workflow(storage, TestTransactions.template());
    }
}
