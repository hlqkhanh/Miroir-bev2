package com.miroir.domain.reporting;

import static com.miroir.domain.shared.Values.*;

import com.miroir.domain.billing.SubscriptionPolicy;
import java.util.*;

public final class RevenuePolicy {
    private RevenuePolicy() {}

    public static long money(Object value) {
        double n = com.miroir.domain.catalog.ProductPolicy.numberValue(value);
        return Double.isFinite(n) ? Math.max(0, Math.round(n)) : 0;
    }

    private static String first(Object... values) {
        for (var v : values) if (!str(v).isEmpty()) return str(v);
        return "";
    }

    private static Object nullable(String value) {
        return value.isEmpty() ? null : value;
    }

    private static Map<String, Object> totals() {
        return m(
                "planRevenue",
                0L,
                "overageRevenue",
                0L,
                "commissionRevenue",
                0L,
                "otherRevenue",
                0L,
                "total",
                0L,
                "transactions",
                0L);
    }

    private static Map<String, Object> breakdown(Map<String, Object> invoice) {
        var result = m("tryon_overage", 0L, "commission", 0L, "other", 0L);
        for (var entry : docs(invoice.get("entries"))) {
            String type =
                    java.util.Arrays.asList("tryon_overage", "commission")
                                    .contains(entry.get("type"))
                            ? text(entry, "type")
                            : "other";
            ShopAnalyticsPolicy.increment(result, type, money(entry.get("amount")));
        }
        return result;
    }

    private static Map<Object, Map<String, Object>> index(
            List<Map<String, Object>> rows, String key) {
        Map<Object, Map<String, Object>> out = new LinkedHashMap<>();
        rows.forEach(r -> out.put(r.get(key), r));
        return out;
    }

    private static Date date(Object value) {
        if (value instanceof Date d) return d;
        try {
            return Date.from(java.time.Instant.parse(str(value)));
        } catch (Exception e) {
            return new Date(0);
        }
    }

    public static Map<String, Object> summarize(
            List<Map<String, Object>> orders,
            List<Map<String, Object>> owners,
            List<Map<String, Object>> shops,
            List<Map<String, Object>> invoices,
            List<Map<String, Object>> plans) {
        var ownerMap = index(owners, "id");
        Map<Object, Map<String, Object>> shopMap = new LinkedHashMap<>();
        for (var s : shops) if (!text(s, "ownerId").isEmpty()) shopMap.put(s.get("ownerId"), s);
        var invoiceMap = index(invoices, "id");
        var planMap = index(plans, "code");
        Map<String, Map<String, Object>> planTotals = new LinkedHashMap<>();
        Map<Object, Map<String, Object>> shopTotals = new LinkedHashMap<>();
        Map<String, Map<String, Object>> dailyTotals = new LinkedHashMap<>();
        List<Map<String, Object>> transactions = new ArrayList<>();
        java.util.function.BiFunction<String, Map<String, Object>, Map<String, Object>> ensure =
                (code, snapshot) -> {
                    String normalized = SubscriptionPolicy.normalize(code);
                    return planTotals.computeIfAbsent(
                            normalized,
                            k -> {
                                var current = planMap.getOrDefault(normalized, m());
                                return m(
                                        "planCode",
                                        normalized,
                                        "planName",
                                        first(
                                                snapshot.get("name"),
                                                current.get("name"),
                                                normalized),
                                        "revenue",
                                        0L,
                                        "transactions",
                                        0L,
                                        "payingShops",
                                        new HashSet<>(),
                                        "newSubscriptions",
                                        0L,
                                        "renewals",
                                        0L,
                                        "changes",
                                        0L,
                                        "grantedSubscriptions",
                                        0L,
                                        "activeShops",
                                        0L);
                            });
                };
        for (var plan : plans) ensure.apply(text(plan, "code"), plan);
        for (var owner : owners)
            if (SubscriptionPolicy.active(obj(owner.get("subscription")))
                    && at(owner, "subscription.suspendedAt") == null) {
                String code = SubscriptionPolicy.normalize(at(owner, "subscription.planCode"));
                if (!code.isEmpty())
                    ShopAnalyticsPolicy.increment(ensure.apply(code, m()), "activeShops", 1);
            }
        for (var order : orders) {
            if (!"paid".equals(order.get("status"))
                    || money(order.get("amount")) <= 0
                    || !text(order, "grantType").isEmpty()
                    || !ownerMap.containsKey(order.get("accountId"))) continue;
            long amount = money(order.get("amount"));
            var owner = ownerMap.get(order.get("accountId"));
            var shop = shopMap.getOrDefault(order.get("accountId"), m());
            boolean invoice = !text(order, "invoiceId").isEmpty();
            var fees = breakdown(invoiceMap.getOrDefault(order.get("invoiceId"), m()));
            String planCode = invoice ? null : SubscriptionPolicy.normalize(order.get("planCode"));
            long planRevenue = invoice ? 0 : amount,
                    overage = invoice ? number(fees.get("tryon_overage")) : 0,
                    commission = invoice ? number(fees.get("commission")) : 0,
                    other = invoice ? Math.max(0, amount - overage - commission) : 0;
            Object paidAt =
                    order.get("paidAt") != null
                            ? order.get("paidAt")
                            : order.get("updatedAt") != null
                                    ? order.get("updatedAt")
                                    : order.get("createdAt");
            String key = CustomerWindow.key(date(paidAt));
            String shopName =
                    first(
                            shop.get("name"),
                            owner.get("name"),
                            owner.get("email"),
                            order.get("accountId"));
            String purchase =
                    yes(order.get("renewalScheduled"))
                            ? "renewal"
                            : !text(order, "previousCycleId").isEmpty() ? "change" : "new";
            var row =
                    m(
                            "id",
                            order.get("id"),
                            "orderCode",
                            order.get("orderCode"),
                            "ownerId",
                            order.get("accountId"),
                            "ownerName",
                            owner.getOrDefault("name", ""),
                            "ownerEmail",
                            owner.getOrDefault("email", ""),
                            "shopId",
                            shop.get("id"),
                            "shopName",
                            shopName,
                            "paidAt",
                            paidAt,
                            "amount",
                            amount,
                            "type",
                            invoice ? "invoice" : "plan",
                            "planCode",
                            planCode,
                            "planName",
                            nullable(
                                    first(
                                            at(order, "planSnapshot.name"),
                                            planMap.getOrDefault(planCode, m()).get("name"),
                                            planCode)),
                            "invoiceId",
                            nullable(text(order, "invoiceId")),
                            "breakdown",
                            m("tryonOverage", overage, "commission", commission, "other", other),
                            "purchaseKind",
                            purchase,
                            "cycleId",
                            nullable(text(order, "cycleId")));
            transactions.add(row);
            if (planCode != null) {
                var target = ensure.apply(planCode, obj(order.get("planSnapshot")));
                ShopAnalyticsPolicy.increment(target, "revenue", amount);
                ShopAnalyticsPolicy.increment(target, "transactions", 1);
                @SuppressWarnings("unchecked")
                Set<Object> paying = (Set<Object>) target.get("payingShops");
                paying.add(order.get("accountId"));
                ShopAnalyticsPolicy.increment(
                        target,
                        "renewal".equals(purchase)
                                ? "renewals"
                                : "change".equals(purchase) ? "changes" : "newSubscriptions",
                        1);
            }
            var shopTotal =
                    shopTotals.computeIfAbsent(
                            order.get("accountId"),
                            k -> {
                                var out =
                                        m(
                                                "ownerId",
                                                k,
                                                "ownerName",
                                                owner.getOrDefault("name", ""),
                                                "ownerEmail",
                                                owner.getOrDefault("email", ""),
                                                "shopId",
                                                shop.get("id"),
                                                "shopName",
                                                shopName,
                                                "currentPlanCode",
                                                nullable(
                                                        SubscriptionPolicy.normalize(
                                                                at(
                                                                        owner,
                                                                        "subscription.planCode"))),
                                                "lastPaidAt",
                                                null);
                                out.putAll(totals());
                                return out;
                            });
            var daily =
                    dailyTotals.computeIfAbsent(
                            key,
                            k -> {
                                var out = m("date", k);
                                out.putAll(totals());
                                return out;
                            });
            for (var target : List.of(shopTotal, daily)) {
                ShopAnalyticsPolicy.increment(target, "planRevenue", planRevenue);
                ShopAnalyticsPolicy.increment(target, "overageRevenue", overage);
                ShopAnalyticsPolicy.increment(target, "commissionRevenue", commission);
                ShopAnalyticsPolicy.increment(target, "otherRevenue", other);
                ShopAnalyticsPolicy.increment(target, "total", amount);
                ShopAnalyticsPolicy.increment(target, "transactions", 1);
            }
            if (shopTotal.get("lastPaidAt") == null
                    || date(paidAt).after(date(shopTotal.get("lastPaidAt"))))
                shopTotal.put("lastPaidAt", paidAt);
        }
        for (var order : orders) {
            if (!ownerMap.containsKey(order.get("accountId"))
                    || (text(order, "grantType").isEmpty() && money(order.get("amount")) != 0)
                    || text(order, "planCode").isEmpty()
                    || "INVOICE".equals(order.get("planCode"))) continue;
            ShopAnalyticsPolicy.increment(
                    ensure.apply(text(order, "planCode"), obj(order.get("planSnapshot"))),
                    "grantedSubscriptions",
                    1);
        }
        long
                planRevenue =
                        planTotals.values().stream().mapToLong(p -> number(p.get("revenue"))).sum(),
                overage =
                        transactions.stream()
                                .mapToLong(t -> number(at(t, "breakdown.tryonOverage")))
                                .sum(),
                commission =
                        transactions.stream()
                                .mapToLong(t -> number(at(t, "breakdown.commission")))
                                .sum(),
                other =
                        transactions.stream()
                                .mapToLong(t -> number(at(t, "breakdown.other")))
                                .sum(),
                gross = planRevenue + overage + commission + other;
        var outstanding =
                invoices.stream()
                        .filter(
                                i ->
                                        java.util.Arrays.asList("unpaid", "overdue")
                                                .contains(i.get("status")))
                        .toList();
        long unpaid = outstanding.stream().mapToLong(i -> money(i.get("amount"))).sum(),
                overdue =
                        outstanding.stream()
                                .filter(i -> "overdue".equals(i.get("status")))
                                .mapToLong(i -> money(i.get("amount")))
                                .sum();
        for (var p : planTotals.values()) {
            p.put("payingShops", ((Set<?>) p.get("payingShops")).size());
            p.put("share", planRevenue == 0 ? 0 : (double) number(p.get("revenue")) / planRevenue);
        }
        transactions.sort(
                Comparator.<Map<String, Object>, Date>comparing(t -> date(t.get("paidAt")))
                        .reversed());
        var outstandingRows =
                outstanding.stream()
                        .sorted(Comparator.comparing(i -> date(i.get("dueAt"))))
                        .map(
                                i -> {
                                    var o = ownerMap.getOrDefault(i.get("ownerId"), m());
                                    var s = shopMap.getOrDefault(i.get("ownerId"), m());
                                    var row =
                                            pick(i, "id", "ownerId", "status", "issuedAt", "dueAt");
                                    row.putAll(
                                            m(
                                                    "ownerName",
                                                    o.getOrDefault("name", ""),
                                                    "ownerEmail",
                                                    o.getOrDefault("email", ""),
                                                    "shopName",
                                                    first(
                                                            s.get("name"),
                                                            o.get("name"),
                                                            o.get("email"),
                                                            i.get("ownerId")),
                                                    "amount",
                                                    money(i.get("amount")),
                                                    "breakdown",
                                                    breakdown(i)));
                                    return row;
                                })
                        .toList();
        return m(
                "summary",
                m(
                        "grossCollected",
                        gross,
                        "planRevenue",
                        planRevenue,
                        "overageRevenue",
                        overage,
                        "commissionRevenue",
                        commission,
                        "otherRevenue",
                        other,
                        "paidTransactions",
                        transactions.size(),
                        "payingShops",
                        shopTotals.size(),
                        "averageRevenuePerPayingShop",
                        shopTotals.isEmpty() ? 0 : Math.round((double) gross / shopTotals.size()),
                        "outstandingAmount",
                        unpaid,
                        "overdueAmount",
                        overdue),
                "plans",
                planTotals.values().stream()
                        .sorted(
                                Comparator.<Map<String, Object>>comparingLong(
                                                p -> number(p.get("revenue")))
                                        .reversed())
                        .toList(),
                "shops",
                shopTotals.values().stream()
                        .sorted(
                                Comparator.<Map<String, Object>>comparingLong(
                                                p -> number(p.get("total")))
                                        .reversed())
                        .toList(),
                "transactions",
                transactions,
                "timeSeries",
                dailyTotals.values().stream()
                        .sorted(Comparator.comparing(d -> text(d, "date")))
                        .toList(),
                "outstanding",
                outstandingRows);
    }
}
