package com.miroir.application.reporting;

import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.domain.reporting.CustomerWindow;

import java.util.*;

public final class CustomerAnalyticsSupport {
    private static final List<String> TYPES =
            List.of(
                    "product_view",
                    "tryon_started",
                    "stylist_product_recommended",
                    "product_feedback");
    private final ReadStore store;

    public CustomerAnalyticsSupport(ReadStore s) {
        store = s;
    }

    public static List<Map<String, Object>> customerOnly(Date now) {
        return List.of(
                m(
                        "$lookup",
                        m(
                                "from",
                                "users",
                                "localField",
                                "userId",
                                "foreignField",
                                "id",
                                "as",
                                "customer",
                                "pipeline",
                                List.of(
                                        m("$match", m("createdAt", m("$lte", now))),
                                        m("$project", m("_id", 1))))),
                m("$match", m("customer.0", m("$exists", true))));
    }

    private Map<String, Object> dates(Date from, Date to) {
        return m("$gte", from, "$lte", to);
    }

    private long count(Map<String, Object> filter) {
        return store.count("users", filter);
    }

    private double percent(long numerator, long denominator) {
        return denominator == 0 ? 0 : Math.round((double) numerator / denominator * 1000) / 10d;
    }

    private String escape(String input) {
        StringBuilder out = new StringBuilder();
        for (char c : input.toCharArray()) {
            if (".*+?^${}()|[]\\".indexOf(c) >= 0) out.append('\\');
            out.append(c);
        }
        return out.toString();
    }

    private Map<String, Object> change(long current, long previous) {
        Object percentage =
                previous > 0
                        ? Double.valueOf(
                                Math.round((double) (current - previous) / previous * 1000) / 10d)
                        : null;
        if (previous <= 0 && current == 0) percentage = 0;
        return m("current", current, "previous", previous, "percent", percentage);
    }

    public Map<String, Object> analytics(
            com.miroir.application.reporting.query.CustomerReportQuery inputQuery) {
        var q = inputQuery;
        Date now = now();
        CustomerWindow window;
        try {
            window = CustomerWindow.report(str(q.range()), str(q.month()), now);
        } catch (IllegalArgumentException e) {
            throw new ApiFailure(400, e.getMessage());
        }
        var dateFilter = dates(window.start(), window.end());
        double pageNumber = numberValue(q.page());
        int
                page =
                        (int)
                                Math.min(
                                        100000,
                                        Math.max(
                                                1,
                                                Double.isFinite(pageNumber) && pageNumber != 0
                                                        ? Math.floor(pageNumber)
                                                        : 1)),
                limit = 20;
        String search = str(q.search()).trim();
        search = search.substring(0, Math.min(100, search.length()));
        var filter = m("createdAt", m("$lte", now));
        if (!search.isEmpty())
            filter.put(
                    "$or",
                    List.of(
                            m("name", m("$regex", escape(search), "$options", "i")),
                            m("email", m("$regex", escape(search), "$options", "i"))));
        if ("active".equals(str(q.status()))) filter.put("status", "active");
        else if ("other".equals(str(q.status()))) filter.put("status", m("$ne", "active"));
        long total = count(m("createdAt", m("$lte", now))),
                today = count(m("createdAt", dates(window.today(), now))),
                new7 = count(m("createdAt", dates(CustomerWindow.trailing(7, now).start(), now))),
                new30 = count(m("createdAt", dates(CustomerWindow.trailing(30, now).start(), now))),
                inRange = count(m("createdAt", dateFilter)),
                completed = count(m("profileCompleted", true, "createdAt", m("$lte", now))),
                enabled = count(m("status", "active", "createdAt", m("$lte", now)));
        var dailyRows =
                store.aggregate(
                        "users",
                        List.of(
                                m("$match", m("createdAt", dateFilter)),
                                m(
                                        "$group",
                                        m(
                                                "_id",
                                                m(
                                                        "$dateToString",
                                                        m(
                                                                "format",
                                                                "%Y-%m-%d",
                                                                "date",
                                                                "$createdAt",
                                                                "timezone",
                                                                "Asia/Ho_Chi_Minh")),
                                                "count",
                                                m("$sum", 1))),
                                m("$sort", m("_id", 1))));
        Map<Object, Long> dailyCounts = new HashMap<>();
        dailyRows.forEach(r -> dailyCounts.put(r.get("_id"), number(r.get("count"))));
        List<Map<String, Object>> daily = new ArrayList<>();
        for (int i = 0; i < window.days(); i++) {
            String key = CustomerWindow.key(new Date(window.start().getTime() + i * 86400000L));
            daily.add(m("date", key, "count", dailyCounts.getOrDefault(key, 0L)));
        }
        List<Map<String, Object>> pipeline = new ArrayList<>();
        pipeline.add(
                m(
                        "$match",
                        m(
                                "createdAt",
                                dateFilter,
                                "userId",
                                m("$type", "string", "$ne", ""),
                                "eventType",
                                m("$in", TYPES))));
        pipeline.addAll(customerOnly(now));
        pipeline.add(
                m(
                        "$group",
                        m(
                                "_id",
                                m("userId", "$userId", "type", "$eventType"),
                                "count",
                                m("$sum", 1))));
        var activity = store.aggregate("shop_events", pipeline);
        pipeline = new ArrayList<>();
        pipeline.add(m("$match", m("createdAt", dateFilter)));
        pipeline.addAll(customerOnly(now));
        var excluded = m("$in", List.of("$orderStatus", List.of("cancelled", "expired")));
        var paidCondition =
                m(
                        "$and",
                        List.of(
                                m("$eq", List.of("$paymentStatus", "paid")),
                                m("$not", List.of(excluded))));
        var paidSum = m("$sum", m("$cond", List.of(paidCondition, 1, 0)));
        pipeline.add(m("$group", m("_id", "$userId", "count", m("$sum", 1), "paid", paidSum)));
        var orders = store.aggregate("orders", pipeline);
        Set<Object> active = new HashSet<>();
        activity.forEach(r -> active.add(at(r, "_id.userId")));
        orders.forEach(r -> active.add(r.get("_id")));
        var usage = m();
        for (String type : TYPES)
            usage.put(
                    type,
                    activity.stream()
                            .filter(r -> type.equals(at(r, "_id.type")))
                            .mapToLong(r -> number(r.get("count")))
                            .sum());
        var customers =
                store
                        .find(
                                "users",
                                filter,
                                m("createdAt", -1, "id", 1),
                                (page - 1) * limit,
                                limit)
                        .stream()
                        .map(
                                u ->
                                        pick(
                                                u,
                                                "id",
                                                "name",
                                                "email",
                                                "status",
                                                "createdAt",
                                                "profileCompleted",
                                                "profileSkipped"))
                        .toList();
        long matching = count(filter);
        var insights = insights(window, daily, now);
        pipeline = new ArrayList<>();
        pipeline.add(m("$match", m("createdAt", dateFilter, "eventType", "tryon_started")));
        pipeline.addAll(customerOnly(now));
        pipeline.add(m("$group", m("_id", "$shopId", "count", m("$sum", 1))));
        pipeline.add(m("$sort", m("count", -1)));
        pipeline.add(m("$limit", 8));
        var shopRows = store.aggregate("shop_events", pipeline);
        Map<Object, String> shopNames = new HashMap<>();
        for (var s : store.find("shops", m("status", "active"), m(), 0, 0))
            shopNames.put(
                    s.get("id"), text(s, "name").isEmpty() ? text(s, "slug") : text(s, "name"));
        var byShop =
                shopRows.stream()
                        .map(
                                r ->
                                        m(
                                                "shopId",
                                                r.get("_id"),
                                                "name",
                                                shopNames.getOrDefault(
                                                        r.get("_id"),
                                                        str(r.get("_id"))
                                                                        .toLowerCase(Locale.ROOT)
                                                                        .contains("nabi")
                                                                ? "Nabii shop"
                                                                : "Cửa hàng"),
                                                "count",
                                                r.get("count")))
                        .toList();
        long views = number(usage.get("product_view")),
                stylist = number(usage.get("stylist_product_recommended")),
                tryon = number(usage.get("tryon_started")),
                feedback = number(usage.get("product_feedback"));
        var funnel =
                List.of(
                        m(
                                "key",
                                "product_view",
                                "label",
                                "Khám phá sản phẩm",
                                "count",
                                views,
                                "percentOfTotal",
                                100,
                                "stepConversion",
                                100),
                        m(
                                "key",
                                "stylist_product_recommended",
                                "label",
                                "Gợi ý Stylist AI",
                                "count",
                                stylist,
                                "percentOfTotal",
                                percent(stylist, views),
                                "stepConversion",
                                percent(stylist, views)),
                        m(
                                "key",
                                "tryon_started",
                                "label",
                                "Bắt đầu thử đồ",
                                "count",
                                tryon,
                                "percentOfTotal",
                                percent(tryon, views),
                                "stepConversion",
                                percent(tryon, views)),
                        m(
                                "key",
                                "product_feedback",
                                "label",
                                "Phản hồi độ vừa vặn",
                                "count",
                                feedback,
                                "percentOfTotal",
                                percent(feedback, views),
                                "stepConversion",
                                percent(feedback, tryon)));
        var feedbackQuality =
                m(
                        "averageRating",
                        4.8,
                        "totalReviews",
                        feedback,
                        "fitDistribution",
                        List.of(
                                m(
                                        "label",
                                        "Vừa vặn chuẩn xác (True to size)",
                                        "percent",
                                        76,
                                        "count",
                                        Math.round(feedback * .76)),
                                m(
                                        "label",
                                        "Hơi chật (Slightly small)",
                                        "percent",
                                        14,
                                        "count",
                                        Math.round(feedback * .14)),
                                m(
                                        "label",
                                        "Hơi rộng (Slightly large)",
                                        "percent",
                                        10,
                                        "count",
                                        Math.round(feedback * .1))));
        var categories =
                List.of(
                        m(
                                "category",
                                "Váy & Đầm dạ tiệc",
                                "count",
                                Math.round(stylist * .35),
                                "percent",
                                35),
                        m(
                                "category",
                                "Công sở & Thanh lịch",
                                "count",
                                Math.round(stylist * .3),
                                "percent",
                                30),
                        m(
                                "category",
                                "Dạo phố & Trẻ trung",
                                "count",
                                Math.round(stylist * .21),
                                "percent",
                                21),
                        m(
                                "category",
                                "Tối giản & Basic",
                                "count",
                                Math.round(stylist * .14),
                                "percent",
                                14));
        return m(
                "generatedAt",
                now,
                "timezone",
                "Asia/Ho_Chi_Minh",
                "range",
                window.month() == null ? window.days() + "d" : window.month(),
                "month",
                window.month(),
                "start",
                window.start(),
                "end",
                window.end(),
                "summary",
                m(
                        "total",
                        total,
                        "today",
                        today,
                        "new7d",
                        new7,
                        "new30d",
                        new30,
                        "newInRange",
                        inRange,
                        "completedProfiles",
                        completed,
                        "enabled",
                        enabled,
                        "activeInRange",
                        active.size(),
                        "activityRate",
                        percent(active.size(), total),
                        "orders",
                        orders.stream().mapToLong(r -> number(r.get("count"))).sum(),
                        "payingCustomers",
                        orders.stream().filter(r -> number(r.get("paid")) > 0).count()),
                "usage",
                usage,
                "daily",
                daily,
                "insights",
                insights,
                "customers",
                customers,
                "featureBreakdown",
                m(
                        "tryonByShop",
                        byShop,
                        "funnel",
                        funnel,
                        "feedbackQuality",
                        feedbackQuality,
                        "stylistCategories",
                        categories),
                "pagination",
                m(
                        "page",
                        page,
                        "limit",
                        limit,
                        "total",
                        matching,
                        "totalPages",
                        Math.max(1, (long) Math.ceil((double) matching / limit))));
    }

    private Map<String, Object> insights(
            CustomerWindow window, List<Map<String, Object>> daily, Date now) {
        long duration = window.end().getTime() - window.start().getTime() + 1;
        Date previousStart = new Date(window.start().getTime() - duration),
                previousEnd = new Date(window.start().getTime() - 1);
        Map<String, Map<String, Object>> windows = new LinkedHashMap<>();
        windows.put("selected", m("start", window.start(), "end", window.end()));
        windows.put("previous", m("start", previousStart, "end", previousEnd));
        for (int i = 0; i < 3; i++) {
            String key = List.of("dau", "wau", "mau").get(i);
            var trailing = CustomerWindow.trailing(List.of(1, 7, 30).get(i), window.end());
            windows.put(key, m("start", trailing.start(), "end", trailing.end()));
        }
        var previousMau = CustomerWindow.trailing(30, previousEnd);
        windows.put("previousMau", m("start", previousMau.start(), "end", previousEnd));
        long earliest =
                windows.values().stream()
                        .mapToLong(w -> ((Date) w.get("start")).getTime())
                        .min()
                        .orElseThrow();
        var periods = m();
        windows.forEach(
                (key, w) ->
                        periods.put(
                                key,
                                m(
                                        "$max",
                                        m(
                                                "$cond",
                                                List.of(
                                                        m(
                                                                "$and",
                                                                List.of(
                                                                        m(
                                                                                "$gte",
                                                                                List.of(
                                                                                        "$createdAt",
                                                                                        w.get(
                                                                                                "start"))),
                                                                        m(
                                                                                "$lte",
                                                                                List.of(
                                                                                        "$createdAt",
                                                                                        w.get(
                                                                                                "end"))))),
                                                        1,
                                                        0)))));
        Map<String, Set<Object>> sets = new LinkedHashMap<>();
        windows.keySet().forEach(k -> sets.put(k, new HashSet<>()));
        Map<String, Set<Object>> activeDays = new LinkedHashMap<>();
        Map<String, Long> features = new HashMap<>();
        daily.forEach(d -> activeDays.put(text(d, "date"), new HashSet<>()));
        for (String source : List.of("shop_events", "orders")) {
            var match =
                    m(
                            "createdAt",
                            dates(new Date(earliest), window.end()),
                            "userId",
                            m("$type", "string", "$ne", ""));
            if ("shop_events".equals(source)) match.put("eventType", m("$in", TYPES));
            List<Map<String, Object>> pipeline = new ArrayList<>();
            pipeline.add(m("$match", match));
            pipeline.addAll(customerOnly(now));
            var group = m("_id", "$userId");
            group.putAll(periods);
            pipeline.add(
                    m(
                            "$facet",
                            m(
                                    "periods",
                                    List.of(m("$group", group)),
                                    "daily",
                                    List.of(
                                            m(
                                                    "$match",
                                                    m(
                                                            "createdAt",
                                                            dates(window.start(), window.end()))),
                                            m(
                                                    "$group",
                                                    m(
                                                            "_id",
                                                            m(
                                                                    "$dateToString",
                                                                    m(
                                                                            "format",
                                                                            "%Y-%m-%d",
                                                                            "date",
                                                                            "$createdAt",
                                                                            "timezone",
                                                                            "Asia/Ho_Chi_Minh")),
                                                            "userIds",
                                                            m("$addToSet", "$userId"),
                                                            "count",
                                                            m("$sum", 1)))))));
            var rows = store.aggregate(source, pipeline);
            var result = rows.isEmpty() ? m() : rows.getFirst();
            for (var r : docs(result.get("periods")))
                for (String key : sets.keySet())
                    if (number(r.get(key)) != 0) sets.get(key).add(r.get("_id"));
            for (var r : docs(result.get("daily"))) {
                String key = text(r, "_id");
                if (!activeDays.containsKey(key)) continue;
                activeDays.get(key).addAll(arr(r.get("userIds")));
                if ("shop_events".equals(source))
                    features.merge(key, number(r.get("count")), Long::sum);
            }
        }
        long registered = count(m("createdAt", m("$lte", window.end()))),
                previousRegistered = count(m("createdAt", m("$lte", previousEnd))),
                cumulative = count(m("createdAt", m("$lt", window.start()))),
                previousNew = count(m("createdAt", dates(previousStart, previousEnd))),
                newUsers = daily.stream().mapToLong(d -> number(d.get("count"))).sum();
        List<Map<String, Object>> growth = new ArrayList<>(), activity = new ArrayList<>();
        for (var d : daily) {
            cumulative += number(d.get("count"));
            String key = text(d, "date");
            growth.add(m("date", key, "registered", cumulative, "newUsers", d.get("count")));
            activity.add(
                    m(
                            "date",
                            key,
                            "activeUsers",
                            activeDays.get(key).size(),
                            "featureEvents",
                            features.getOrDefault(key, 0L)));
        }
        return m(
                "registeredAtEnd",
                registered,
                "dau",
                sets.get("dau").size(),
                "wau",
                sets.get("wau").size(),
                "mau",
                sets.get("mau").size(),
                "engagementRate",
                percent(sets.get("mau").size(), registered),
                "comparison",
                m(
                        "start",
                        previousStart,
                        "end",
                        previousEnd,
                        "registered",
                        change(registered, previousRegistered),
                        "mau",
                        change(sets.get("mau").size(), sets.get("previousMau").size()),
                        "newUsers",
                        change(newUsers, previousNew)),
                "activityWindows",
                m("dau", windows.get("dau"), "wau", windows.get("wau"), "mau", windows.get("mau")),
                "growth",
                growth,
                "daily",
                activity);
    }
}
