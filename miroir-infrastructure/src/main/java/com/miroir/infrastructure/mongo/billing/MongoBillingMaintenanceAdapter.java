package com.miroir.infrastructure.mongo.billing;

import static com.miroir.domain.shared.Values.*;
import com.miroir.application.billing.BillingMaintenancePort;
import com.miroir.application.shared.Store;
import com.miroir.domain.billing.model.RefundBillingSync;
import java.time.*;
import java.util.*;

public final class MongoBillingMaintenanceAdapter implements BillingMaintenancePort {
    private final Store store;

    public MongoBillingMaintenanceAdapter(Store store) {
        this.store = store;
    }

    private List<String> ids(
            String collection, Map<String, Object> filter, Map<String, Object> sort, int limit) {
        return store.find(collection, filter, sort, 0, limit).stream()
                .map(r -> text(r, "id"))
                .toList();
    }

    public List<String> ordersToSync() {
        return ids(
                "orders",
                m("billingSyncNeededAt", m("$exists", true)),
                m("billingSyncNeededAt", 1),
                100);
    }

    public List<String> returnsToSync() {
        return ids(
                "order_returns",
                m("status", "refunded", "billingSyncedAt", m("$exists", false)),
                m("updatedAt", 1),
                100);
    }

    public Optional<RefundBillingSync> returnSync(String id) {
        var row = store.one("order_returns", m("id", id));
        return row == null
                ? Optional.empty()
                : Optional.of(
                        new RefundBillingSync(
                                id,
                                text(row, "orderId"),
                                text(row, "status"),
                                row.get("billingSyncedAt") instanceof Date d
                                        ? d.toInstant()
                                        : null));
    }

    public void saveReturnSync(RefundBillingSync sync) {
        store.update(
                "order_returns",
                m("id", sync.returnId(), "status", "refunded"),
                m("$set", m("billingSyncedAt", Date.from(sync.syncedAt()))),
                false,
                false);
    }

    public List<String> expiringCycles(Instant now) {
        return ids(
                "billing_cycles",
                m(
                        "status",
                        "open",
                        "reminderSentAt",
                        m("$exists", false),
                        "expiresAt",
                        m("$gt", Date.from(now), "$lte", Date.from(now.plus(Duration.ofDays(3))))),
                m(),
                0);
    }

    public List<String> expiredCycles(Instant now) {
        return ids(
                "billing_cycles",
                m("status", "open", "expiresAt", m("$lte", Date.from(now))),
                m(),
                0);
    }

    public List<String> overdueInvoices(Instant now) {
        return ids(
                "billing_invoices",
                m("status", "unpaid", "dueAt", m("$lte", Date.from(now))),
                m(),
                0);
    }

    public List<String> pendingTryOnTasks(Instant now) {
        return store
                .find(
                        "billing_tryon_tasks",
                        m(
                                "completedAt",
                                m("$exists", false),
                                "createdAt",
                                m("$gte", Date.from(now.minus(Duration.ofDays(7))))),
                        m(),
                        0,
                        20)
                .stream()
                .map(t -> text(t, "taskId"))
                .toList();
    }

    public PendingInvoices closedCycleInvoices() {
        var pending = store.find("billing_entries", m("invoiceId", null), m(), 0, 0);
        var closed =
                store
                        .find(
                                "billing_cycles",
                                m(
                                        "id",
                                        m(
                                                "$in",
                                                pending.stream()
                                                        .map(e -> e.get("cycleId"))
                                                        .filter(Objects::nonNull)
                                                        .distinct()
                                                        .toList()),
                                        "status",
                                        "closed"),
                                m(),
                                0,
                                0)
                        .stream()
                        .map(c -> text(c, "id"))
                        .toList();
        var owners =
                pending.stream()
                        .filter(e -> closed.contains(text(e, "cycleId")))
                        .map(e -> text(e, "ownerId"))
                        .distinct()
                        .toList();
        return new PendingInvoices(closed, owners);
    }
}
