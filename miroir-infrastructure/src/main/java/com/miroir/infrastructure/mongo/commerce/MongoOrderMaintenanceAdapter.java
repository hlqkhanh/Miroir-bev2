package com.miroir.infrastructure.mongo.commerce;

import static com.miroir.domain.shared.Values.*;
import com.miroir.application.commerce.OrderMaintenancePort;
import com.miroir.application.shared.Store;
import com.miroir.domain.commerce.model.TransferOverdueNotice;
import java.time.Instant;
import java.util.*;

public final class MongoOrderMaintenanceAdapter implements OrderMaintenancePort {
    private final Store store;

    public MongoOrderMaintenanceAdapter(Store store) {
        this.store = store;
    }

    public List<String> expiredOrderIds(Instant now) {
        var date = Date.from(now);
        return store
                .find(
                        "orders",
                        m(
                                "orderStatus",
                                m("$in", List.of("pending_confirmation", "confirmed")),
                                "paymentStatus",
                                m("$ne", "pending_verification"),
                                "$or",
                                List.of(
                                        m(
                                                "orderStatus",
                                                "pending_confirmation",
                                                "expiresAt",
                                                m("$lte", date),
                                                "transferReportedAt",
                                                null),
                                        m(
                                                "orderStatus",
                                                "confirmed",
                                                "paymentDueAt",
                                                m("$lte", date)))),
                        m(),
                        0,
                        0)
                .stream()
                .map(o -> text(o, "id"))
                .toList();
    }

    public List<String> overdueTransferIds(Instant now) {
        return store
                .find(
                        "orders",
                        m(
                                "orderStatus",
                                "pending_confirmation",
                                "paymentStatus",
                                "pending_verification",
                                "expiresAt",
                                m("$lte", Date.from(now)),
                                "transferOverdueNotifiedAt",
                                null),
                        m(),
                        0,
                        100)
                .stream()
                .map(o -> text(o, "id"))
                .toList();
    }

    public Optional<TransferOverdueNotice> transferNotice(String id) {
        var o = store.one("orders", m("id", id));
        if (o == null) return Optional.empty();
        var shop = store.one("shops", m("id", o.get("shopId")));
        return Optional.of(
                new TransferOverdueNotice(
                        id,
                        text(shop, "ownerId"),
                        text(o, "orderCode"),
                        text(o, "orderStatus"),
                        text(o, "paymentStatus"),
                        o.get("expiresAt") instanceof Date d ? d.toInstant() : null,
                        o.get("transferOverdueNotifiedAt") != null));
    }

    public boolean claimTransferNotice(TransferOverdueNotice notice, Instant now) {
        return store.update(
                        "orders",
                        m(
                                "id",
                                notice.orderId(),
                                "orderStatus",
                                "pending_confirmation",
                                "paymentStatus",
                                "pending_verification",
                                "expiresAt",
                                m("$lte", Date.from(now)),
                                "transferOverdueNotifiedAt",
                                null),
                        m(
                                "$set",
                                m(
                                        "transferOverdueNotifiedAt",
                                        Date.from(now),
                                        "updatedAt",
                                        Date.from(now))),
                        false,
                        false)
                > 0;
    }
}
