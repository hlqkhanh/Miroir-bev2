package com.miroir.infrastructure.mongo.billing;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.billing.PaymentQueries;
import com.miroir.application.billing.model.*;

import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.util.*;

public final class MongoPaymentQueries implements PaymentQueries {
    private final MongoTemplate mongo;

    public MongoPaymentQueries(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    private Optional<PaymentOrderView> find(Query query) {
        return Optional.ofNullable(mongo.findOne(query, Document.class, "payment_orders"))
                .map(PaymentOrderCodec::view);
    }

    public Optional<PaymentOrderView> byId(String id) {
        return find(Query.query(Criteria.where("id").is(id)));
    }

    public Optional<PaymentOrderView> byCode(long code) {
        return find(Query.query(Criteria.where("orderCode").is(code)));
    }

    public Optional<PaymentOrderView> latestPending(String accountId, String invoiceId) {
        return find(
                Query.query(
                                Criteria.where("accountId")
                                        .is(accountId)
                                        .and("status")
                                        .is("pending")
                                        .and("invoiceId")
                                        .is(invoiceId))
                        .with(Sort.by(Sort.Direction.DESC, "createdAt"))
                        .limit(1));
    }

    public boolean hasPending(String accountId) {
        return mongo.exists(
                Query.query(Criteria.where("accountId").is(accountId).and("status").is("pending")),
                "payment_orders");
    }

    public Optional<Invoice> payableInvoice(String invoiceId, String ownerId) {
        var row =
                mongo.findOne(
                        Query.query(
                                Criteria.where("id")
                                        .is(invoiceId)
                                        .and("ownerId")
                                        .is(ownerId)
                                        .and("status")
                                        .in("unpaid", "overdue")),
                        Document.class,
                        "billing_invoices");
        return row == null
                ? Optional.empty()
                : Optional.of(new Invoice(text(row, "id"), number(row.get("amount"))));
    }

    public Map<String, Object> presentation(PaymentOrderView order, PaymentResponseUpdate changes) {
        return PaymentOrderCodec.presentation(order, changes);
    }

    public Map<String, Object> publicStatus(PaymentOrderView order, PaymentResponseUpdate changes) {
        return pick(
                presentation(order, changes),
                "orderCode",
                "accountType",
                "planCode",
                "amount",
                "status",
                "checkoutUrl",
                "paidAt",
                "subscriptionExpiresAt");
    }
}
