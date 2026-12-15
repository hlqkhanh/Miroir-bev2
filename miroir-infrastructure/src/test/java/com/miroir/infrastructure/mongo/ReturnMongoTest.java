package com.miroir.infrastructure.mongo;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.returns.*;
import com.miroir.application.returns.usecase.*;
import com.miroir.application.shared.ApiFailure;
import com.miroir.domain.returns.model.*;
import com.miroir.domain.shared.Money;
import com.miroir.infrastructure.mongo.inventory.MongoInventoryRepository;
import com.miroir.infrastructure.mongo.returns.MongoReturnRepository;
import com.mongodb.client.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

@EnabledIfEnvironmentVariable(
        named = "MIROIR_TEST_MONGO_URI",
        matches = "mongodb://(127\\.0\\.0\\.1|localhost):.*")
class ReturnMongoTest {

    private MongoStore store;

    private MongoClient client;

    private String database;

    private MongoReturnRepository repository;

    private CreateReturnUseCase create;

    private ReturnCommandContext commands;

    @BeforeEach
    void setup() {
        String uri = System.getenv("MIROIR_TEST_MONGO_URI");
        database = "miroir_java_test_return_" + UUID.randomUUID().toString().replace("-", "");
        client = MongoClients.create(uri);
        store =
                com.miroir.infrastructure.mongo.TestTransactions.fixture(
                        new MongoStore(uri, database));
        repository =
                new MongoReturnRepository(
                        com.miroir.infrastructure.mongo.TestTransactions.template());
        create =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new CreateReturnUseCase(repository));
        commands =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new ReturnCommandContext(
                                repository,
                                new MongoInventoryRepository(
                                        com.miroir.infrastructure.mongo.TestTransactions
                                                .template()),
                                new ReturnAccessPort() {

                                    public String shopIdForOwner(String owner) {
                                        return "owner".equals(owner) ? "shop" : "other";
                                    }

                                    public boolean activeAdmin(String admin) {
                                        return "admin".equals(admin);
                                    }
                                }));
        var now = now();
        store.insert(
                "orders",
                m(
                        "id",
                        "order",
                        "userId",
                        "customer",
                        "shopId",
                        "shop",
                        "orderStatus",
                        "delivered",
                        "paymentStatus",
                        "paid",
                        "deliveredAt",
                        now,
                        "updatedAt",
                        now,
                        "items",
                        List.of(
                                m(
                                        "productId",
                                        "product",
                                        "variantId",
                                        "variant",
                                        "quantity",
                                        1,
                                        "unitPrice",
                                        100000,
                                        "lineTotal",
                                        100000))));
        store.insert(
                "products",
                m(
                        "id",
                        "product",
                        "variants",
                        List.of(m("id", "variant", "active", true, "stockQuantity", 2))));
    }

    @AfterEach
    void cleanup() {
        if (store != null) store.close();
        if (client != null) {
            assertTrue(database.startsWith("miroir_java_test_return_"));
            client.getDatabase(database).drop();
            client.close();
        }
    }

    private Map<String, Object> create(String id) {
        var now = Instant.now();
        var response =
                create.execute(
                        new ReturnDraft(
                                id,
                                "order",
                                "customer",
                                "shop",
                                "delivered",
                                "paid",
                                now,
                                "Size does not fit",
                                0,
                                "Bank",
                                "123",
                                "Customer",
                                List.of(new ReturnLine("product", "variant", 1, new Money(100000))),
                                List.of(new ReturnDraft.Selection("variant", 1, 0, 1, true)),
                                now),
                        new ReturnPlacement(
                                "TEST",
                                "paid",
                                now,
                                "",
                                List.of(
                                        new ReturnPlacement.Item(
                                                "product", "variant", "Product", "", "SKU", "", "",
                                                1, 100000, 100000)),
                                "Size does not fit",
                                "size_or_fit",
                                List.of(),
                                new ReturnPlacement.RefundAccount("Bank", "123", "Customer")));
        // Emulate extension fields already stored by an older client; partial updates must preserve
        // them.
        store.update(
                "order_returns",
                m("id", id),
                m(
                        "$set",
                        m(
                                "unknownMetadata",
                                m("keep", true),
                                "items.0.customSnapshot",
                                "preserve")),
                false,
                false);
        return response;
    }

    @Test
    void concurrentRequestsCannotAllocateTheSamePurchasedUnitTwice() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var tasks = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 2; i++) {
                String id = "request-" + i;
                tasks.add(
                        pool.submit(
                                () -> {
                                    start.await();
                                    try {
                                        create(id);
                                        return true;
                                    } catch (ApiFailure e) {
                                        assertEquals(409, e.status());
                                        return false;
                                    }
                                }));
            }
            start.countDown();
            int success = 0;
            for (var task : tasks) if (task.get(20, TimeUnit.SECONDS)) success++;
            assertEquals(1, success);
            assertEquals(1, store.count("order_returns", m()));
        }
    }

    @Test
    void receiptRestocksExactlyOnceAndPreservesLegacyMetadata() throws Exception {
        create("return");
        new DecideReturnUseCase(commands)
                .execute("return", "owner", true, "Approved", "Ship to shop", Instant.now());
        new SubmitReturnShipmentUseCase(commands)
                .execute("return", "customer", "TRACK", 1, Instant.now());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            var futures = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 2; i++)
                futures.add(
                        pool.submit(
                                () -> {
                                    gate.await();
                                    try {
                                        new ReceiveReturnUseCase(commands)
                                                .execute("return", "owner", Instant.now());
                                        return true;
                                    } catch (ApiFailure e) {
                                        assertEquals(409, e.status());
                                        return false;
                                    }
                                }));
            gate.countDown();
            int successes = 0;
            for (var f : futures) if (f.get(20, TimeUnit.SECONDS)) successes++;
            assertEquals(1, successes);
        }
        assertEquals(
                3,
                number(
                        docs(store.one("products", m("id", "product")).get("variants"))
                                .getFirst()
                                .get("stockQuantity")));
        var row = store.one("order_returns", m("id", "return"));
        assertEquals("refund_pending", row.get("status"));
        assertEquals(true, at(row, "unknownMetadata.keep"));
        assertEquals("preserve", docs(row.get("items")).getFirst().get("customSnapshot"));
        assertEquals(5, docs(row.get("history")).size());
    }

    @Test
    void receiptRejectsWrongOwnerWithoutRestocking() {
        create("return");
        assertThrows(
                ApiFailure.class,
                () ->
                        new DecideReturnUseCase(commands)
                                .execute(
                                        "return",
                                        "stranger",
                                        true,
                                        "Approved",
                                        "Ship",
                                        Instant.now()));
        assertEquals("requested", store.one("order_returns", m("id", "return")).get("status"));
        assertEquals(
                2,
                number(
                        docs(store.one("products", m("id", "product")).get("variants"))
                                .getFirst()
                                .get("stockQuantity")));
    }

    private CreateDisputeUseCase disputeCreator() {
        return com.miroir.infrastructure.mongo.TestTransactions.proxy(
                new CreateDisputeUseCase(
                        new com.miroir.infrastructure.mongo.returns.MongoDisputeRepository(
                                com.miroir.infrastructure.mongo.TestTransactions.template())));
    }

    private void createDispute(String id) {
        var now = Instant.now();
        disputeCreator()
                .execute(
                        new Dispute.State(
                                id,
                                "order",
                                "customer",
                                "shop",
                                "refund_not_received",
                                "open",
                                now,
                                now),
                        new Dispute.Message(
                                "message-" + id,
                                "customer",
                                "customer",
                                "Refund missing",
                                List.of(),
                                now),
                        new DisputePlacement("TEST", null, List.of()));
    }

    @Test
    void refundPendingFallbackAppliesOnlyWhenTheFieldIsMissing() {
        var old = new Date(System.currentTimeMillis() - 73 * 3600000L);
        store.update(
                "orders",
                m("id", "order"),
                m("$set", m("paymentStatus", "refund_pending", "updatedAt", old)),
                false,
                false);
        var repository =
                new com.miroir.infrastructure.mongo.returns.MongoDisputeRepository(
                        store.template());
        assertEquals(
                old.toInstant(),
                repository.refundOrder("order", "customer").orElseThrow().pendingAt());
        store.update(
                "orders", m("id", "order"), m("$set", m("refundPendingAt", null)), false, false);
        assertNull(repository.refundOrder("order", "customer").orElseThrow().pendingAt());
        var failure = assertThrows(ApiFailure.class, () -> createDispute("not-eligible"));
        assertEquals(409, failure.status());
        assertEquals(0, store.count("order_disputes", m()));
        assertEquals(old, store.one("orders", m("id", "order")).get("updatedAt"));
    }

    @Test
    void replyProjectionPreservesUnknownFieldsAndPreviouslyStoredMessages() {
        store.update(
                "orders",
                m("id", "order"),
                m("$set", m("paymentStatus", "refunded")),
                false,
                false);
        createDispute("dispute");
        store.update(
                "order_disputes",
                m("id", "dispute"),
                m("$set", m("extension", "keep", "messages.0.extension", "old")),
                false,
                false);
        var repository =
                new com.miroir.infrastructure.mongo.returns.MongoDisputeRepository(
                        store.template());
        var before = repository.find("dispute").orElseThrow();
        var entry =
                new Dispute.Message(
                        "reply", "customer", "customer", "Thanks", List.of(), Instant.now());
        var response = repository.replyPresentation(before, entry, "open");
        assertEquals("keep", response.get("extension"));
        assertEquals("old", docs(response.get("messages")).getFirst().get("extension"));
        assertEquals(2, docs(response.get("messages")).size());
        assertNotNull(response.get("_id"));
        assertEquals(
                1, docs(store.one("order_disputes", m("id", "dispute")).get("messages")).size());
    }

    @Test
    void returnOrderProjectionKeepsNullDistinctFromMissingSnapshotFields() {
        var firstDelivered = new Date(System.currentTimeMillis() - 1000);
        store.update(
                "orders",
                m("id", "order"),
                m(
                        "$set",
                        m(
                                "deliveredAt",
                                null,
                                "statusHistory",
                                List.of(
                                        m("status", "delivered", "createdAt", firstDelivered),
                                        m("status", "delivered", "createdAt", now())),
                                "items.0.imageUrl",
                                null,
                                "items.0.unitPrice",
                                123.5)),
                false,
                false);
        var order = repository.order("order", "customer").orElseThrow();
        assertEquals(firstDelivered.toInstant(), order.deliveredAt());
        assertEquals("", order.items().getFirst().color());
        assertNull(order.items().getFirst().imageUrl());
        assertEquals(123.5, order.items().getFirst().unitPrice());
        assertTrue(repository.order("order", "someone-else").isEmpty());
    }

    @Test
    void concurrentRefundDisputesCannotCreateTwoActiveCases() throws Exception {
        store.update(
                "orders",
                m("id", "order"),
                m("$set", m("paymentStatus", "refunded")),
                false,
                false);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            var futures = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 2; i++) {
                String id = "dispute-" + i;
                futures.add(
                        pool.submit(
                                () -> {
                                    gate.await();
                                    try {
                                        createDispute(id);
                                        return true;
                                    } catch (ApiFailure e) {
                                        assertEquals(409, e.status());
                                        return false;
                                    }
                                }));
            }
            gate.countDown();
            int success = 0;
            for (var f : futures) if (f.get(20, TimeUnit.SECONDS)) success++;
            assertEquals(1, success);
        }
        assertEquals(1, store.count("order_disputes", m()));
    }

    @Test
    void resolvingDisputeAndReplyingUseScopedCommands() {
        store.update(
                "orders",
                m("id", "order"),
                m("$set", m("paymentStatus", "refunded")),
                false,
                false);
        createDispute("dispute");
        store.update(
                "order_disputes",
                m("id", "dispute"),
                m("$set", m("unknownMetadata", m("keep", true))),
                false,
                false);
        var repository =
                new com.miroir.infrastructure.mongo.returns.MongoDisputeRepository(
                        com.miroir.infrastructure.mongo.TestTransactions.template());
        var commands =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new DisputeCommandContext(
                                repository,
                                new ReturnAccessPort() {

                                    public String shopIdForOwner(String owner) {
                                        return "owner".equals(owner) ? "shop" : "other";
                                    }

                                    public boolean activeAdmin(String admin) {
                                        return "admin".equals(admin);
                                    }
                                }));
        var reply = new ReplyDisputeUseCase(commands);
        assertThrows(
                ApiFailure.class,
                () ->
                        reply.execute(
                                "dispute",
                                new Dispute.Message(
                                        "wrong", "shop", "wrong", "No", List.of(), Instant.now())));
        reply.execute(
                "dispute",
                new Dispute.Message(
                        "reply",
                        "shop",
                        "owner",
                        "Checking",
                        List.of(new Dispute.Attachment("image", "public")),
                        Instant.now()));
        new UpdateDisputeUseCase(commands)
                .execute(
                        "dispute",
                        "admin",
                        "resolved",
                        "Refund settled",
                        null,
                        Instant.now(),
                        false);
        assertThrows(
                ApiFailure.class,
                () ->
                        reply.execute(
                                "dispute",
                                new Dispute.Message(
                                        "late",
                                        "customer",
                                        "customer",
                                        "Late",
                                        List.of(),
                                        Instant.now())));
        var row = store.one("order_disputes", m("id", "dispute"));
        assertEquals(2, docs(row.get("messages")).size());
        assertEquals("Refund settled", at(row, "resolution.text"));
        assertEquals(true, at(row, "unknownMetadata.keep"));
        assertEquals(
                "public",
                at(
                        docs(docs(row.get("messages")).get(1).get("attachments")).getFirst(),
                        "publicId"));
    }
}
