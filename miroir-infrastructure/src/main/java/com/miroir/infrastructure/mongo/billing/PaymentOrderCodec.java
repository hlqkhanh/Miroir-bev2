package com.miroir.infrastructure.mongo.billing;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.billing.model.*;
import com.miroir.domain.billing.model.*;
import com.miroir.domain.shared.Money;

import org.bson.Document;

import java.time.Instant;
import java.util.*;

final class PaymentOrderCodec {
    private PaymentOrderCodec() {}

    private record Snapshot(
            PaymentCheckout.State state,
            BillingOffer plan,
            String checkoutUrl,
            long remainingCredit,
            Instant createdAt,
            Instant paidAt,
            Map<String, Object> original)
            implements PaymentOrderView {}

    private static Instant instant(Object value) {
        return value instanceof Date date ? date.toInstant() : null;
    }

    private static String nullable(Map<String, Object> row, String key) {
        return row.get(key) == null ? null : str(row.get(key));
    }

    static PaymentOrderView view(Map<String, Object> row) {
        var state =
                new PaymentCheckout.State(
                        text(row, "id"),
                        number(row.get("orderCode")),
                        text(row, "accountId"),
                        text(row, "accountType"),
                        text(row, "planCode"),
                        new Money(number(row.get("amount"))),
                        text(row, "status"),
                        nullable(row, "invoiceId"),
                        nullable(row, "previousCycleId"));
        return new Snapshot(
                state,
                row.get("planSnapshot") == null
                        ? null
                        : BillingDocuments.offer(obj(row.get("planSnapshot"))),
                nullable(row, "checkoutUrl"),
                number(at(row, "quote.remainingCredit")),
                instant(row.get("createdAt")),
                instant(row.get("paidAt")),
                copy(row));
    }

    static Document document(PaymentOrderDraft draft) {
        var state = draft.state();
        var result =
                new Document(
                        m(
                                "id",
                                state.id(),
                                "orderCode",
                                state.orderCode(),
                                "accountType",
                                state.accountType(),
                                "accountId",
                                state.accountId(),
                                "planCode",
                                state.planCode(),
                                "amount",
                                state.amount().amount(),
                                "planSnapshot",
                                BillingDocuments.offer(draft.plan()),
                                "quote",
                                BillingDocuments.quote(draft.quote()),
                                "previousCycleId",
                                state.previousCycleId(),
                                "checkoutKey",
                                draft.checkoutKey(),
                                "status",
                                state.status(),
                                "createdAt",
                                Date.from(draft.createdAt()),
                                "updatedAt",
                                Date.from(draft.updatedAt())));
        if (draft.includeInvoiceId()) result.put("invoiceId", state.invoiceId());
        if (draft.grantType() != null)
            result.putAll(m("grantType", draft.grantType(), "grantedBy", draft.grantedBy()));
        return result;
    }

    static Map<String, Object> presentation(PaymentOrderView order, PaymentResponseUpdate changes) {
        var result = copy(((Snapshot) order).original());
        if (changes.status() != null) result.put("status", changes.status());
        if (changes.paidAt() != null) result.put("paidAt", Date.from(changes.paidAt()));
        if (changes.includeExpiry())
            result.put(
                    "subscriptionExpiresAt",
                    changes.subscriptionExpiresAt() == null
                            ? null
                            : Date.from(changes.subscriptionExpiresAt()));
        if (changes.providerStatus() != null)
            result.put("payosStatusRaw", changes.providerStatus());
        if (changes.link() != null) {
            if (changes.link().checkoutUrlDefined())
                result.put("checkoutUrl", changes.link().checkoutUrl());
            if (changes.link().paymentLinkIdDefined())
                result.put("paymentLinkId", changes.link().paymentLinkId());
        }
        return result;
    }
}
