package com.miroir.infrastructure.mongo.commerce;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.commerce.*;
import com.miroir.application.shared.Store;
import com.miroir.domain.commerce.repository.CheckoutBatchRepository;
import com.miroir.domain.shared.DomainViolation;

import java.time.Instant;
import java.util.*;

public final class MongoCheckoutAdapter
        implements CheckoutBatchRepository, CheckoutQueries, OrderCostSnapshotPort {
    private final Store store;

    public MongoCheckoutAdapter(Store store) {
        this.store = store;
    }

    public void claim(String user, String key, Instant now) {
        try {
            store.insert(
                    "checkout_batches",
                    m(
                            "id",
                            id(),
                            "userId",
                            user,
                            "idempotencyKey",
                            key,
                            "createdAt",
                            Date.from(now)));
        } catch (RuntimeException e) {
            if (e.getMessage() != null && e.getMessage().contains("E11000"))
                throw new DomainViolation(
                        DomainViolation.Kind.CONFLICT,
                        "Checkout with this idempotency key is already being processed.");
            throw e;
        }
    }

    public List<Map<String, Object>> completed(String user, String key, boolean chronological) {
        return store.find(
                "orders",
                m("userId", user, "checkoutIdempotencyKey", key),
                chronological ? m("createdAt", 1) : m(),
                0,
                0);
    }

    private String nullable(Map<String, Object> row, String key) {
        return row.get(key) == null ? null : str(row.get(key));
    }

    public CheckoutQueries.Shop shop(String id) {
        var row = store.one("shops", m("id", id));
        if (row == null) return null;
        var settings = obj(row.get("paymentSettings"));
        var fields = EnumSet.noneOf(CheckoutQueries.BankField.class);
        for (var field : CheckoutQueries.BankField.values())
            if (settings.containsKey(field.key())) fields.add(field);
        return new CheckoutQueries.Shop(
                text(row, "id"),
                text(row, "ownerId"),
                nullable(row, "name"),
                row.containsKey("logoUrl") ? nullable(row, "logoUrl") : "",
                new CheckoutQueries.BankAccount(
                        yes(settings.get("bankTransferEnabled")),
                        nullable(settings, "bankName"),
                        nullable(settings, "accountHolder"),
                        nullable(settings, "accountNumber"),
                        nullable(settings, "qrImageUrl"),
                        nullable(settings, "qrImagePublicId"),
                        fields));
    }

    public CheckoutQueries.OwnerBilling owner(String id) {
        var owner = store.one("shop_owners", m("id", id));
        if (owner == null) return null;
        var terms = obj(owner.get("subscription"));
        var rate = terms.get("commissionRate");
        return new CheckoutQueries.OwnerBilling(
                nullable(terms, "cycleId"),
                nullable(terms, "planCode"),
                rate instanceof Number number ? number : null,
                terms.containsKey("commissionRate"));
    }

    public boolean orderCodeExists(String code) {
        return store.one("orders", m("orderCode", code)) != null;
    }

    public void save(String order, String shop, List<Line> lines, Instant now) {
        store.insert(
                "order_cost_snapshots",
                m(
                        "orderId",
                        order,
                        "shopId",
                        shop,
                        "items",
                        lines.stream()
                                .map(
                                        l ->
                                                m(
                                                        "variantId",
                                                        l.variantId(),
                                                        "productId",
                                                        l.productId(),
                                                        "quantity",
                                                        l.quantity(),
                                                        "costPrice",
                                                        l.legacyCostPrice()))
                                .toList(),
                        "createdAt",
                        Date.from(now)));
    }
}
