package com.miroir.infrastructure.mongo.billing;

import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.CatalogCacheOutboxPort;
import com.miroir.application.shared.Store;
import com.miroir.domain.billing.model.*;
import com.miroir.domain.billing.repository.SubscriptionRepository;
import com.miroir.domain.shared.Money;

import java.time.Instant;
import java.util.*;

/** Legacy BSON mapping only; activation and renewal decisions live in ShopSubscription. */
public final class MongoSubscriptionRepository
        implements SubscriptionRepository,
                com.miroir.domain.billing.repository.LegacySubscriptionRepository {
    private final Store store;
    private final CatalogCacheOutboxPort outbox;

    public MongoSubscriptionRepository(Store store) {
        this(store, CatalogCacheOutboxPort.disabled());
    }

    public MongoSubscriptionRepository(Store store, CatalogCacheOutboxPort outbox) {
        this.store = store;
        this.outbox = outbox == null ? CatalogCacheOutboxPort.disabled() : outbox;
    }

    private String nullable(Map<String, Object> d, String key) {
        return d.get(key) == null ? null : text(d, key);
    }

    private Instant instant(Object v) {
        if (v instanceof Date d) return d.toInstant();
        try {
            return Instant.parse(str(v));
        } catch (Exception e) {
            return null;
        }
    }

    public Optional<ActivationPayment> activationPayment(String id) {
        var d = store.one("payment_orders", m("id", id));
        if (d == null) return Optional.empty();
        var p = obj(d.get("planSnapshot"));
        var plan =
                new BillingPlan(
                        text(p, "code"),
                        text(p, "name"),
                        arr(p.get("features")).stream()
                                .map(com.miroir.domain.shared.Values::str)
                                .toList(),
                        new Money(number(p.get("amount"))),
                        numberValue(p.get("commissionRate")),
                        number(p.get("tryOnQuota")),
                        new Money(number(p.get("overagePrice"))));
        return Optional.of(
                new ActivationPayment(
                        id,
                        text(d, "accountId"),
                        number(d.get("orderCode")),
                        nullable(d, "previousCycleId"),
                        plan,
                        nullable(d, "grantType"),
                        nullable(d, "grantedBy"),
                        new Money(number(at(d, "quote.remainingCredit")))));
    }

    public boolean claimPayment(String id) {
        return store.update(
                        "payment_orders",
                        m("id", id, "status", m("$ne", "paid")),
                        m("$set", m("status", "activating")),
                        false,
                        false)
                > 0;
    }

    public Optional<ShopSubscription> findSubscription(String owner) {
        var d = store.one("shop_owners", m("id", owner));
        if (d == null) return Optional.empty();
        var s = obj(d.get("subscription"));
        return Optional.of(
                new ShopSubscription(
                        new ShopSubscription.State(
                                owner,
                                nullable(s, "cycleId"),
                                nullable(s, "planCode"),
                                text(s, "status"),
                                instant(s.get("expiresAt")),
                                s.get("suspendedAt") == null
                                        ? null
                                        : (instant(s.get("suspendedAt")) == null
                                                ? Instant.EPOCH
                                                : instant(s.get("suspendedAt"))),
                                s.get("pendingRenewal") != null,
                                d.get("trialUsedAt") != null,
                                s.get("overagePrice") == null
                                        ? null
                                        : new Money(number(s.get("overagePrice"))))));
    }

    public void saveActivation(ShopSubscription.Activation a, Instant time) {
        var payment = a.payment();
        var raw = store.one("payment_orders", m("id", payment.id()));
        var plan = obj(raw.get("planSnapshot"));
        var now = Date.from(time);
        var expiry = Date.from(a.expiresAt());
        if (a.renewal()) {
            store.update(
                    "shop_owners",
                    m("id", payment.ownerId()),
                    m(
                            "$set",
                            m(
                                    "subscription.pendingRenewal",
                                    m("planSnapshot", plan, "orderCode", raw.get("orderCode")),
                                    "subscription.creditBalance",
                                    payment.remainingCredit().amount(),
                                    "updatedAt",
                                    now)),
                    false,
                    false);
            store.update(
                    "payment_orders",
                    m("id", payment.id()),
                    m(
                            "$set",
                            m(
                                    "status",
                                    "paid",
                                    "paidAt",
                                    now,
                                    "subscriptionExpiresAt",
                                    expiry,
                                    "renewalScheduled",
                                    true,
                                    "updatedAt",
                                    now)),
                    false,
                    false);
            return;
        }
        var owner = store.one("shop_owners", m("id", payment.ownerId()));
        var current = obj(owner.get("subscription"));
        if (at(current, "pendingRenewal.orderCode") != null)
            store.update(
                    "payment_orders",
                    m("orderCode", at(current, "pendingRenewal.orderCode")),
                    m(
                            "$set",
                            m(
                                    "renewalScheduled",
                                    false,
                                    "supersededByOrderCode",
                                    raw.get("orderCode"))),
                    false,
                    false);
        var cycle =
                m(
                        "id",
                        a.cycleId(),
                        "ownerId",
                        payment.ownerId(),
                        "planCode",
                        plan.get("code"),
                        "planSnapshot",
                        plan,
                        "startsAt",
                        now,
                        "expiresAt",
                        expiry,
                        "anchorDay",
                        a.anchorDay(),
                        "status",
                        "open",
                        "amountPaid",
                        plan.get("amount"),
                        "commissionRate",
                        plan.get("commissionRate"),
                        "tryOnQuota",
                        plan.get("tryOnQuota"),
                        "overagePrice",
                        plan.get("overagePrice"),
                        "usedTryOns",
                        0,
                        "paymentOrderCode",
                        raw.get("orderCode"),
                        "createdAt",
                        now);
        var subscription =
                m(
                        "planCode",
                        plan.get("code"),
                        "planName",
                        plan.get("name"),
                        "features",
                        plan.get("features"),
                        "status",
                        "active",
                        "startsAt",
                        now,
                        "expiresAt",
                        expiry,
                        "cycleId",
                        a.cycleId(),
                        "amountPaid",
                        plan.get("amount"),
                        "commissionRate",
                        plan.get("commissionRate"),
                        "tryOnQuota",
                        plan.get("tryOnQuota"),
                        "overagePrice",
                        plan.get("overagePrice"),
                        "creditBalance",
                        payment.remainingCredit().amount(),
                        "lastPaymentOrderCode",
                        raw.get("orderCode"),
                        "updatedAt",
                        now);
        if (payment.grantType() != null) {
            cycle.putAll(m("grantType", payment.grantType(), "grantedBy", payment.grantedBy()));
            subscription.put("grantType", payment.grantType());
        }
        if (current.get("suspendedAt") != null)
            subscription.put("suspendedAt", current.get("suspendedAt"));
        store.insert("billing_cycles", cycle);
        var patch = m("subscription", subscription, "updatedAt", now);
        if ("trial".equals(payment.grantType())) patch.put("trialUsedAt", now);
        store.update("shop_owners", m("id", payment.ownerId()), m("$set", patch), false, false);
        store.update(
                "payment_orders",
                m("id", payment.id()),
                m(
                        "$set",
                        m(
                                "status",
                                "paid",
                                "paidAt",
                                now,
                                "subscriptionExpiresAt",
                                expiry,
                                "cycleId",
                                a.cycleId(),
                                "updatedAt",
                                now)),
                false,
                false);
        outbox.recordInvalidation("shop_owners", payment.ownerId(), time);
    }

    public Optional<ShopSubscription.PendingRenewal> pendingRenewal(String owner) {
        var o = store.one("shop_owners", m("id", owner));
        var pending = obj(at(o, "subscription.pendingRenewal"));
        if (pending.isEmpty()) return Optional.empty();
        var p = obj(pending.get("planSnapshot"));
        var plan =
                new BillingPlan(
                        text(p, "code"),
                        text(p, "name"),
                        arr(p.get("features")).stream()
                                .map(com.miroir.domain.shared.Values::str)
                                .toList(),
                        new Money(number(p.get("amount"))),
                        numberValue(p.get("commissionRate")),
                        number(p.get("tryOnQuota")),
                        new Money(number(p.get("overagePrice"))));
        return Optional.of(
                new ShopSubscription.PendingRenewal(
                        plan,
                        pending.get("orderCode") == null
                                ? null
                                : number(pending.get("orderCode"))));
    }

    public void saveRenewal(ShopSubscription.Renewal r) {
        var owner = store.one("shop_owners", m("id", r.ownerId()));
        var pending = obj(at(owner, "subscription.pendingRenewal"));
        var p = obj(pending.get("planSnapshot"));
        var now = Date.from(r.appliedAt());
        var start = Date.from(r.startsAt());
        var expiry = Date.from(r.expiresAt());
        var cycle =
                m(
                        "id",
                        r.cycleId(),
                        "ownerId",
                        r.ownerId(),
                        "planCode",
                        p.get("code"),
                        "planSnapshot",
                        p,
                        "startsAt",
                        start,
                        "expiresAt",
                        expiry,
                        "anchorDay",
                        r.anchorDay(),
                        "status",
                        "open",
                        "amountPaid",
                        p.get("amount"),
                        "commissionRate",
                        p.get("commissionRate"),
                        "tryOnQuota",
                        p.get("tryOnQuota"),
                        "overagePrice",
                        p.get("overagePrice"),
                        "usedTryOns",
                        0,
                        "paymentOrderCode",
                        pending.get("orderCode"),
                        "createdAt",
                        now);
        store.insert("billing_cycles", cycle);
        var subscription =
                m(
                        "planCode",
                        p.get("code"),
                        "planName",
                        p.get("name"),
                        "features",
                        p.get("features"),
                        "status",
                        "active",
                        "startsAt",
                        start,
                        "expiresAt",
                        expiry,
                        "cycleId",
                        r.cycleId(),
                        "amountPaid",
                        p.get("amount"),
                        "commissionRate",
                        p.get("commissionRate"),
                        "tryOnQuota",
                        p.get("tryOnQuota"),
                        "overagePrice",
                        p.get("overagePrice"),
                        "creditBalance",
                        number(at(owner, "subscription.creditBalance")),
                        "lastPaymentOrderCode",
                        pending.get("orderCode"),
                        "updatedAt",
                        now);
        if (at(owner, "subscription.suspendedAt") != null)
            subscription.put("suspendedAt", at(owner, "subscription.suspendedAt"));
        com.miroir.domain.shared.DomainViolation.require(
                store.update(
                                "shop_owners",
                                m("id", r.ownerId(), "subscription.cycleId", r.previousCycleId()),
                                m("$set", m("subscription", subscription)),
                                false,
                                false)
                        > 0,
                com.miroir.domain.shared.DomainViolation.Kind.CONFLICT,
                "Subscription changed while renewing.");
        outbox.recordInvalidation("shop_owners", r.ownerId(), r.appliedAt());
    }

    public Optional<LegacySubscription> findLegacy(String ownerId) {
        var owner = store.one("shop_owners", m("id", ownerId));
        if (owner == null) return Optional.empty();
        var sub = obj(owner.get("subscription"));
        return Optional.of(
                new LegacySubscription(
                        ownerId,
                        text(sub, "planCode"),
                        sub.get("cycleId") == null ? null : text(sub, "cycleId"),
                        text(sub, "status"),
                        instant(sub.get("expiresAt"))));
    }

    public void saveMigration(LegacySubscription.Migration migration) {
        var owner =
                store.one(
                        "shop_owners",
                        m(
                                "id",
                                migration.ownerId(),
                                "subscription.planCode",
                                "SHOP_OWNER_MONTHLY",
                                "subscription.cycleId",
                                null));
        com.miroir.domain.shared.DomainViolation.require(
                owner != null,
                com.miroir.domain.shared.DomainViolation.Kind.CONFLICT,
                "Subscription changed while migrating.");
        var sub = copy(obj(owner.get("subscription")));
        sub.putAll(
                m(
                        "planCode",
                        "GROWTH",
                        "cycleId",
                        migration.cycleId(),
                        "startsAt",
                        Date.from(migration.startsAt()),
                        "tryOnQuota",
                        migration.quota(),
                        "overagePrice",
                        2500,
                        "commissionRate",
                        0,
                        "amountPaid",
                        349000,
                        "migratedFrom",
                        "SHOP_OWNER_MONTHLY"));
        var now = Date.from(migration.migratedAt());
        store.update(
                "billing_cycles",
                m("id", migration.cycleId()),
                m(
                        "$setOnInsert",
                        m(
                                "id",
                                migration.cycleId(),
                                "ownerId",
                                migration.ownerId(),
                                "planCode",
                                "GROWTH",
                                "startsAt",
                                Date.from(migration.startsAt()),
                                "expiresAt",
                                Date.from(migration.expiresAt()),
                                "status",
                                "open",
                                "amountPaid",
                                349000,
                                "commissionRate",
                                0,
                                "tryOnQuota",
                                migration.quota(),
                                "overagePrice",
                                2500,
                                "usedTryOns",
                                0,
                                "createdAt",
                                now)),
                false,
                true);
        com.miroir.domain.shared.DomainViolation.require(
                store.update(
                                "shop_owners",
                                m(
                                        "id",
                                        migration.ownerId(),
                                        "subscription.planCode",
                                        "SHOP_OWNER_MONTHLY",
                                        "subscription.cycleId",
                                        null),
                                m("$set", m("subscription", sub)),
                                false,
                                false)
                        > 0,
                com.miroir.domain.shared.DomainViolation.Kind.CONFLICT,
                "Subscription changed while migrating.");
        outbox.recordInvalidation("shop_owners", migration.ownerId(), migration.migratedAt());
    }
}
