package com.miroir.infrastructure.mongo;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.billing.*;
import com.miroir.application.notification.NotificationSupport;
import com.miroir.application.shared.ApiFailure;
import com.miroir.domain.billing.BillingPolicy;
import com.mongodb.client.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.*;
import java.util.concurrent.*;

@EnabledIfEnvironmentVariable(
        named = "MIROIR_TEST_MONGO_URI",
        matches = "mongodb://(127\\.0\\.0\\.1|localhost):.*")
class BillingMongoTest {

    private MongoStore store;

    private MongoClient client;

    private String name;

    private BillingSupport billing;

    @BeforeEach
    void seed() {
        String uri = System.getenv("MIROIR_TEST_MONGO_URI");
        name = "miroir_java_test_" + UUID.randomUUID().toString().replace("-", "");
        store = com.miroir.infrastructure.mongo.TestTransactions.fixture(new MongoStore(uri, name));
        client = MongoClients.create(uri);
        billing =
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
        store.insert("shop_owners", m("id", "owner", "status", "active"));
    }

    @AfterEach
    void cleanup() {
        store.close();
        assertTrue(name.startsWith("miroir_java_test_"));
        client.getDatabase(name).drop();
        client.close();
    }

    private Map<String, Object> payment(String id, Object previous) {
        var p =
                m(
                        "id",
                        id,
                        "orderCode",
                        (long) id.hashCode(),
                        "accountId",
                        "owner",
                        "planCode",
                        "STARTER_A",
                        "planSnapshot",
                        BillingPolicy.plan("STARTER_A"),
                        "previousCycleId",
                        previous,
                        "amount",
                        99000,
                        "quote",
                        m("remainingCredit", 0),
                        "status",
                        "pending");
        store.insert("payment_orders", p);
        return p;
    }

    @Test
    void activationIsIdempotentAndRenewalKeepsCurrentCycle() {
        var p = payment("first", null);
        assertNotNull(billing.activate(text(p, "id"), m("test", true)));
        assertNull(billing.activate(text(p, "id"), m("test", true)));
        var owner = store.one("shop_owners", m("id", "owner"));
        Object cycle = at(owner, "subscription.cycleId");
        assertEquals(1, store.count("billing_cycles", m()));
        var renewal = payment("renewal", cycle);
        billing.activate(text(renewal, "id"), m());
        assertEquals(cycle, at(store.one("shop_owners", m("id", "owner")), "subscription.cycleId"));
        assertEquals(
                renewal.get("orderCode"),
                at(
                        store.one("shop_owners", m("id", "owner")),
                        "subscription.pendingRenewal.orderCode"));
        assertEquals(1, store.count("billing_cycles", m()));
    }

    @Test
    void stalePaymentRollsBackItsClaim() {
        var p = payment("stale", "nonexistent-cycle");
        assertEquals(
                409,
                assertThrows(ApiFailure.class, () -> billing.activate(text(p, "id"), m()))
                        .status());
        assertEquals("pending", store.one("payment_orders", m("id", "stale")).get("status"));
        assertEquals(0, store.count("billing_cycles", m()));
    }

    @Test
    void repeatedConcurrentSettlementChargesOnlyDelta() throws Exception {
        store.insert(
                "billing_cycles",
                m("id", "cycle", "ownerId", "owner", "usedTryOns", 29, "tryOnQuota", 30));
        store.insert(
                "billing_tryon_tasks",
                m(
                        "taskId",
                        "task",
                        "ownerId",
                        "owner",
                        "cycleId",
                        "cycle",
                        "settledCount",
                        0,
                        "overagePrice",
                        3000));
        try (var pool = Executors.newFixedThreadPool(6)) {
            List<Callable<Void>> calls = new ArrayList<>();
            for (int i = 0; i < 12; i++)
                calls.add(
                        () -> {
                            billing.settleTask("task", 3);
                            return null;
                        });
            for (var f : pool.invokeAll(calls)) f.get();
        }
        assertEquals(32, number(store.one("billing_cycles", m("id", "cycle")).get("usedTryOns")));
        assertEquals(1, store.count("billing_entries", m("referenceId", "task")));
        assertEquals(
                6000, number(store.one("billing_entries", m("referenceId", "task")).get("amount")));
        billing.settleTask("task", 4);
        assertEquals(33, number(store.one("billing_cycles", m("id", "cycle")).get("usedTryOns")));
        assertEquals(
                9000,
                store.find("billing_entries", m(), m(), 0, 0).stream()
                        .mapToLong(e -> number(e.get("amount")))
                        .sum());
    }

    @Test
    void commissionAndPartialRefundProduceIdempotentLedgerDeltas() {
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
                        0.025));
        billing.commission("order");
        billing.commission("order");
        assertEquals(
                3750,
                number(store.one("billing_entries", m("referenceId", "order")).get("amount")));
        store.insert(
                "order_returns",
                m("id", "return", "orderId", "order", "status", "refunded", "refundAmount", 50000));
        billing.commission("order");
        billing.commission("order");
        assertEquals(2, store.count("billing_entries", m("referenceId", "order")));
        assertEquals(
                2500,
                store.find("billing_entries", m("referenceId", "order"), m(), 0, 0).stream()
                        .mapToLong(e -> number(e.get("amount")))
                        .sum());
    }

    @Test
    void concurrentInvoiceCreationClaimsEachEntryOnceAndRetainsCredits() throws Exception {
        store.insert(
                "billing_entries",
                m(
                        "id",
                        "charge",
                        "ownerId",
                        "invoice-owner",
                        "cycleId",
                        "cycle",
                        "type",
                        "commission",
                        "referenceId",
                        "order",
                        "amount",
                        5000,
                        "invoiceId",
                        null,
                        "createdAt",
                        now()));
        store.insert(
                "billing_entries",
                m(
                        "id",
                        "credit",
                        "ownerId",
                        "invoice-owner",
                        "cycleId",
                        "cycle",
                        "type",
                        "commission",
                        "referenceId",
                        "order",
                        "amount",
                        -1250,
                        "invoiceId",
                        null,
                        "createdAt",
                        now()));
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var calls =
                    new java.util.ArrayList<java.util.concurrent.Callable<Map<String, Object>>>();
            for (int i = 0; i < 4; i++)
                calls.add(() -> billing.invoice("invoice-owner", "cycle", now(), null));
            for (var result : pool.invokeAll(calls)) result.get();
        }
        assertEquals(1, store.count("billing_invoices", m("ownerId", "invoice-owner")));
        var invoice = store.one("billing_invoices", m("ownerId", "invoice-owner"));
        assertEquals(3750, number(invoice.get("amount")));
        assertEquals(2, docs(invoice.get("entries")).size());
        assertEquals(2, store.count("billing_entries", m("invoiceId", invoice.get("id"))));
        assertNull(billing.invoice("invoice-owner", "cycle", now(), null));
    }

    @Test
    void legacyNullOverageSnapshotSurvivesTypedSettlementMapping() {
        store.insert(
                "billing_cycles", m("id", "null-price-cycle", "usedTryOns", 0, "tryOnQuota", 0));
        store.insert(
                "billing_tryon_tasks",
                m(
                        "taskId",
                        "null-price-task",
                        "ownerId",
                        "owner",
                        "cycleId",
                        "null-price-cycle",
                        "overagePrice",
                        null,
                        "settledCount",
                        0));
        billing.settleTask("null-price-task", 1);
        var entry = store.one("billing_entries", m("referenceId", "null-price-task"));
        assertTrue(entry.containsKey("unitPrice"));
        assertNull(entry.get("unitPrice"));
        assertEquals(0, number(entry.get("amount")));
        billing.settleTask("null-price-task", 1);
        assertEquals(1, store.count("billing_entries", m("referenceId", "null-price-task")));
    }

    @Test
    void expiredCycleAppliesScheduledRenewalOnceAndRetainsMonthEndAnchor() {
        var first = payment("renewal-first", null);
        billing.activate(text(first, "id"), m());
        var owner = store.one("shop_owners", m("id", "owner"));
        String old = text(obj(owner.get("subscription")), "cycleId");
        billing.activate(text(payment("renewal-next", old), "id"), m());
        var end = Date.from(java.time.Instant.parse("2026-01-31T12:00:00Z"));
        var start = Date.from(java.time.Instant.parse("2025-12-31T12:00:00Z"));
        store.update(
                "billing_cycles",
                m("id", old),
                m("$set", m("startsAt", start, "expiresAt", end, "anchorDay", 31)),
                false,
                false);
        store.update(
                "shop_owners",
                m("id", "owner"),
                m("$set", m("subscription.expiresAt", end, "subscription.suspendedAt", start)),
                false,
                false);
        var after = Date.from(java.time.Instant.parse("2026-02-01T00:00:00Z"));
        billing.closeExpiredCycle(old, after);
        var changed = store.one("shop_owners", m("id", "owner"));
        String next = text(obj(changed.get("subscription")), "cycleId");
        assertNotEquals(old, next);
        assertEquals("closed", store.one("billing_cycles", m("id", old)).get("status"));
        var cycle = store.one("billing_cycles", m("id", next));
        assertEquals(end, cycle.get("startsAt"));
        assertEquals(
                Date.from(java.time.Instant.parse("2026-02-28T12:00:00Z")), cycle.get("expiresAt"));
        assertEquals(31, number(cycle.get("anchorDay")));
        assertEquals(start, at(changed, "subscription.suspendedAt"));
        assertNull(at(changed, "subscription.pendingRenewal"));
        billing.closeExpiredCycle(old, after);
        assertEquals(2, store.count("billing_cycles", m("ownerId", "owner")));
        assertEquals(next, at(store.one("shop_owners", m("id", "owner")), "subscription.cycleId"));
    }

    @Test
    void overdueInvoicesSuspendUntilTheLastOverdueInvoiceIsPaid() {
        var issued = Date.from(java.time.Instant.parse("2026-01-01T00:00:00Z"));
        var late = Date.from(java.time.Instant.parse("2026-01-09T00:00:00Z"));
        for (String id : List.of("entry-one", "entry-two")) {
            store.insert(
                    "billing_entries",
                    m(
                            "id",
                            id,
                            "ownerId",
                            "owner",
                            "cycleId",
                            id,
                            "type",
                            "commission",
                            "referenceId",
                            id,
                            "amount",
                            1000,
                            "invoiceId",
                            null,
                            "createdAt",
                            issued));
            billing.invoice("owner", id, issued, List.of(id));
        }
        var invoices = store.find("billing_invoices", m("ownerId", "owner"), m(), 0, 0);
        assertEquals(2, invoices.size());
        for (var invoice : invoices)
            assertEquals("owner", billing.markOverdue(text(invoice, "id"), late).orElseThrow());
        assertNotNull(at(store.one("shop_owners", m("id", "owner")), "subscription.suspendedAt"));
        billing.markInvoicePaid(text(invoices.get(0), "id"), 123);
        assertNotNull(at(store.one("shop_owners", m("id", "owner")), "subscription.suspendedAt"));
        assertTrue(billing.markOverdue(text(invoices.get(0), "id"), late).isEmpty());
        billing.markInvoicePaid(text(invoices.get(1), "id"), 456);
        assertNull(at(store.one("shop_owners", m("id", "owner")), "subscription.suspendedAt"));
    }

    @Test
    void taskRegistrationCapturesAuthoritativePriceAndNeverRebindsAnExistingTask() {
        billing.activate(text(payment("registration-plan", null), "id"), m());
        var owner = store.one("shop_owners", m("id", "owner"));
        Object cycle = at(owner, "subscription.cycleId");
        store.update("billing_cycles", m("id", cycle), m("$set", m("tryOnQuota", 0)), false, false);
        store.insert("shops", m("id", "shop", "ownerId", "owner", "status", "active"));
        billing.registerTask("snapshot-task", "shop", "product", "user");
        var task = store.one("billing_tryon_tasks", m("taskId", "snapshot-task"));
        assertEquals(cycle, task.get("cycleId"));
        assertEquals(3000, number(task.get("overagePrice")));
        store.update(
                "shop_owners",
                m("id", "owner"),
                m(
                        "$set",
                        m("subscription.cycleId", "next-cycle", "subscription.overagePrice", 9000)),
                false,
                false);
        billing.registerTask("snapshot-task", "shop", "product", "user");
        assertEquals(
                cycle,
                store.one("billing_tryon_tasks", m("taskId", "snapshot-task")).get("cycleId"));
        billing.settleTask("snapshot-task", 1);
        assertEquals(
                3000,
                number(
                        store.one("billing_entries", m("referenceId", "snapshot-task"))
                                .get("amount")));
    }
}
