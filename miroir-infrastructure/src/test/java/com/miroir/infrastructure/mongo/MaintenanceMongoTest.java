package com.miroir.infrastructure.mongo;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.billing.usecase.*;
import com.miroir.application.commerce.usecase.NotifyOverdueTransferUseCase;
import com.miroir.application.identity.usecase.*;
import com.miroir.application.media.MediaPort;
import com.miroir.application.notification.NotificationSupport;
import com.miroir.application.shared.*;
import com.miroir.domain.identity.model.*;
import com.miroir.infrastructure.mongo.billing.*;
import com.miroir.infrastructure.mongo.commerce.*;
import com.miroir.infrastructure.mongo.identity.*;
import com.miroir.infrastructure.security.JwtSecurityAdapter;
import com.mongodb.client.*;
import com.mongodb.client.model.IndexOptions;

import org.bson.Document;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.lang.reflect.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

@EnabledIfEnvironmentVariable(
        named = "MIROIR_TEST_MONGO_URI",
        matches = "mongodb://(127\\.0\\.0\\.1|localhost):.*")
class MaintenanceMongoTest {

    private MongoStore store;

    private MongoClient client;

    private String database;

    @BeforeEach
    void setup() {
        String uri = System.getenv("MIROIR_TEST_MONGO_URI");
        database = "miroir_java_test_maintenance_" + UUID.randomUUID().toString().replace("-", "");
        client = MongoClients.create(uri);
        store =
                com.miroir.infrastructure.mongo.TestTransactions.fixture(
                        new MongoStore(uri, database));
    }

    @AfterEach
    void cleanup() {
        if (store != null) store.close();
        if (client != null) {
            assertTrue(database.startsWith("miroir_java_test_maintenance_"));
            client.getDatabase(database).drop();
            client.close();
        }
    }

    private Store failing(String method, String collection) {
        return (Store)
                Proxy.newProxyInstance(
                        Store.class.getClassLoader(),
                        new Class<?>[] {Store.class},
                        (proxy, called, args) -> {
                            if (called.getName().equals(method)
                                    && args != null
                                    && collection.equals(args[0]))
                                throw new IllegalStateException(
                                        "Injected maintenance persistence failure");
                            try {
                                return called.invoke(store, args);
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                        });
    }

    private void parallel(Runnable first, Runnable second) throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var tasks =
                    List.of(
                            pool.submit(
                                    () -> {
                                        start.await();
                                        first.run();
                                        return null;
                                    }),
                            pool.submit(
                                    () -> {
                                        start.await();
                                        second.run();
                                        return null;
                                    }));
            start.countDown();
            for (var task : tasks) task.get(20, TimeUnit.SECONDS);
        }
    }

    @Test
    void aStaleMediaWorkerCannotCompleteOrRescheduleANewerLease() {
        var jobs = new MongoMediaDeletionRepository(store);
        var now = Instant.now();
        jobs.enqueue(MediaDeletionJob.pending("j", new MediaAsset("asset", "url"), now));
        var first = jobs.due(now, 25).getFirst();
        assertTrue(first.claim(now));
        assertTrue(jobs.claim(first, now));
        var later = now.plus(Duration.ofMinutes(5));
        var second = jobs.due(later, 25).getFirst();
        assertTrue(second.claim(later));
        assertTrue(jobs.claim(second, later));
        assertFalse(jobs.ownsLease(first, later));
        first.complete();
        assertFalse(jobs.saveOutcome(first));
        assertNotNull(store.one("account_media_deletions", m("id", "j")));
        second.retry(later);
        assertTrue(jobs.saveOutcome(second));
        assertEquals(2, number(store.one("account_media_deletions", m("id", "j")).get("attempts")));
    }

    @Test
    void twoCleanupWorkersOnlyDeleteOneClaimedAsset() throws Exception {
        var jobs = new MongoMediaDeletionRepository(store);
        jobs.enqueue(
                MediaDeletionJob.pending(
                        "j", new MediaAsset("asset", "url"), Instant.now().minusSeconds(1)));
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var media =
                new MediaPort() {

                    public com.miroir.application.media.UploadedMedia upload(
                            UseCaseRequest.Upload file) {
                        throw new AssertionError();
                    }

                    public void delete(String id) {
                        calls.incrementAndGet();
                    }
                };
        var worker = new ProcessAccountMediaDeletionJobsUseCase(jobs, media);
        parallel(worker::execute, worker::execute);
        assertEquals(1, calls.get());
        assertEquals(0, store.count("account_media_deletions", m()));
    }

    @Test
    void adminSeedPreservesIdentityUnknownFieldsAndCreationTime() {
        var security = new JwtSecurityAdapter("maintenance-test-secret", null, 3600, 3600);
        var seed =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new SeedAdminUserUseCase(
                                new MongoAccountRepository(
                                        com.miroir.infrastructure.mongo.TestTransactions
                                                .template()),
                                security));
        var created = seed.execute(" ADMIN@example.test ", "first-password", null);
        var first = store.one("admin_users", m("id", created.get("id")));
        store.update(
                "admin_users",
                m("id", created.get("id")),
                m("$set", m("custom", true, "status", "inactive")),
                false,
                false);
        var updated = seed.execute("admin@example.test", "second-password", " Renamed ");
        var row = store.one("admin_users", m("id", created.get("id")));
        assertEquals(first.get("_id"), row.get("_id"));
        assertEquals(first.get("createdAt"), row.get("createdAt"));
        assertEquals(true, row.get("custom"));
        assertEquals("active", row.get("status"));
        assertEquals("Renamed", updated.get("name"));
        assertTrue(security.matches("second-password", text(row, "passwordHash")));
        assertFalse(row.containsKey("profile"));
        assertEquals(1, store.count("admin_users", m()));
    }

    private void legacyOwner() {
        store.insert(
                "shop_owners",
                m(
                        "id",
                        "owner",
                        "customRoot",
                        true,
                        "subscription",
                        m(
                                "planCode",
                                "SHOP_OWNER_MONTHLY",
                                "status",
                                "active",
                                "expiresAt",
                                Date.from(Instant.now().plus(Duration.ofDays(14))),
                                "customSnapshot",
                                true)));
        client.getDatabase(database)
                .getCollection("billing_cycles")
                .createIndex(new Document("id", 1), new IndexOptions().unique(true));
    }

    @Test
    void concurrentLegacyMigrationCreatesOneCycleAndPreservesSnapshots() throws Exception {
        legacyOwner();
        var migrate =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new MigrateLegacySubscriptionUseCase(
                                new MongoSubscriptionRepository(store)));
        parallel(() -> migrate.execute("owner"), () -> migrate.execute("owner"));
        var owner = store.one("shop_owners", m("id", "owner"));
        assertEquals("GROWTH", at(owner, "subscription.planCode"));
        assertEquals(true, at(owner, "subscription.customSnapshot"));
        assertEquals(true, owner.get("customRoot"));
        assertEquals(28, number(at(owner, "subscription.tryOnQuota")));
        assertEquals(1, store.count("billing_cycles", m()));
        migrate.execute("owner");
        assertEquals(1, store.count("billing_cycles", m()));
    }

    @Test
    void migrationFailureRollsBackTheCycleAsWellAsTheSubscription() {
        legacyOwner();
        var broken = failing("update", "shop_owners");
        var migrate =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new MigrateLegacySubscriptionUseCase(
                                new MongoSubscriptionRepository(broken)));
        assertThrows(IllegalStateException.class, () -> migrate.execute("owner"));
        assertEquals(
                "SHOP_OWNER_MONTHLY",
                at(store.one("shop_owners", m("id", "owner")), "subscription.planCode"));
        assertEquals(0, store.count("billing_cycles", m()));
    }

    private void overdueOrder() {
        store.insert("shops", m("id", "shop", "ownerId", "owner"));
        store.insert(
                "orders",
                m(
                        "id",
                        "order",
                        "shopId",
                        "shop",
                        "orderCode",
                        "CODE",
                        "orderStatus",
                        "pending_confirmation",
                        "paymentStatus",
                        "pending_verification",
                        "expiresAt",
                        Date.from(Instant.now().minusSeconds(10))));
    }

    @Test
    void simultaneousOverdueSweepsNotifyOnceAndIgnoreChangedOrders() throws Exception {
        overdueOrder();
        var notice =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new NotifyOverdueTransferUseCase(
                                new MongoOrderMaintenanceAdapter(store),
                                new NotificationSupport(
                                        new com.miroir.infrastructure.mongo.notification
                                                .MongoNotificationRepository(store),
                                        new com.miroir.infrastructure.mongo.notification
                                                .MongoNotificationRepository(store))));
        parallel(
                () -> notice.execute("order", Instant.now()),
                () -> notice.execute("order", Instant.now()));
        assertEquals(1, store.count("notifications", m("type", "transfer_overdue")));
        store.update(
                "orders",
                m("id", "order"),
                m(
                        "$set",
                        m("orderStatus", "delivered"),
                        "$unset",
                        m("transferOverdueNotifiedAt", "")),
                false,
                false);
        notice.execute("order", Instant.now());
        assertEquals(1, store.count("notifications", m()));
    }

    @Test
    void notificationFailureDoesNotLeaveTheOrderMarkedAsNotified() {
        overdueOrder();
        var broken = failing("insert", "notifications");
        var notice =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new NotifyOverdueTransferUseCase(
                                new MongoOrderMaintenanceAdapter(broken),
                                new NotificationSupport(
                                        new com.miroir.infrastructure.mongo.notification
                                                .MongoNotificationRepository(broken),
                                        new com.miroir.infrastructure.mongo.notification
                                                .MongoNotificationRepository(broken))));
        assertThrows(IllegalStateException.class, () -> notice.execute("order", Instant.now()));
        assertNull(store.one("orders", m("id", "order")).get("transferOverdueNotifiedAt"));
        assertEquals(0, store.count("notifications", m()));
    }

    @Test
    void customerDeletionKeepsHistoricalTransactions() {
        store.insert("users", m("id", "u"));
        for (String collection : List.of("addresses", "carts", "tryon_tasks"))
            store.insert(collection, m("userId", "u"));
        for (String collection : List.of("orders", "chat_conversations", "payment_orders"))
            store.insert(collection, m("userId", "u", "marker", true));
        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new DeleteCustomerAccountUseCase(
                                new MongoAccountMaintenanceRepository(store)))
                .execute("u");
        assertNull(store.one("users", m("id", "u")));
        for (String collection : List.of("addresses", "carts", "tryon_tasks"))
            assertEquals(0, store.count(collection, m()));
        for (String collection : List.of("orders", "chat_conversations", "payment_orders"))
            assertEquals(1, store.count(collection, m("userId", "u")));
    }

    private com.miroir.application.billing.BillingSupport billing(Store storage) {
        return com.miroir.infrastructure.mongo.TestTransactions.proxy(
                new com.miroir.application.billing.BillingSupport(
                        new NotificationSupport(
                                new com.miroir.infrastructure.mongo.notification
                                        .MongoNotificationRepository(storage),
                                new com.miroir.infrastructure.mongo.notification
                                        .MongoNotificationRepository(storage)),
                        MongoBillingServices.commands(storage),
                        new com.miroir.infrastructure.mongo.billing.MongoBillingQueries(storage)));
    }

    private void refundableOrder() {
        store.insert(
                "orders",
                m(
                        "id",
                        "order",
                        "ownerIdSnapshot",
                        "owner",
                        "billingCycleIdSnapshot",
                        "cycle",
                        "orderStatus",
                        "delivered",
                        "paymentStatus",
                        "paid",
                        "subtotal",
                        200000,
                        "discountAmount",
                        50000,
                        "commissionRateSnapshot",
                        0.025,
                        "billingSyncNeededAt",
                        now()));
        store.insert(
                "order_returns",
                m("id", "return", "orderId", "order", "status", "refunded", "refundAmount", 50000));
    }

    @Test
    void refundReconciliationRollsBackCommissionIfTheMarkerCannotBeSaved() {
        refundableOrder();
        var broken = failing("update", "order_returns");
        var failingSync =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new ReconcileRefundBillingUseCase(
                                new MongoBillingMaintenanceAdapter(broken), billing(broken)));
        assertThrows(
                IllegalStateException.class, () -> failingSync.execute("return", Instant.now()));
        assertEquals(0, store.count("billing_entries", m()));
        assertNull(store.one("orders", m("id", "order")).get("billingAccruedCommission"));
        assertNull(store.one("order_returns", m("id", "return")).get("billingSyncedAt"));
        var sync =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new ReconcileRefundBillingUseCase(
                                new MongoBillingMaintenanceAdapter(store), billing(store)));
        sync.execute("return", Instant.now());
        sync.execute("return", Instant.now());
        assertNotNull(store.one("order_returns", m("id", "return")).get("billingSyncedAt"));
        assertEquals(1, store.count("billing_entries", m()));
        assertEquals(2500, number(store.one("billing_entries", m()).get("amount")));
    }

    @Test
    void billingWorkerUsesTypedCandidatesAndReconcilesRefundAndTask() {
        refundableOrder();
        store.insert("billing_tryon_tasks", m("taskId", "task", "createdAt", now()));
        var tasks = new ArrayList<String>();
        var worker =
                new RunBillingWorkerUseCase(
                        new MongoBillingMaintenanceAdapter(store),
                        billing(store),
                        (id, when) -> tasks.add(id),
                        new NotificationSupport(
                                new com.miroir.infrastructure.mongo.notification
                                        .MongoNotificationRepository(store),
                                new com.miroir.infrastructure.mongo.notification
                                        .MongoNotificationRepository(store)),
                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                new com.miroir.application.billing.usecase
                                        .ReconcileRefundBillingUseCase(
                                        new MongoBillingMaintenanceAdapter(store), billing(store))),
                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                new com.miroir.application.billing.usecase
                                        .BillingMaintenanceTransactions(
                                        billing(store),
                                        new NotificationSupport(
                                                new com.miroir.infrastructure.mongo.notification
                                                        .MongoNotificationRepository(store),
                                                new com.miroir.infrastructure.mongo.notification
                                                        .MongoNotificationRepository(store)))));
        worker.execute();
        assertEquals(List.of("task"), tasks);
        assertNotNull(store.one("order_returns", m("id", "return")).get("billingSyncedAt"));
        assertEquals(
                2500,
                store.find("billing_entries", m(), m(), 0, 0).stream()
                        .mapToLong(e -> number(e.get("amount")))
                        .sum());
    }

    @Test
    void ownerDeletionFailureRollsBackCatalogClosureAndMediaJobs() {
        var security = new JwtSecurityAdapter("maintenance-test-secret", null, 3600, 3600);
        store.insert(
                "shop_owners",
                m(
                        "id",
                        "owner",
                        "email",
                        "owner@example.test",
                        "passwordHash",
                        security.hash("password123")));
        store.insert(
                "shops",
                m("id", "shop", "ownerId", "owner", "name", "Original", "slug", "original"));
        store.insert("products", m("id", "product", "shopId", "shop", "imagePublicId", "asset"));
        var broken = failing("update", "shops");
        var disconnected = new ArrayList<String>();
        var realtime =
                new com.miroir.application.conversation.RealtimePort() {

                    public void emit(String room, String event, Object payload) {}

                    public void disconnect(String room) {
                        disconnected.add(room);
                    }
                };
        var deletion =
                new DeleteShopOwnerAccountUseCase(
                        new MongoAccountRepository(
                                com.miroir.infrastructure.mongo.TestTransactions.template()),
                        new MongoAccountMaintenanceRepository(broken),
                        new MongoMediaDeletionRepository(broken),
                        security,
                        realtime,
                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                new com.miroir.application.identity.usecase
                                        .CloseShopOwnerAccountUseCase(
                                        new MongoAccountRepository(
                                                com.miroir.infrastructure.mongo.TestTransactions
                                                        .template()),
                                        new MongoAccountMaintenanceRepository(broken),
                                        new MongoMediaDeletionRepository(broken),
                                        security)));
        assertThrows(
                IllegalStateException.class,
                () ->
                        deletion.execute(
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readOwnerDeletionCommand(
                                                m(
                                                        "email",
                                                        "owner@example.test",
                                                        "password",
                                                        "password123",
                                                        "confirmation",
                                                        "DELETE"))));
        assertNotNull(store.one("shop_owners", m("id", "owner")));
        assertEquals("Original", store.one("shops", m("id", "shop")).get("name"));
        assertEquals(1, store.count("products", m()));
        assertEquals(0, store.count("account_media_deletions", m()));
        assertTrue(disconnected.isEmpty());
    }

    @Test
    void strategyWorkerSkipsExistingReportsAndContinuesAfterAMissingOwner() {
        var candidates =
                List.of(
                        new com.miroir.domain.reporting.StrategyReportSchedule(
                                "missing", "c1", "GROWTH", "open", false),
                        new com.miroir.domain.reporting.StrategyReportSchedule(
                                "existing", "c2", "GROWTH", "open", true),
                        new com.miroir.domain.reporting.StrategyReportSchedule(
                                "ready", "c3", "GROWTH", "open", false));
        var generated = new ArrayList<String>();
        new com.miroir.application.reporting.usecase.RunStrategyReportsUseCase(
                        () -> candidates,
                        (owner, cycle) -> {
                            if ("missing".equals(owner)) throw new ApiFailure(404, "Not found");
                            generated.add(owner);
                        })
                .execute();
        assertEquals(List.of("ready"), generated);
    }
}
