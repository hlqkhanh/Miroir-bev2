package com.miroir.domain.reporting;

import static com.miroir.domain.shared.Values.*;

import java.time.*;
import java.util.*;

public final class ShopAnalyticsPolicy {
    private ShopAnalyticsPolicy() {}

    public static String range(String input) {
        return Set.of("7d", "30d", "90d").contains(input) ? input : "30d";
    }

    public static int days(String range) {
        return Integer.parseInt(range(range).replace("d", ""));
    }

    public static Date start(String range, Date now) {
        return new Date(now.getTime() - days(range) * 86400000L);
    }

    public static double rounded(double value, int digits) {
        return Math.round(value * Math.pow(10, digits)) / Math.pow(10, digits);
    }

    public static long count(List<Map<String, Object>> rows, String field, Object value) {
        return rows.stream().filter(r -> Objects.equals(r.get(field), value)).count();
    }

    public static boolean pending(Map<String, Object> o) {
        return !Set.of("cancelled", "expired").contains(text(o, "orderStatus"))
                && Set.of("cod_pending", "awaiting_transfer", "pending_verification")
                        .contains(text(o, "paymentStatus"));
    }

    public static void add(Map<String, Long> map, Object key, long amount) {
        if (!str(key).trim().isEmpty()) map.merge(str(key).trim(), amount, Long::sum);
    }

    public static List<Map<String, Object>> top(Map<String, Long> map, int limit) {
        return map.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(limit)
                .map(e -> m("label", e.getKey(), "count", e.getValue()))
                .toList();
    }

    public static List<Map<String, Object>> series(
            List<Map<String, Object>> rows, String range, Date now, boolean sales) {
        var today = now.toInstant().atZone(ZoneOffset.UTC).toLocalDate();
        Map<String, Map<String, Object>> buckets = new LinkedHashMap<>();
        for (int i = days(range) - 1; i >= 0; i--) {
            String date = today.minusDays(i).toString();
            buckets.put(
                    date,
                    sales
                            ? m(
                                    "date",
                                    date,
                                    "orders",
                                    0L,
                                    "collectedRevenue",
                                    0L,
                                    "projectedRevenue",
                                    0L,
                                    "refunds",
                                    0L)
                            : m(
                                    "date",
                                    date,
                                    "views",
                                    0L,
                                    "tryOns",
                                    0L,
                                    "stylistMatches",
                                    0L,
                                    "feedback",
                                    0L));
        }
        for (var row : rows) {
            if (!(row.get("createdAt") instanceof Date date)) continue;
            var bucket =
                    buckets.get(date.toInstant().atZone(ZoneOffset.UTC).toLocalDate().toString());
            if (bucket == null) continue;
            if (sales) {
                increment(bucket, "orders", 1);
                long total = number(row.get("total"));
                if ("paid".equals(row.get("paymentStatus")))
                    increment(bucket, "collectedRevenue", total);
                if (pending(row)) increment(bucket, "projectedRevenue", total);
                if (Set.of("refund_pending", "refunded").contains(text(row, "paymentStatus")))
                    increment(bucket, "refunds", total);
            } else {
                String field =
                        switch (text(row, "eventType")) {
                            case "product_view" -> "views";
                            case "tryon_started" -> "tryOns";
                            case "stylist_product_recommended" -> "stylistMatches";
                            case "product_feedback" -> "feedback";
                            default -> null;
                        };
                if (field != null) increment(bucket, field, 1);
            }
        }
        return new ArrayList<>(buckets.values());
    }

    public static void increment(Map<String, Object> row, String field, long n) {
        row.put(field, number(row.get(field)) + n);
    }

    public static Map<String, Object> dashboard(
            Map<String, Object> shop,
            String range,
            Map<String, Object> analytics,
            List<Map<String, Object>> orders,
            List<Map<String, Object>> products,
            List<Map<String, Object>> fitEvents,
            List<Map<String, Object>> feedback,
            List<Map<String, Object>> returns,
            List<Map<String, Object>> costs,
            List<Map<String, Object>> refunds,
            Date now) {
        Map<Object, Map<String, Object>> costByOrder = new HashMap<>();
        for (var cost : costs) costByOrder.put(cost.get("orderId"), cost);
        Map<Object, Long> refundAmounts = new HashMap<>();
        Map<Object, Map<Object, Long>> returnedQuantities = new HashMap<>();
        for (var r : refunds) {
            refundAmounts.merge(r.get("orderId"), number(r.get("refundAmount")), Long::sum);
            var quantities =
                    returnedQuantities.computeIfAbsent(r.get("orderId"), k -> new HashMap<>());
            for (var item : docs(r.get("items")))
                quantities.merge(item.get("variantId"), number(item.get("quantity")), Long::sum);
        }
        long revenue = 0, knownCost = 0, missing = 0;
        for (var o : orders) {
            if (!"delivered".equals(o.get("orderStatus"))
                    || !Set.of("paid", "refunded").contains(text(o, "paymentStatus"))) continue;
            boolean full = "refunded".equals(o.get("paymentStatus"));
            revenue +=
                    Math.max(
                            0,
                            number(o.get("subtotal"))
                                    - number(o.get("discountAmount"))
                                    - (full
                                            ? number(o.get("subtotal"))
                                            : refundAmounts.getOrDefault(o.get("id"), 0L)));
            if (full) continue;
            var snapshot = costByOrder.getOrDefault(o.get("id"), m());
            var quantities = returnedQuantities.getOrDefault(o.get("id"), Map.of());
            for (var item : docs(o.get("items"))) {
                var cost =
                        docs(snapshot.get("items")).stream()
                                .filter(
                                        c ->
                                                Objects.equals(
                                                        c.get("variantId"), item.get("variantId")))
                                .findFirst()
                                .orElse(m());
                long quantity =
                        Math.max(
                                0,
                                number(item.get("quantity"))
                                        - quantities.getOrDefault(item.get("variantId"), 0L));
                if (cost.get("costPrice") == null
                        || number(cost.get("quantity")) < number(item.get("quantity")))
                    missing += quantity;
                else knownCost += quantity * number(cost.get("costPrice"));
            }
        }
        var finance =
                m(
                        "eligibleRevenue",
                        revenue,
                        "knownCost",
                        knownCost,
                        "grossProfit",
                        missing == 0 ? revenue - knownCost : null,
                        "marginRate",
                        missing == 0
                                ? revenue == 0
                                        ? 0
                                        : rounded((double) (revenue - knownCost) / revenue, 4)
                                : null,
                        "missingCostItems",
                        missing);
        Map<String, Long> payments = new LinkedHashMap<>(), statuses = new LinkedHashMap<>();
        Map<Object, Map<String, Object>> sales = new LinkedHashMap<>();
        long collected = 0, projected = 0, refundValue = 0, completed = 0;
        for (var order : orders) {
            long total = number(order.get("total"));
            add(
                    payments,
                    text(order, "paymentStatus").isBlank() ? "unknown" : order.get("paymentStatus"),
                    1);
            add(
                    statuses,
                    text(order, "orderStatus").isBlank() ? "unknown" : order.get("orderStatus"),
                    1);
            if ("paid".equals(order.get("paymentStatus"))) collected += total;
            if (pending(order)) projected += total;
            if (Set.of("refund_pending", "refunded").contains(text(order, "paymentStatus")))
                refundValue += total;
            if ("delivered".equals(order.get("orderStatus"))) completed++;
            Set<Object> seen = new HashSet<>();
            for (var item : docs(order.get("items"))) {
                if (!"paid".equals(order.get("paymentStatus"))) continue;
                Object key =
                        text(item, "productId").isBlank()
                                ? text(item, "name").isBlank() ? "unknown" : item.get("name")
                                : item.get("productId");
                var row =
                        sales.computeIfAbsent(
                                key,
                                k ->
                                        m(
                                                "productId",
                                                item.getOrDefault("productId", ""),
                                                "name",
                                                item.getOrDefault("name", "Product"),
                                                "quantity",
                                                0L,
                                                "orderCount",
                                                0L,
                                                "collectedRevenue",
                                                0L));
                increment(row, "quantity", number(item.get("quantity")));
                if (seen.add(key)) increment(row, "orderCount", 1);
                increment(
                        row,
                        "collectedRevenue",
                        number(item.get("lineTotal")) != 0
                                ? number(item.get("lineTotal"))
                                : number(item.get("unitPrice")) * number(item.get("quantity")));
            }
        }
        long paid = count(orders, "paymentStatus", "paid"),
                sizeReturns = count(returns, "reasonCode", "size_or_fit"),
                mock =
                        orders.stream()
                                .filter(
                                        o ->
                                                o.get("mockSeed") != null
                                                        && !Boolean.FALSE.equals(o.get("mockSeed")))
                                .count();
        List<Map<String, Object>> samples = new ArrayList<>(orders);
        samples.addAll(fitEvents);
        samples.addAll(feedback);
        samples.addAll(returns);
        var dataQuality =
                m(
                        "mockOrderCount",
                        mock,
                        "realOrderCount",
                        orders.size() - mock,
                        "containsMockData",
                        samples.stream()
                                .anyMatch(
                                        o ->
                                                o.get("mockSeed") != null
                                                        && !Boolean.FALSE.equals(
                                                                o.get("mockSeed"))),
                        "scenarios",
                        samples.stream()
                                .map(o -> text(o, "mockScenario"))
                                .filter(s -> !s.isBlank())
                                .distinct()
                                .sorted()
                                .toList());
        var summary =
                m(
                        "totalOrders",
                        orders.size(),
                        "completedOrders",
                        completed,
                        "paidOrders",
                        paid,
                        "collectedRevenue",
                        collected,
                        "projectedRevenue",
                        projected,
                        "refundValue",
                        refundValue,
                        "averageOrderValue",
                        paid == 0 ? 0 : Math.round((double) collected / paid),
                        "pendingOrders",
                        orders.stream()
                                .filter(
                                        o ->
                                                Set.of("pending_confirmation", "preparing")
                                                        .contains(text(o, "orderStatus")))
                                .count());
        var inventory =
                m(
                        "total",
                        products.size(),
                        "published",
                        count(products, "status", "published"),
                        "draft",
                        count(products, "status", "draft"),
                        "outOfStock",
                        count(products, "availability", "out_of_stock"),
                        "needsEmbedding",
                        products.stream()
                                .filter(
                                        p ->
                                                yes(p.get("embeddingStale"))
                                                        || arr(p.get("embedding")).isEmpty())
                                .count());
        var fit =
                m(
                        "opened",
                        count(fitEvents, "type", "opened"),
                        "recommended",
                        count(fitEvents, "type", "recommended"),
                        "applied",
                        count(fitEvents, "type", "applied"),
                        "addToCart",
                        count(fitEvents, "type", "add_to_cart"),
                        "checkout",
                        count(fitEvents, "type", "checkout"),
                        "confidenceDistribution",
                        List.of("high", "moderate", "low").stream()
                                .map(c -> m("label", c, "count", count(fitEvents, "confidence", c)))
                                .toList(),
                        "feedback",
                        m(
                                "total",
                                feedback.size(),
                                "tooSmall",
                                count(feedback, "outcome", "too_small"),
                                "trueToSize",
                                count(feedback, "outcome", "true_to_size"),
                                "tooLarge",
                                count(feedback, "outcome", "too_large")),
                        "sizeReturnCount",
                        sizeReturns,
                        "totalReturns",
                        returns.size(),
                        "sizeReturnRate",
                        returns.isEmpty() ? 0 : rounded((double) sizeReturns / returns.size(), 4));
        var as = obj(analytics.get("summary"));
        var funnel =
                m(
                        "views",
                        as.get("productViews"),
                        "tryOns",
                        as.get("tryOnClicks"),
                        "stylistMatches",
                        as.get("stylistMatches"),
                        "feedback",
                        as.get("feedbackCount"),
                        "orders",
                        orders.size(),
                        "paidOrders",
                        paid);
        var top =
                sales.values().stream()
                        .sorted(
                                Comparator.<Map<String, Object>>comparingLong(
                                                s -> number(s.get("collectedRevenue")))
                                        .reversed()
                                        .thenComparing(
                                                Comparator.<Map<String, Object>>comparingLong(
                                                                s -> number(s.get("quantity")))
                                                        .reversed()))
                        .limit(10)
                        .toList();
        return m(
                "range",
                range,
                "shop",
                pick(shop, "id", "name"),
                "dataQuality",
                dataQuality,
                "summary",
                summary,
                "finance",
                finance,
                "salesSeries",
                series(orders, range, now, true),
                "orderStatusBreakdown",
                top(statuses, 10),
                "paymentStatusBreakdown",
                top(payments, 10),
                "funnel",
                funnel,
                "fitFinder",
                fit,
                "topProducts",
                top,
                "inventoryHealth",
                inventory);
    }
}
