package com.miroir.infrastructure.mongo.billing;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.billing.BillingQueries;
import com.miroir.application.billing.model.BillingAccount;
import com.miroir.application.shared.Store;
import com.miroir.domain.billing.SubscriptionPolicy;
import com.miroir.domain.billing.model.*;

import java.time.Instant;
import java.util.*;

public final class MongoBillingQueries implements BillingQueries {
    private final Store store;

    public MongoBillingQueries(Store store) {
        this.store = store;
    }

    private String nullable(Map<String, Object> row, String field) {
        return row.get(field) == null ? null : str(row.get(field));
    }

    private Instant date(Object value) {
        return value instanceof Date date ? date.toInstant() : null;
    }

    private Instant expiry(Object value) {
        if (value instanceof Date date) return date.toInstant();
        try {
            return Instant.parse(str(value));
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public Optional<BillingAccount> account(String ownerId) {
        var owner = store.one("shop_owners", m("id", ownerId));
        if (owner == null) return Optional.empty();
        var terms = obj(owner.get("subscription"));
        var credits =
                new SubscriptionCredits(
                        text(terms, "planCode"),
                        text(terms, "status"),
                        expiry(terms.get("expiresAt")),
                        date(terms.get("expiresAt")),
                        date(terms.get("startsAt")),
                        number(terms.get("amountPaid")),
                        terms.containsKey("amountPaid"),
                        number(terms.get("creditBalance")),
                        number(at(terms, "pendingRenewal.planSnapshot.amount")));
        return Optional.of(
                new BillingAccount(
                        text(owner, "id"),
                        nullable(owner, "name"),
                        nullable(owner, "email"),
                        text(owner, "status"),
                        "shop_owner",
                        nullable(terms, "cycleId"),
                        terms.get("pendingRenewal") != null,
                        terms.get("suspendedAt") != null,
                        credits));
    }

    public Optional<Shop> shop(String shopId) {
        var shop = store.one("shops", m("id", shopId));
        return shop == null
                ? Optional.empty()
                : Optional.of(
                        new Shop(text(shop, "id"), text(shop, "ownerId"), text(shop, "status")));
    }

    public PlanOverride planOverride(String code) {
        var row = store.one("payment_plans", m("code", code));
        if (row == null) return new PlanOverride(null, null, null, null);
        var features =
                row.get("features") instanceof List<?> list
                        ? list.stream().map(value -> value == null ? null : str(value)).toList()
                        : null;
        Long amount = null;
        if (row.get("amount") instanceof Number number
                && number.doubleValue() >= 0
                && number.doubleValue() == number.longValue()) amount = number.longValue();
        return new PlanOverride(
                nullable(row, "name"), nullable(row, "description"), features, amount);
    }

    public Map<String, Object> planPresentation(BillingOffer plan) {
        if (plan == null) return null;
        var result =
                m(
                        "code",
                        plan.code(),
                        "accountType",
                        plan.accountType(),
                        "name",
                        plan.name(),
                        "description",
                        plan.description(),
                        "amount",
                        plan.amount(),
                        "durationMonths",
                        plan.durationMonths(),
                        "durationDays",
                        plan.durationDays(),
                        "commissionRate",
                        plan.commissionRate(),
                        "tryOnQuota",
                        plan.tryOnQuota(),
                        "overagePrice",
                        plan.overagePrice(),
                        "tier",
                        plan.tier(),
                        "features",
                        plan.features(),
                        "trialEnabled",
                        false,
                        "defaultAmount",
                        plan.defaultAmount(),
                        "defaultDurationDays",
                        plan.defaultDurationDays());
        if (plan.catalogAmount() != null) result.put("catalogAmount", plan.catalogAmount());
        return result;
    }

    public Map<String, Object> quotePresentation(BillingQuote quote) {
        return m(
                "planCode",
                quote.planCode(),
                "oldPlanCode",
                quote.oldPlanCode(),
                "planAmount",
                quote.planAmount(),
                "proratedCredit",
                quote.proratedCredit(),
                "existingCredit",
                quote.existingCredit(),
                "prepaidRenewalCredit",
                quote.prepaidRenewalCredit(),
                "appliedCredit",
                quote.appliedCredit(),
                "payable",
                quote.payable(),
                "remainingCredit",
                quote.remainingCredit(),
                "quotedAt",
                Date.from(quote.quotedAt()));
    }

    public Map<String, Object> profilePresentation(BillingAccount account) {
        var owner = store.one("shop_owners", m("id", account.id()));
        var terms = obj(owner == null ? null : owner.get("subscription"));
        var cycle =
                account.cycleId() == null
                        ? null
                        : store.one("billing_cycles", m("id", account.cycleId()));
        long used = cycle == null ? 0 : number(cycle.get("usedTryOns")),
                quota = cycle == null ? 0 : number(cycle.get("tryOnQuota"));
        long estimated =
                store
                        .find(
                                "billing_entries",
                                m("ownerId", account.id(), "invoiceId", null),
                                m(),
                                0,
                                0)
                        .stream()
                        .mapToLong(row -> number(row.get("amount")))
                        .sum();
        long outstanding =
                store
                        .find(
                                "billing_invoices",
                                m(
                                        "ownerId",
                                        account.id(),
                                        "status",
                                        m("$in", List.of("unpaid", "overdue"))),
                                m(),
                                0,
                                0)
                        .stream()
                        .mapToLong(row -> number(row.get("amount")))
                        .sum();
        var summary = SubscriptionPolicy.summary("shop_owner", terms);
        summary.put(
                "usage",
                m(
                        "used",
                        used,
                        "quota",
                        quota,
                        "overage",
                        Math.max(0, used - quota),
                        "estimatedFees",
                        estimated,
                        "outstanding",
                        outstanding));
        summary.put("trialEligible", false);
        return summary;
    }

    public List<Map<String, Object>> invoicePresentations(String ownerId) {
        return store.find("billing_invoices", m("ownerId", ownerId), m("createdAt", -1), 0, 0);
    }
}
