package com.miroir.infrastructure.mongo.billing;

import static com.miroir.domain.shared.DomainViolation.*;

import com.miroir.application.billing.PaymentCheckoutDetailsPort;
import com.miroir.application.billing.model.*;
import com.miroir.domain.billing.model.PaymentCheckout;
import com.miroir.domain.billing.repository.PaymentCheckoutRepository;
import com.miroir.domain.shared.Money;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Instant;
import java.util.*;

public final class MongoPaymentCheckoutRepository
        implements PaymentCheckoutRepository, PaymentCheckoutDetailsPort {
    private final MongoTemplate mongo;

    public MongoPaymentCheckoutRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    private Query id(String id) {
        return Query.query(Criteria.where("businessId").is(id));
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    public Optional<PaymentCheckout> find(String id) {
        var row = mongo.findOne(id(id), PaymentOrderDocument.class);
        if (row == null) return Optional.empty();
        return Optional.of(
                new PaymentCheckout(
                        new PaymentCheckout.State(
                                id,
                                row.orderCode() == null ? 0 : row.orderCode(),
                                text(row.accountId()),
                                text(row.accountType()),
                                text(row.planCode()),
                                new Money(row.amount() == null ? 0 : row.amount()),
                                text(row.status()),
                                row.invoiceId(),
                                row.previousCycleId())));
    }

    public void save(PaymentCheckout root) {
        if (!root.changed() && !root.snapshotChanged()) return;
        var patch = new Update();
        if (root.changed()) {
            patch.set("status", root.status());
            if (root.updatedAt() != null) patch.set("updatedAt", root.updatedAt());
            if (root.paidAt() != null) patch.set("paidAt", root.paidAt());
        }
        if (root.snapshotChanged())
            patch.set("planCode", root.planCode()).set("previousCycleId", root.previousCycleId());
        var query =
                Query.query(
                        Criteria.where("businessId")
                                .is(root.id())
                                .and("status")
                                .is(root.original().status()));
        long changed =
                mongo.updateFirst(query, patch, PaymentOrderDocument.class).getModifiedCount();
        require(
                changed > 0 || mongo.exists(query, PaymentOrderDocument.class),
                Kind.CONFLICT,
                "Payment state changed; reload and try again.");
    }

    public PaymentOrderView insert(PaymentCheckout root, PaymentOrderDraft draft) {
        var document = PaymentOrderCodec.document(draft);
        mongo.insert(document, "payment_orders");
        return PaymentOrderCodec.view(document);
    }

    public void link(String id, PaymentLinkResult response, Instant now) {
        var patch = new Update().set("payosRaw", response.providerData()).set("updatedAt", now);
        if (response.checkoutUrlDefined()) patch.set("checkoutUrl", response.checkoutUrl());
        if (response.paymentLinkIdDefined()) patch.set("paymentLinkId", response.paymentLinkId());
        mongo.updateFirst(id(id), patch, PaymentOrderDocument.class);
    }

    private void audit(String id, String field, Object value) {
        mongo.updateFirst(id(id), new Update().set(field, value), PaymentOrderDocument.class);
    }

    public void failure(String id, String message) {
        audit(id, "failureMessage", message);
    }

    public void webhook(String id, Map<String, Object> raw) {
        audit(id, "webhookRaw", raw);
    }

    public void providerStatus(String id, Map<String, Object> raw) {
        audit(id, "payosStatusRaw", raw);
    }

    public void paymentReceived(String id, Map<String, Object> raw) {
        audit(id, "paymentRaw", raw);
    }

    public boolean lacksSnapshot(String id) {
        return mongo.exists(
                Query.query(Criteria.where("businessId").is(id).and("planSnapshot").exists(false)),
                PaymentOrderDocument.class);
    }

    public void legacySnapshot(String id, PaymentPlanMigration snapshot) {
        var query =
                Query.query(Criteria.where("businessId").is(id).and("planSnapshot").exists(false));
        var quote = new org.bson.Document("remainingCredit", snapshot.remainingCredit());
        mongo.updateFirst(
                query,
                new Update()
                        .set("planSnapshot", BillingDocuments.offer(snapshot.plan()))
                        .set("quote", quote),
                PaymentOrderDocument.class);
    }
}
