package com.miroir.infrastructure.mongo;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.billing.*;
import com.miroir.application.catalog.*;
import com.miroir.application.identity.*;
import com.miroir.application.notification.*;
import com.miroir.application.shared.*;
import com.miroir.application.shipping.*;
import com.miroir.domain.catalog.model.CatalogJob;
import com.miroir.infrastructure.mongo.billing.*;
import com.miroir.infrastructure.mongo.catalog.*;
import com.miroir.infrastructure.mongo.identity.*;
import com.miroir.infrastructure.mongo.notification.*;
import com.miroir.infrastructure.mongo.shipping.*;
import com.miroir.infrastructure.mongo.styling.*;
import com.miroir.infrastructure.security.JwtSecurityAdapter;
import com.mongodb.client.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.lang.reflect.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

@EnabledIfEnvironmentVariable(
        named = "MIROIR_TEST_MONGO_URI",
        matches = "mongodb://(127\\.0\\.0\\.1|localhost):.*")
class RemainingDomainsMongoTest {

    private static com.miroir.application.shipping.model.ShippingMetadata shippingMetadata(
            String shopCode) {
        return new com.miroir.application.shipping.model.ShippingMetadata(
                "SANDBOX",
                shopCode == null
                        ? com.miroir.domain.shared.Change.unchanged()
                        : com.miroir.domain.shared.Change.set(shopCode),
                null,
                false);
    }

    private static com.miroir.application.shipping.model.NormalizedAddress normalizedAddress(
            com.miroir.application.shipping.command.AddressEditCommand input) {
        var contact =
                new com.miroir.domain.shipping.PostalContact(
                        com.miroir.domain.shared.Values.str(input.recipientName()),
                        com.miroir.domain.shared.Values.str(input.phone()),
                        com.miroir.domain.shared.Values.str(input.addressLine()),
                        com.miroir.domain.shared.Values.str(input.provinceCode()),
                        com.miroir.domain.shared.Values.str(input.districtCode()),
                        com.miroir.domain.shared.Values.str(input.wardCode()),
                        com.miroir.domain.shared.Values.str(input.addressVersion()));
        var area =
                new com.miroir.application.shipping.model.ResolvedLocation.Area(
                        com.miroir.domain.shared.Values.str(input.provinceCode()),
                        com.miroir.domain.shared.Values.str(input.provinceName()),
                        com.miroir.domain.shared.Values.str(input.districtCode()),
                        com.miroir.domain.shared.Values.str(input.districtName()),
                        com.miroir.domain.shared.Values.str(input.wardCode()),
                        com.miroir.domain.shared.Values.str(input.wardName()),
                        null);
        return new com.miroir.application.shipping.model.NormalizedAddress(
                com.miroir.domain.shared.Values.str(input.label()),
                contact,
                new com.miroir.application.shipping.model.ResolvedLocation(
                        "v2".equals(com.miroir.domain.shared.Values.str(input.addressVersion())),
                        "",
                        area,
                        null),
                null,
                false);
    }

    @Test
    void administrativeDeletionRollsBackCleanupAndKeepsOtherCustomers() {
        store.insert("users", m("id", "other", "email", "other@example.test"));
        for (String collection : List.of("shop_events", "user_addresses", "carts", "orders"))
            store.insert(collection, m("userId", "u", "keep", true));
        var broken = failing("delete", "user_addresses");
        var deletion =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.identity.usecase.DeleteCustomersUseCase(
                                new MongoCustomerAdministrationRepository(broken)));
        assertThrows(IllegalStateException.class, () -> deletion.execute(List.of("u"), List.of()));
        assertNotNull(store.one("users", m("id", "u")));
        assertEquals(1, store.count("shop_events", m("userId", "u")));
        var result =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                new com.miroir.application.identity.usecase.DeleteCustomersUseCase(
                                        new MongoCustomerAdministrationRepository(store)))
                        .execute(List.of("u"), List.of());
        assertEquals(1, result.count());
        assertNotNull(store.one("users", m("id", "other")));
        assertEquals(1, store.count("orders", m("userId", "u")));
        assertEquals(0, store.count("user_addresses", m("userId", "u")));
    }

    @Test
    void legacyPaymentSnapshotFailureRollsBackItsTypedCoreFields() {
        store.insert(
                "payment_orders",
                m(
                        "id",
                        "legacy",
                        "orderCode",
                        1,
                        "accountId",
                        "owner",
                        "accountType",
                        "shop_owner",
                        "planCode",
                        "SHOP_OWNER_MONTHLY",
                        "previousCycleId",
                        "old",
                        "amount",
                        99000,
                        "status",
                        "pending"));
        var repo = new MongoPaymentCheckoutRepository(TestTransactions.rejectPlanSnapshots());
        var commands =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new PaymentCheckoutCommands(repo, repo));
        assertThrows(
                IllegalStateException.class,
                () ->
                        commands.migrate(
                                "legacy",
                                new com.miroir.application.billing.model.PaymentPlanMigration(
                                        com.miroir.domain.billing.model.BillingOffer.defaults(
                                                "STARTER_A"),
                                        "new",
                                        0)));
        var row = store.one("payment_orders", m("id", "legacy"));
        assertEquals("SHOP_OWNER_MONTHLY", row.get("planCode"));
        assertEquals("old", row.get("previousCycleId"));
        assertFalse(row.containsKey("planSnapshot"));
    }

    private MongoStore store;

    private MongoClient client;

    private String database;

    private final JwtSecurityAdapter security =
            new JwtSecurityAdapter("remaining-domains-test-secret", null, 3600, 3600);

    private final List<String> codes = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setup() {
        String uri = System.getenv("MIROIR_TEST_MONGO_URI");
        database = "miroir_java_test_remaining_" + UUID.randomUUID().toString().replace("-", "");
        client = MongoClients.create(uri);
        store =
                com.miroir.infrastructure.mongo.TestTransactions.fixture(
                        new MongoStore(uri, database));
        store.insert(
                "users",
                m(
                        "id",
                        "u",
                        "email",
                        "user@example.test",
                        "status",
                        "active",
                        "passwordHash",
                        security.hash("original-password"),
                        "updatedAt",
                        now()));
    }

    @AfterEach
    void cleanup() {
        if (store != null) store.close();
        if (client != null) {
            assertTrue(database.startsWith("miroir_java_test_remaining_"));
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
                                        "Injected remaining-domain failure");
                            try {
                                return called.invoke(store, args);
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                        });
    }

    private void parallel(Runnable first, Runnable second) throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            var a =
                    pool.submit(
                            () -> {
                                gate.await();
                                first.run();
                                return null;
                            });
            var b =
                    pool.submit(
                            () -> {
                                gate.await();
                                second.run();
                                return null;
                            });
            gate.countDown();
            a.get(30, TimeUnit.SECONDS);
            b.get(30, TimeUnit.SECONDS);
        }
    }

    private PasswordResetSupport resets(Store storage) {
        return new PasswordResetSupport(
                new com.miroir.application.identity.PasswordResetCommands(
                        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                new com.miroir.application.identity.PasswordResetTransactions(
                                        new MongoResetChallengeRepository(storage), security, 10)),
                        (email, code, type, ttl) -> codes.add(code),
                        10));
    }

    private Map<String, Object> resetBody(String otp, String password) {
        return m(
                "email",
                "user@example.test",
                "accountType",
                "user",
                "otp",
                otp,
                "newPassword",
                password);
    }

    @Test
    void resetCooldownAndWrongAttemptsRemainEffective() {
        var reset = resets(store);
        reset.request(
                com.miroir.application.shared.input.SnapshotInputReaders.readPasswordResetCommand(
                        m("email", "user@example.test")));
        reset.request(
                com.miroir.application.shared.input.SnapshotInputReaders.readPasswordResetCommand(
                        m("email", "user@example.test")));
        assertEquals(1, codes.size());
        for (int i = 0; i < 5; i++)
            assertThrows(
                    ApiFailure.class,
                    () ->
                            reset.verify(
                                    com.miroir.application.shared.input.SnapshotInputReaders
                                            .readPasswordResetCommand(resetBody("000000", ""))));
        assertEquals(5, number(store.one("password_reset_otps", m()).get("attempts")));
        assertThrows(
                ApiFailure.class,
                () ->
                        reset.confirm(
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readPasswordResetCommand(
                                                resetBody(codes.getFirst(), "new-password"))));
        assertTrue(
                security.matches(
                        "original-password",
                        text(store.one("users", m("id", "u")), "passwordHash")));
    }

    @Test
    void concurrentResetRequestsOnlyIssueOneLiveChallenge() throws Exception {
        var reset = resets(store);
        parallel(
                () ->
                        reset.request(
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readPasswordResetCommand(m("email", "user@example.test"))),
                () ->
                        reset.request(
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readPasswordResetCommand(
                                                m("email", "user@example.test"))));
        assertEquals(1, codes.size());
        assertEquals(1, store.count("password_reset_otps", m("usedAt", null)));
    }

    @Test
    void anOtpCanOnlyChangeAPasswordOnceUnderConcurrentConfirmation() throws Exception {
        var reset = resets(store);
        reset.request(
                com.miroir.application.shared.input.SnapshotInputReaders.readPasswordResetCommand(
                        m("email", "user@example.test")));
        var success = new java.util.concurrent.atomic.AtomicInteger();
        Runnable attempt =
                () -> {
                    try {
                        reset.confirm(
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readPasswordResetCommand(
                                                resetBody(codes.getFirst(), "new-password")));
                        success.incrementAndGet();
                    } catch (ApiFailure e) {
                        assertEquals(400, e.status());
                    }
                };
        parallel(attempt, attempt);
        assertEquals(1, success.get());
        assertNotNull(store.one("password_reset_otps", m()).get("usedAt"));
        assertTrue(
                security.matches(
                        "new-password", text(store.one("users", m("id", "u")), "passwordHash")));
    }

    @Test
    void passwordWriteFailureDoesNotConsumeTheOtp() {
        var reset = resets(store);
        reset.request(
                com.miroir.application.shared.input.SnapshotInputReaders.readPasswordResetCommand(
                        m("email", "user@example.test")));
        var broken = failing("update", "users");
        assertThrows(
                IllegalStateException.class,
                () ->
                        resets(broken)
                                .confirm(
                                        com.miroir.application.shared.input.SnapshotInputReaders
                                                .readPasswordResetCommand(
                                                        resetBody(
                                                                codes.getFirst(),
                                                                "new-password"))));
        assertNull(store.one("password_reset_otps", m()).get("usedAt"));
        assertTrue(
                security.matches(
                        "original-password",
                        text(store.one("users", m("id", "u")), "passwordHash")));
    }

    private AddressCommands addresses() {
        var repo = new MongoAddressBookRepository(store);
        return com.miroir.infrastructure.mongo.TestTransactions.proxy(
                new AddressCommands(repo, repo));
    }

    private Map<String, Object> address() {
        return m(
                "recipientName",
                "Customer",
                "phone",
                "0901234567",
                "addressLine",
                "Test street",
                "provinceCode",
                "p",
                "districtCode",
                "d",
                "wardCode",
                "w",
                "addressVersion",
                "legacy",
                "isDefault",
                true);
    }

    @Test
    void simultaneousDefaultAddressesLeaveExactlyOneDefault() throws Exception {
        var addresses = addresses();
        parallel(
                () ->
                        addresses.save(
                                "u",
                                null,
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readAddressEditCommand(address()),
                                RemainingDomainsMongoTest::normalizedAddress),
                () ->
                        addresses.save(
                                "u",
                                null,
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readAddressEditCommand(address()),
                                RemainingDomainsMongoTest::normalizedAddress));
        assertEquals(2, store.count("user_addresses", m("userId", "u")));
        assertEquals(1, store.count("user_addresses", m("userId", "u", "isDefault", true)));
    }

    @Test
    void selectedCartAddressCannotBeDeletedAndSnapshotsArePreserved() {
        var addresses = addresses();
        var first =
                addresses.save(
                        "u",
                        null,
                        com.miroir.application.shared.input.SnapshotInputReaders
                                .readAddressEditCommand(address()),
                        RemainingDomainsMongoTest::normalizedAddress);
        store.update(
                "user_addresses",
                m("id", first.get("id")),
                m("$set", m("unknownMetadata", true)),
                false,
                false);
        var updated =
                addresses.save(
                        "u",
                        text(first, "id"),
                        com.miroir.application.shared.input.SnapshotInputReaders
                                .readAddressEditCommand(m("label", "Updated")),
                        RemainingDomainsMongoTest::normalizedAddress);
        assertEquals(first.get("_id"), updated.get("_id"));
        assertEquals(first.get("createdAt"), updated.get("createdAt"));
        assertEquals(true, updated.get("unknownMetadata"));
        store.insert("carts", m("userId", "u", "addressId", first.get("id")));
        assertThrows(ApiFailure.class, () -> addresses.remove("u", text(first, "id")));
        assertEquals(1, store.count("user_addresses", m()));
    }

    @Test
    void shippingConfigurationRetainsMaskedTokensAndMissingFields() {
        var repo = new MongoShippingConfigurationRepository(store);
        var save =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.shipping.usecase
                                .SaveShippingConfigurationUseCase(repo, repo));
        save.execute("s", "GHN", false, false, true, null, "", shippingMetadata(null));
        assertEquals(m(), store.one("shop_shipping_configs", m()).get("credentials"));
        store.update(
                "shop_shipping_configs",
                m(),
                m(
                        "$set",
                        m(
                                "credentials",
                                m(
                                        "client_id",
                                        "old",
                                        "api_token",
                                        "fake-secret",
                                        "custom",
                                        "keep"))),
                false,
                false);
        save.execute("s", "GHN", false, false, true, "new", "******cret", shippingMetadata("SHOP"));
        var row = store.one("shop_shipping_configs", m());
        assertEquals("fake-secret", at(row, "credentials.api_token"));
        assertEquals("new", at(row, "credentials.client_id"));
        assertEquals("keep", at(row, "credentials.custom"));
        assertThrows(
                ApiFailure.class,
                () ->
                        save.execute(
                                "s",
                                "GHTK",
                                true,
                                false,
                                false,
                                null,
                                null,
                                shippingMetadata(null)));
    }

    private NotificationSupport notifications(Store storage) {
        var repo = new MongoNotificationRepository(storage);
        return new NotificationSupport(repo, repo);
    }

    private BillingSupport billing(Store storage) {
        return com.miroir.infrastructure.mongo.TestTransactions.proxy(
                new BillingSupport(
                        notifications(storage),
                        MongoBillingServices.commands(storage),
                        new com.miroir.infrastructure.mongo.billing.MongoBillingQueries(storage)));
    }

    private static final class Gateway implements PaymentGateway {

        volatile String status = "PENDING";

        volatile long paid;

        volatile boolean failCreate;

        int creates;

        com.miroir.application.billing.model.PaymentLinkRequest request;

        public void configured() {}

        public com.miroir.application.billing.model.PaymentLinkResult create(
                com.miroir.application.billing.model.PaymentLinkRequest request) {
            creates++;
            this.request = request;
            if (failCreate) throw new ApiFailure(503, "Fake provider unavailable.");
            var response =
                    m(
                            "checkoutUrl",
                            "https://payment.invalid/" + request.orderCode(),
                            "paymentLinkId",
                            "fake-link");
            return new com.miroir.application.billing.model.PaymentLinkResult(
                    text(response, "checkoutUrl"), "fake-link", true, true, response);
        }

        public com.miroir.application.billing.model.PaymentProviderStatus get(long code) {
            return new com.miroir.application.billing.model.PaymentProviderStatus(
                    status,
                    paid,
                    m("status", status, "amountPaid", paid, "amount", request.amount()));
        }

        public com.miroir.application.billing.model.VerifiedPayment verify(
                com.miroir.application.billing.command.PaymentWebhookCommand input) {
            return com.miroir.application.billing.model.VerifiedPayment.fromProvider(
                    com.miroir.domain.shared.Values.mapOrEmpty(input.data()));
        }

        public Map<String, Object> verify(Map<String, Object> body) {
            return obj(body.get("data"));
        }
    }

    private PaymentSupport payments(Gateway gateway) {
        var repo =
                new MongoPaymentCheckoutRepository(
                        com.miroir.infrastructure.mongo.TestTransactions.template());
        return new PaymentSupport(
                new com.miroir.infrastructure.mongo.billing.MongoPaymentQueries(
                        com.miroir.infrastructure.mongo.TestTransactions.template()),
                billing(store),
                gateway,
                "http://localhost/success",
                "http://localhost/cancel",
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new PaymentCheckoutCommands(repo, repo)),
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.billing.ActivateInvoicePaymentUseCase(
                                billing(store),
                                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                                        new PaymentCheckoutCommands(repo, repo)))));
    }

    private Map<String, Object> owner() {
        var row = store.one("shop_owners", m("id", "owner"));
        if (row == null) {
            row =
                    m(
                            "id",
                            "owner",
                            "email",
                            "owner@example.test",
                            "name",
                            "Owner",
                            "status",
                            "active");
            store.insert("shop_owners", row);
        }
        row.put("accountType", "shop_owner");
        return row;
    }

    @Test
    void providerCheckoutIsReusedAndConflictingPlansAreRejected() {
        var gateway = new Gateway();
        var payments = payments(gateway);
        var first = payments.create(text(owner(), "id"), "STARTER_A", null);
        var second = payments.create(text(owner(), "id"), "STARTER_A", null);
        assertEquals(1, gateway.creates);
        assertEquals(at(first, "order.id"), at(second, "order.id"));
        assertThrows(
                ApiFailure.class, () -> payments.create(text(owner(), "id"), "STARTER_B", null));
    }

    @Test
    void webhookSettlementIsIdempotentAndLateFailureCannotDowngradePaid() {
        var gateway = new Gateway();
        var payments = payments(gateway);
        var created = payments.create(text(owner(), "id"), "STARTER_A", null);
        var order = obj(created.get("order"));
        var body =
                m(
                        "success",
                        true,
                        "code",
                        "00",
                        "data",
                        m(
                                "orderCode",
                                order.get("orderCode"),
                                "amount",
                                order.get("amount"),
                                "code",
                                "00"));
        payments.webhook(
                com.miroir.application.shared.input.SnapshotInputReaders.readPaymentWebhookCommand(
                        body));
        assertEquals(
                true,
                payments.webhook(
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readPaymentWebhookCommand(body))
                        .get("alreadyProcessed"));
        assertEquals(1, store.count("billing_cycles", m()));
        var repo =
                new MongoPaymentCheckoutRepository(
                        com.miroir.infrastructure.mongo.TestTransactions.template());
        com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new PaymentCheckoutCommands(repo, repo))
                .fail(text(order, "id"), "Late error", null);
        assertEquals("paid", store.one("payment_orders", m("id", order.get("id"))).get("status"));
    }

    @Test
    void underpaymentDoesNotActivateAndInvoicePaymentUsesTheTypedLifecycle() {
        var gateway = new Gateway();
        var payments = payments(gateway);
        owner();
        store.insert(
                "billing_invoices",
                m(
                        "id",
                        "invoice",
                        "ownerId",
                        "owner",
                        "amount",
                        4800,
                        "status",
                        "unpaid",
                        "dueAt",
                        new Date(System.currentTimeMillis() + 86400000)));
        var created = payments.create(text(owner(), "id"), "", "invoice");
        var order = obj(created.get("order"));
        gateway.status = "PAID";
        gateway.paid = 4700;
        assertEquals(
                "pending",
                payments.sync(
                                new com.miroir.infrastructure.mongo.billing.MongoPaymentQueries(
                                                TestTransactions.template())
                                        .byId(text(order, "id"))
                                        .orElseThrow())
                        .status());
        assertEquals("unpaid", store.one("billing_invoices", m("id", "invoice")).get("status"));
        gateway.paid = 4800;
        payments.sync(
                new com.miroir.infrastructure.mongo.billing.MongoPaymentQueries(
                                TestTransactions.template())
                        .byId(text(order, "id"))
                        .orElseThrow());
        assertEquals("paid", store.one("billing_invoices", m("id", "invoice")).get("status"));
        assertEquals("paid", store.one("payment_orders", m("id", order.get("id"))).get("status"));
    }

    @Test
    void failedProviderCreationLeavesARecoverableFailedCheckout() {
        var gateway = new Gateway();
        gateway.failCreate = true;
        var payments = payments(gateway);
        assertThrows(
                ApiFailure.class, () -> payments.create(text(owner(), "id"), "STARTER_A", null));
        assertEquals("failed", store.one("payment_orders", m()).get("status"));
        assertEquals(0, store.count("billing_cycles", m()));
    }

    @Test
    void legacyMigrationDoesNotDropTheAccountTypeDecoration() {
        store.insert(
                "shop_owners",
                m(
                        "id",
                        "owner",
                        "email",
                        "owner@example.test",
                        "status",
                        "active",
                        "subscription",
                        m(
                                "planCode",
                                "SHOP_OWNER_MONTHLY",
                                "status",
                                "active",
                                "expiresAt",
                                Date.from(Instant.now().plus(Duration.ofDays(14))))));
        var migrated = billing(store).account("owner");
        assertEquals("shop_owner", migrated.accountType());
        assertEquals("GROWTH", migrated.credits().planCode());
        assertDoesNotThrow(() -> payments(new Gateway()).create(migrated.id(), "STARTER_A", null));
    }

    private com.miroir.application.catalog.usecase.SubmitProductReviewUseCase reviews(
            Store storage) {
        var repo = new MongoFeedbackRepository(storage);
        return com.miroir.infrastructure.mongo.TestTransactions.proxy(
                new com.miroir.application.catalog.usecase.SubmitProductReviewUseCase(
                        new MongoProductRepository(
                                storage,
                                com.miroir.infrastructure.mongo.TestTransactions.template()),
                        repo,
                        repo));
    }

    private void product() {
        store.insert(
                "products",
                m(
                        "id",
                        "p",
                        "shopId",
                        "s",
                        "name",
                        "Shirt",
                        "status",
                        "published",
                        "price",
                        1000,
                        "updatedAt",
                        now()));
    }

    @Test
    void simultaneousReviewsProduceOneConsistentSummary() throws Exception {
        product();
        var reviews = reviews(store);
        parallel(
                () -> reviews.execute("u", "p", 4, "One", "true_to_size", "product", m()),
                () -> reviews.execute("u", "p", 5, "Two", "too_small", "product", m()));
        var summary = store.one("product_review_summaries", m("productId", "p"));
        assertEquals(2, number(summary.get("ratingCount")));
        assertEquals(4.5, ((Number) summary.get("averageRating")).doubleValue());
        assertEquals(2, store.count("shop_events", m("eventType", "product_feedback")));
    }

    @Test
    void reviewProjectionFailureRollsBackTheReviewAndEvent() {
        product();
        var broken = failing("update", "product_review_summaries");
        assertThrows(
                IllegalStateException.class,
                () -> reviews(broken).execute("u", "p", 5, "One", "true_to_size", "product", m()));
        assertEquals(0, store.count("product_feedback_reviews", m()));
        assertEquals(0, store.count("shop_events", m()));
    }

    @Test
    void fashionPreferencesUseAtomicSetsAndKeepOpaqueMetadata() {
        var repo = new MongoFeedbackRepository(store);
        var feedback =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.styling.usecase.RecordFashionFeedbackUseCase(
                                repo, repo));
        var value =
                new com.miroir.domain.styling.FashionPreferenceFeedback(
                        "u",
                        "liked",
                        List.of("p"),
                        List.of("casual"),
                        List.of("blue"),
                        List.of("Top"),
                        "regular",
                        Instant.now());
        feedback.execute(
                value,
                new com.miroir.application.styling.model.FashionFeedbackMetadata(
                        com.miroir.domain.shared.Change.unchanged(),
                        com.miroir.domain.shared.Change.set("Test")));
        feedback.execute(
                value,
                new com.miroir.application.styling.model.FashionFeedbackMetadata(
                        com.miroir.domain.shared.Change.unchanged(),
                        com.miroir.domain.shared.Change.set("Test")));
        var row = repo.memory("u");
        assertEquals(List.of("casual"), row.get("likedStyles"));
        assertEquals(List.of("blue"), row.get("favoriteColors"));
        assertEquals("regular", row.get("fitPreference"));
        assertEquals(2, store.count("fashion_feedback_events", m()));
    }

    @Test
    void notificationReadAndFitFeedbackRejectAnotherUsersScope() {
        var notifications = notifications(store);
        var notification =
                notifications.create("user", "u", "test", "Title", "Message", null, null);
        assertThrows(
                ApiFailure.class,
                () -> notifications.read("user", "other", text(notification, "id")));
        assertNotNull(notifications.read("user", "u", text(notification, "id")).get("readAt"));
        var repo = new MongoFeedbackRepository(store);
        var fit =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.styling.usecase.RecordFitFeedbackUseCase(
                                repo, repo));
        store.insert(
                "orders",
                m(
                        "id",
                        "order",
                        "userId",
                        "u",
                        "shopId",
                        "s",
                        "orderStatus",
                        "delivered",
                        "items",
                        List.of(m("productId", "p", "variantId", "v"))));
        assertThrows(
                ApiFailure.class,
                () -> fit.execute("other", "actor", "order", "v", "true_to_size"));
        assertNotNull(fit.execute("u", "actor", "order", "v", "true_to_size").get("_id"));
    }

    @Test
    void importJobRetainsAbsentTimestampsAndOpaqueDiagnostics() {
        var jobs = ExtendedDomainServices.jobs(store);
        var job =
                m(
                        "id",
                        "j",
                        "ownerId",
                        "owner",
                        "shopId",
                        null,
                        "status",
                        "processing",
                        "totalRows",
                        1,
                        "successCount",
                        0,
                        "failedCount",
                        0,
                        "createdAt",
                        now(),
                        "completedAt",
                        null,
                        "custom",
                        true);
        jobs.create(CatalogJob.Kind.PRODUCT_IMPORT, job);
        jobs.update(
                CatalogJob.Kind.PRODUCT_IMPORT,
                "j",
                m(
                        "status",
                        "completed",
                        "successCount",
                        1,
                        "completedAt",
                        now(),
                        "errors",
                        List.of()));
        var row = store.one("product_import_jobs", m("id", "j"));
        assertFalse(row.containsKey("updatedAt"));
        assertEquals(true, row.get("custom"));
        assertEquals("completed", row.get("status"));
        assertEquals("owner", row.get("ownerId"));
    }
}
