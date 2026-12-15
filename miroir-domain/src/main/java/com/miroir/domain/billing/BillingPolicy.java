package com.miroir.domain.billing;

import static com.miroir.domain.shared.Values.*;

import java.time.*;
import java.util.*;

public final class BillingPolicy {
    private BillingPolicy() {}

    public static long overage(long before, long added, long quota) {
        return Math.max(0, before + added - quota) - Math.max(0, before - quota);
    }

    public static long commission(
            long subtotal, double rate, String order, String payment, long refunded) {
        if (!"delivered".equals(order) || !Set.of("paid", "refunded").contains(payment)) return 0;
        return Math.max(
                0,
                Math.round(
                        Math.max(0, subtotal - ("refunded".equals(payment) ? subtotal : refunded))
                                * rate));
    }

    public static Date addMonth(Date date, int anchorDay) {
        var utc = date.toInstant().atZone(ZoneOffset.UTC);
        var target = utc.withDayOfMonth(1).plusMonths(1);
        return Date.from(
                target.withDayOfMonth(Math.min(anchorDay, target.toLocalDate().lengthOfMonth()))
                        .toInstant());
    }

    public static Map<String, Object> plan(String code) {
        String c = SubscriptionPolicy.normalize(code);
        boolean growth = "GROWTH".equals(c);
        long amount =
                switch (c) {
                    case "STARTER_A" -> 99000;
                    case "STARTER_B" -> 199000;
                    case "GROWTH" -> 349000;
                    default -> -1;
                };
        if (amount < 0) return null;
        String name = growth ? "Growth" : "STARTER_A".equals(c) ? "Starter A" : "Starter B";
        return m(
                "code",
                c,
                "accountType",
                "shop_owner",
                "name",
                name,
                "description",
                name,
                "amount",
                amount,
                "durationMonths",
                1,
                "durationDays",
                30,
                "commissionRate",
                "STARTER_A".equals(c) ? 0.025 : 0,
                "tryOnQuota",
                growth ? 60 : 30,
                "overagePrice",
                growth ? 2500 : 3000,
                "tier",
                growth ? "growth" : "basic",
                "features",
                SubscriptionPolicy.features(c));
    }

    public static Map<String, Object> quote(
            Map<String, Object> owner, Map<String, Object> plan, boolean force, Date now) {
        var current = obj(owner.get("subscription"));
        boolean active = SubscriptionPolicy.active(current),
                changing =
                        active
                                && (force
                                        || !Objects.equals(
                                                SubscriptionPolicy.normalize(
                                                        current.get("planCode")),
                                                plan.get("code")));
        Date expires = current.get("expiresAt") instanceof Date d ? d : now;
        long remaining = changing ? Math.max(0, expires.getTime() - now.getTime()) : 0;
        Date starts =
                current.get("startsAt") instanceof Date d
                        ? d
                        : new Date(expires.getTime() - 30 * 86400000L);
        long duration = changing ? Math.max(1, expires.getTime() - starts.getTime()) : 1;
        var oldPlan = plan(SubscriptionPolicy.normalize(current.get("planCode")));
        long paid =
                number(
                        current.getOrDefault(
                                "amountPaid", oldPlan == null ? 0 : oldPlan.get("amount")));
        long prorated =
                changing ? Math.max(0, Math.round(paid * (double) remaining / duration)) : 0;
        long credit = Math.max(0, number(current.get("creditBalance"))),
                prepaid =
                        changing || !active
                                ? Math.max(
                                        0,
                                        number(at(current, "pendingRenewal.planSnapshot.amount")))
                                : 0;
        long applied = Math.min(number(plan.get("amount")), prorated + credit + prepaid);
        String old = SubscriptionPolicy.normalize(current.get("planCode"));
        return m(
                "planCode",
                plan.get("code"),
                "oldPlanCode",
                old.isBlank() ? null : old,
                "planAmount",
                plan.get("amount"),
                "proratedCredit",
                prorated,
                "existingCredit",
                credit,
                "prepaidRenewalCredit",
                prepaid,
                "appliedCredit",
                applied,
                "payable",
                number(plan.get("amount")) - applied,
                "remainingCredit",
                prorated + credit + prepaid - applied,
                "quotedAt",
                now);
    }
}
