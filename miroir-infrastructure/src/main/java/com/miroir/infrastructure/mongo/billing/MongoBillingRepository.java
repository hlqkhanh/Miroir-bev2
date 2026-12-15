package com.miroir.infrastructure.mongo.billing;

import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.shared.DomainViolation.*;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.billing.BillingViewPort;
import com.miroir.application.catalog.CatalogCacheOutboxPort;
import com.miroir.application.shared.Store;
import com.miroir.domain.billing.model.*;
import com.miroir.domain.billing.repository.*;
import com.miroir.domain.shared.Money;

import java.time.Instant;
import java.util.*;

public final class MongoBillingRepository
        implements BillingCycleRepository,
                TryOnTaskRepository,
                BillingLedgerRepository,
                BillingInvoiceRepository,
                CommissionRepository,
                BillingViewPort {
    private final Store store;
    private final CatalogCacheOutboxPort outbox;

    public MongoBillingRepository(Store store) {
        this(store, CatalogCacheOutboxPort.disabled());
    }

    public MongoBillingRepository(Store store, CatalogCacheOutboxPort outbox) {
        this.store = store;
        this.outbox = outbox == null ? CatalogCacheOutboxPort.disabled() : outbox;
    }

    private Instant instant(Object x) {
        return x instanceof Date d ? d.toInstant() : null;
    }

    public Optional<BillingCycle> findCycle(String id) {
        var d = store.one("billing_cycles", m("id", id));
        if (d == null) return Optional.empty();
        var starts = instant(d.get("startsAt"));
        int anchor =
                d.get("anchorDay") == null
                        ? (starts == null
                                ? 1
                                : starts.atZone(java.time.ZoneOffset.UTC).getDayOfMonth())
                        : (int) number(d.get("anchorDay"));
        return Optional.of(
                new BillingCycle(
                        id,
                        text(d, "ownerId"),
                        number(d.get("usedTryOns")),
                        number(d.get("tryOnQuota")),
                        starts,
                        instant(d.get("expiresAt")),
                        anchor,
                        text(d, "status"),
                        d.containsKey("reminderSentAt")));
    }

    public boolean saveLifecycle(BillingCycle c) {
        var patch = m();
        var filter = m("id", c.id(), "status", c.originalStatus());
        if (c.closedAt() != null)
            patch.putAll(m("status", c.status(), "closedAt", Date.from(c.closedAt())));
        if (c.reminderAt() != null) {
            patch.put("reminderSentAt", Date.from(c.reminderAt()));
            filter.put("reminderSentAt", m("$exists", false));
        }
        return !patch.isEmpty()
                && store.update("billing_cycles", filter, m("$set", patch), false, false) > 0;
    }

    public Optional<TryOnBillingTask> findTask(String id) {
        var d = store.one("billing_tryon_tasks", m("taskId", id));
        return d == null
                ? Optional.empty()
                : Optional.of(
                        new TryOnBillingTask(
                                id,
                                d.get("ownerId") == null ? null : text(d, "ownerId"),
                                d.get("cycleId") == null ? null : text(d, "cycleId"),
                                d.get("overagePrice") == null
                                        ? null
                                        : new Money(number(d.get("overagePrice"))),
                                number(d.get("settledCount"))));
    }

    public void saveUsage(BillingCycle c) {
        var filter = m("id", c.id());
        if (c.originalUsage() == 0)
            filter.put("$or", List.of(m("usedTryOns", 0), m("usedTryOns", m("$exists", false))));
        else filter.put("usedTryOns", c.originalUsage());
        require(
                store.update(
                                "billing_cycles",
                                filter,
                                m("$inc", m("usedTryOns", c.used() - c.originalUsage())),
                                false,
                                false)
                        > 0,
                Kind.CONFLICT,
                "Billing usage changed; retry settlement.");
    }

    public void register(TryOnRegistration r) {
        store.update(
                "billing_tryon_tasks",
                m("taskId", r.taskId()),
                m(
                        "$setOnInsert",
                        m(
                                "taskId",
                                r.taskId(),
                                "shopId",
                                r.shopId(),
                                "productId",
                                r.productId(),
                                "userId",
                                r.userId(),
                                "ownerId",
                                r.ownerId(),
                                "cycleId",
                                r.cycleId(),
                                "overagePrice",
                                r.overagePrice() == null ? null : r.overagePrice().amount(),
                                "settledCount",
                                0,
                                "createdAt",
                                Date.from(r.createdAt()))),
                false,
                true);
    }

    public void saveSettlement(TryOnBillingTask t, Instant now) {
        var filter = m("taskId", t.taskId());
        if (t.originalSettled() == 0)
            filter.put(
                    "$or", List.of(m("settledCount", 0), m("settledCount", m("$exists", false))));
        else filter.put("settledCount", t.originalSettled());
        require(
                store.update(
                                "billing_tryon_tasks",
                                filter,
                                m(
                                        "$set",
                                        m(
                                                "settledCount",
                                                t.settled(),
                                                "settledAt",
                                                Date.from(now),
                                                "completedAt",
                                                Date.from(now))),
                                false,
                                false)
                        > 0,
                Kind.CONFLICT,
                "Billing task changed; retry settlement.");
    }

    public void append(LedgerEntry e) {
        var doc =
                m(
                        "id",
                        e.id(),
                        "ownerId",
                        e.ownerId(),
                        "cycleId",
                        e.cycleId(),
                        "type",
                        e.type(),
                        "referenceId",
                        e.referenceId(),
                        "amount",
                        e.amount().amount(),
                        "invoiceId",
                        null,
                        "createdAt",
                        Date.from(e.createdAt()));
        if (e.revision() != null) doc.put("revision", e.revision());
        if (e.quantity() != null) doc.put("quantity", e.quantity());
        if (e.unitPrice() != null || "tryon_overage".equals(e.type()))
            doc.put("unitPrice", e.unitPrice() == null ? null : e.unitPrice().amount());
        store.insert("billing_entries", doc);
    }

    private LedgerEntry entry(Map<String, Object> d) {
        return new LedgerEntry(
                text(d, "id"),
                text(d, "ownerId"),
                d.get("cycleId") == null ? null : text(d, "cycleId"),
                text(d, "type"),
                d.get("referenceId") == null ? null : text(d, "referenceId"),
                d.get("revision") == null ? null : number(d.get("revision")),
                d.get("quantity") == null ? null : number(d.get("quantity")),
                d.get("unitPrice") == null ? null : new Money(number(d.get("unitPrice"))),
                new Money(number(d.get("amount"))),
                instant(d.get("createdAt")));
    }

    public List<LedgerEntry> unbilled(String owner, List<String> cycles) {
        var filter = m("ownerId", owner, "invoiceId", null);
        if (cycles != null) filter.put("cycleId", m("$in", cycles));
        return store.find("billing_entries", filter, m(), 0, 0).stream().map(this::entry).toList();
    }

    public Optional<BillingInvoice> findInvoice(String id) {
        var d = store.one("billing_invoices", m("id", id));
        if (d == null) return Optional.empty();
        return Optional.of(
                new BillingInvoice(
                        id,
                        text(d, "ownerId"),
                        text(d, "cycleId"),
                        List.of(),
                        new Money(number(d.get("amount"))),
                        instant(d.get("issuedAt")),
                        instant(d.get("dueAt")),
                        BillingInvoice.Status.valueOf(text(d, "status").toUpperCase(Locale.ROOT))));
    }

    public void issue(BillingInvoice i) {
        var lines =
                i.entries().stream()
                        .map(
                                e ->
                                        m(
                                                "id",
                                                e.id(),
                                                "type",
                                                e.type(),
                                                "amount",
                                                e.amount().amount(),
                                                "referenceId",
                                                e.referenceId(),
                                                "sourceCycleId",
                                                e.cycleId()))
                        .toList();
        store.insert(
                "billing_invoices",
                m(
                        "id",
                        i.id(),
                        "ownerId",
                        i.ownerId(),
                        "cycleId",
                        i.cycleId(),
                        "entries",
                        lines,
                        "amount",
                        i.amount().amount(),
                        "status",
                        "unpaid",
                        "issuedAt",
                        Date.from(i.issuedAt()),
                        "dueAt",
                        Date.from(i.dueAt()),
                        "createdAt",
                        Date.from(i.issuedAt())));
        long claimed =
                store.update(
                        "billing_entries",
                        m(
                                "id",
                                m("$in", i.entries().stream().map(LedgerEntry::id).toList()),
                                "invoiceId",
                                null),
                        m("$set", m("invoiceId", i.id())),
                        true,
                        false);
        require(
                claimed == i.entries().size(),
                Kind.CONFLICT,
                "Billing entries changed; retry invoice creation.");
    }

    public boolean saveOverdue(BillingInvoice i, Instant now) {
        boolean claimed =
                store.update(
                                "billing_invoices",
                                m("id", i.id(), "status", "unpaid"),
                                m("$set", m("status", "overdue")),
                                false,
                                false)
                        > 0;
        if (claimed) {
            store.update(
                    "shop_owners",
                    m("id", i.ownerId(), "subscription.suspendedAt", m("$exists", false)),
                    m("$set", m("subscription.suspendedAt", Date.from(now))),
                    false,
                    false);
            outbox.recordInvalidation("shop_owners", i.ownerId(), now);
        }
        return claimed;
    }

    public void savePaid(BillingInvoice i) {
        store.update(
                "billing_invoices",
                m("id", i.id(), "status", m("$ne", "paid")),
                m(
                        "$set",
                        m(
                                "status",
                                "paid",
                                "paidAt",
                                Date.from(i.paidAt()),
                                "paymentOrderCode",
                                i.paymentOrderCode())),
                false,
                false);
        if (store.count("billing_invoices", m("ownerId", i.ownerId(), "status", "overdue")) == 0) {
            store.update(
                    "shop_owners",
                    m("id", i.ownerId()),
                    m("$unset", m("subscription.suspendedAt", "")),
                    false,
                    false);
            outbox.recordInvalidation("shop_owners", i.ownerId(), i.paidAt());
        }
    }

    public Optional<CommissionAccount> findCommission(String id) {
        var d = store.one("orders", m("id", id));
        if (d == null) return Optional.empty();
        long refunds =
                "refunded".equals(d.get("paymentStatus"))
                        ? number(d.get("subtotal"))
                        : store
                                .find(
                                        "order_returns",
                                        m("orderId", id, "status", "refunded"),
                                        m(),
                                        0,
                                        0)
                                .stream()
                                .mapToLong(r -> number(r.get("refundAmount")))
                                .sum();
        return Optional.of(
                new CommissionAccount(
                        id,
                        d.get("ownerIdSnapshot") == null ? null : text(d, "ownerIdSnapshot"),
                        d.get("billingCycleIdSnapshot") == null
                                ? null
                                : text(d, "billingCycleIdSnapshot"),
                        number(d.get("subtotal")),
                        number(d.get("discountAmount")),
                        refunds,
                        numberValue(d.get("commissionRateSnapshot")),
                        text(d, "orderStatus"),
                        text(d, "paymentStatus"),
                        number(d.get("billingAccruedCommission")),
                        number(d.get("billingCommissionRevision"))));
    }

    public void saveCommission(CommissionAccount a) {
        var update = m("$unset", m("billingSyncNeededAt", ""));
        if (a.revision() != a.originalRevision())
            update.put(
                    "$set",
                    m(
                            "billingAccruedCommission",
                            a.accrued(),
                            "billingCommissionRevision",
                            a.revision()));
        store.update("orders", m("id", a.orderId()), update, false, false);
    }

    public Map<String, Object> invoice(String id) {
        return store.one("billing_invoices", m("id", id));
    }
}
