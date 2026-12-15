package com.miroir.application.reporting;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.reporting.ShopAnalyticsPolicy.*;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.domain.reporting.ShopAnalyticsPolicy;

import java.util.*;

public final class ShopAnalyticsSupport {
    public final ReadStore store;
    private final AnalyticsProjectionPort projections;

    public ShopAnalyticsSupport(ReadStore s, AnalyticsProjectionPort projections) {
        this.projections = projections;
        store = s;
    }

    public Map<String, Object> shop(String ownerId) {
        var shop = store.one("shops", m("ownerId", ownerId));
        require(shop != null, 404, "Create your shop before viewing analytics.");
        return shop;
    }

    public Map<String, Object> track(
            com.miroir.application.reporting.command.ShopEventCommand command) {
        if (str(command.eventType()).isBlank() || str(command.shopId()).isBlank()) return null;
        return projections.appendShopEvent(
                new com.miroir.application.reporting.model.ShopEventProjection(
                        id(),
                        command.eventType(),
                        command.shopId(),
                        str(command.productId()),
                        str(command.userId()),
                        (command.metadata() != null) ? command.metadata() : Map.of(),
                        java.time.Instant.now()));
    }

    public Map<String, Object> analytics(String ownerId, String range) {
        var shop = shop(ownerId);
        Date now = now();
        range = range(range);
        var products = store.find("products", m("shopId", shop.get("id")), m(), 0, 0);
        var events =
                store.find(
                        "shop_events",
                        m("shopId", shop.get("id"), "createdAt", m("$gte", start(range, now))),
                        m(),
                        0,
                        0);
        var summary =
                m(
                        "totalProducts",
                        products.size(),
                        "publishedProducts",
                        count(products, "status", "published"),
                        "draftProducts",
                        count(products, "status", "draft"),
                        "outOfStockProducts",
                        count(products, "availability", "out_of_stock"),
                        "productViews",
                        count(events, "eventType", "product_view"),
                        "tryOnClicks",
                        count(events, "eventType", "tryon_started"),
                        "stylistMatches",
                        count(events, "eventType", "stylist_product_recommended"),
                        "feedbackCount",
                        count(events, "eventType", "product_feedback"));
        summary.put(
                "conversionRate",
                number(summary.get("productViews")) == 0
                        ? 0
                        : rounded(
                                (double) number(summary.get("tryOnClicks"))
                                        / number(summary.get("productViews")),
                                4));
        Map<Object, Map<String, Object>> stats = new LinkedHashMap<>();
        for (var p : products)
            stats.put(
                    p.get("id"),
                    m(
                            "productId",
                            p.get("id"),
                            "name",
                            p.get("name"),
                            "imageUrl",
                            p.getOrDefault("imageUrl", ""),
                            "status",
                            p.get("status"),
                            "views",
                            0L,
                            "tryOns",
                            0L,
                            "stylistMatches",
                            0L,
                            "feedbackCount",
                            0L,
                            "ratingTotal",
                            0L,
                            "averageRating",
                            0L));
        for (var event : events) {
            if (text(event, "productId").isBlank()) continue;
            var stat =
                    stats.computeIfAbsent(
                            event.get("productId"),
                            k ->
                                    m(
                                            "productId",
                                            k,
                                            "name",
                                            k,
                                            "imageUrl",
                                            "",
                                            "status",
                                            "",
                                            "views",
                                            0L,
                                            "tryOns",
                                            0L,
                                            "stylistMatches",
                                            0L));
            switch (text(event, "eventType")) {
                case "product_view" -> increment(stat, "views", 1);
                case "tryon_started" -> increment(stat, "tryOns", 1);
                case "stylist_product_recommended" -> increment(stat, "stylistMatches", 1);
                case "product_feedback" -> {
                    if (stat.get("feedbackCount") == null) {
                        stat.putAll(
                                m("feedbackCount", null, "ratingTotal", null, "averageRating", 0));
                        break;
                    }
                    increment(stat, "feedbackCount", 1);
                    increment(stat, "ratingTotal", number(at(event, "metadata.rating")));
                    stat.put(
                            "averageRating",
                            rounded(
                                    (double) number(stat.get("ratingTotal"))
                                            / number(stat.get("feedbackCount")),
                                    2));
                }
            }
        }
        for (var stat : stats.values())
            stat.putAll(
                    m(
                            "conversionRate",
                            number(stat.get("views")) == 0
                                    ? 0
                                    : rounded(
                                            (double) number(stat.get("tryOns"))
                                                    / number(stat.get("views")),
                                            4),
                            "totalEngagement",
                            stat.get("feedbackCount") == null
                                    ? null
                                    : number(stat.get("views"))
                                            + number(stat.get("tryOns"))
                                            + number(stat.get("stylistMatches"))
                                            + number(stat.get("feedbackCount"))));
        return m(
                "range",
                range,
                "shop",
                pick(shop, "id", "name"),
                "summary",
                summary,
                "timeSeries",
                series(events, range, now, false),
                "topProducts",
                stats.values().stream()
                        .sorted(
                                (a, b) ->
                                        a.get("totalEngagement") == null
                                                        || b.get("totalEngagement") == null
                                                ? 0
                                                : Long.compare(
                                                        number(b.get("totalEngagement")),
                                                        number(a.get("totalEngagement"))))
                        .limit(10)
                        .toList());
    }

    public Map<String, Object> dashboard(String ownerId, String range) {
        var shop = shop(ownerId);
        Date now = now();
        range = range(range);
        Date start = start(range, now);
        var filter = m("shopId", shop.get("id"), "createdAt", m("$gte", start));
        var orders = store.find("orders", filter, m("createdAt", -1), 0, 0);
        var ids = orders.stream().map(o -> o.get("id")).toList();
        return ShopAnalyticsPolicy.dashboard(
                shop,
                range,
                analytics(ownerId, range),
                orders,
                store.find("products", m("shopId", shop.get("id")), m(), 0, 0),
                store.find("fit_events", filter, m(), 0, 0),
                store.find("fit_feedback", filter, m(), 0, 0),
                store.find("order_returns", filter, m(), 0, 0),
                store.find("order_cost_snapshots", m("orderId", m("$in", ids)), m(), 0, 0),
                store.find(
                        "order_returns",
                        m("orderId", m("$in", ids), "status", "refunded"),
                        m(),
                        0,
                        0),
                now);
    }

    private String budget(Object b) {
        double n = numberValue(b instanceof Map<?, ?> ? obj(b).get("max") : b);
        return !Double.isFinite(n) || n <= 0
                ? ""
                : n < 300000
                        ? "Under 300k"
                        : n < 700000 ? "300k-700k" : n < 1500000 ? "700k-1.5m" : "Over 1.5m";
    }

    public Map<String, Object> insights(String ownerId, String range) {
        var shop = shop(ownerId);
        var events =
                store.find(
                        "shop_events",
                        m(
                                "shopId",
                                shop.get("id"),
                                "createdAt",
                                m("$gte", start(range, now())),
                                "eventType",
                                m(
                                        "$in",
                                        List.of(
                                                "tryon_started",
                                                "stylist_product_recommended",
                                                "product_feedback"))),
                        m(),
                        0,
                        0);
        long users =
                events.stream()
                        .map(e -> text(e, "userId"))
                        .filter(s -> !s.isBlank())
                        .distinct()
                        .count();
        var result =
                m(
                        "range",
                        range(range),
                        "shop",
                        pick(shop, "id", "name"),
                        "enoughData",
                        events.size() >= 3 && users >= 3);
        if (events.size() < 3 || users < 3) {
            result.putAll(
                    m(
                            "message",
                            "Not enough data yet.",
                            "minimumEvents",
                            3,
                            "eventCount",
                            events.size(),
                            "userCount",
                            users));
            return result;
        }
        Map<String, Map<String, Long>> counts = new LinkedHashMap<>();
        for (String k :
                List.of(
                        "gender",
                        "bodyShape",
                        "skinTone",
                        "stylePreferences",
                        "occasions",
                        "budgetBuckets",
                        "styleTags",
                        "colors",
                        "ratings")) counts.put(k, new LinkedHashMap<>());
        for (var e : events) {
            var metadata = obj(e.get("metadata"));
            var profile = obj(metadata.get("profile"));
            for (String k : List.of("gender", "bodyShape", "skinTone"))
                add(counts.get(k), profile.get(k), 1);
            for (var item : arr(profile.get("stylePreferences")))
                add(counts.get("stylePreferences"), item, 1);
            add(counts.get("occasions"), metadata.get("occasion"), 1);
            add(counts.get("budgetBuckets"), budget(metadata.get("budget")), 1);
            for (var item : arr(metadata.get("productStyleTags")))
                add(counts.get("styleTags"), item, 1);
            for (var item : arr(metadata.get("productColors"))) add(counts.get("colors"), item, 1);
            if (number(metadata.get("rating")) != 0)
                add(counts.get("ratings"), metadata.get("rating") + " stars", 1);
        }
        var breakdowns = m();
        counts.forEach((k, v) -> breakdowns.put(k, top(v, 8)));
        result.putAll(m("eventCount", events.size(), "userCount", users, "breakdowns", breakdowns));
        return result;
    }
}
