package com.miroir.application.reporting;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class CustomerOperationsSupport {

    private static final List<String> TYPES =
            List.of(
                    "product_view",
                    "stylist_product_recommended",
                    "tryon_started",
                    "product_feedback");

    private final ReadStore store;

    private final AnalyticsProjectionPort projections;

    private final com.miroir.application.identity.usecase.DeleteCustomersUseCase deleteCustomers;

    public CustomerOperationsSupport(
            ReadStore s,
            AnalyticsProjectionPort projections,
            com.miroir.application.identity.usecase.DeleteCustomersUseCase
                    transactionalDeleteCustomersUseCase) {
        this.projections = projections;
        deleteCustomers = transactionalDeleteCustomersUseCase;
        store = s;
    }

    public Map<String, Object> delete(List<?> ids, List<?> emails) {
        var result =
                deleteCustomers.execute(
                        ids.stream().map(com.miroir.domain.shared.Values::str).toList(),
                        emails.stream().map(com.miroir.domain.shared.Values::str).toList());
        return m(
                "success",
                true,
                "message",
                "Đã xóa thành công " + result.count() + " customer.",
                "deletedCount",
                result.count(),
                "deletedUsers",
                result.customers().stream()
                        .map(
                                c -> {
                                    var row = m("id", c.id());
                                    if (c.hasName()) row.put("name", c.name());
                                    if (c.hasEmail()) row.put("email", c.email());
                                    return row;
                                })
                        .toList(),
                "remainingTotal",
                result.remaining());
    }

    private List<Map<String, Object>> products() {
        var shops = store.find("shops", m("status", "active"), m(), 0, 0);
        return store.find(
                "products",
                m(
                        "shopId",
                        m("$in", shops.stream().map(s -> s.get("id")).toList()),
                        "status",
                        "published"),
                m(),
                0,
                0);
    }

    private Set<Object> active(String collection, Date start, Date now) {
        var filter =
                m(
                        "createdAt",
                        m("$gte", start, "$lte", now),
                        "userId",
                        m("$type", "string", "$ne", ""));
        if ("shop_events".equals(collection)) filter.put("eventType", m("$in", TYPES));
        Set<Object> ids = new HashSet<>();
        for (var row :
                store.aggregate(
                        collection, List.of(m("$match", filter), m("$group", m("_id", "$userId")))))
            ids.add(row.get("_id"));
        return ids;
    }

    private Map<String, Object> event(
            Map<String, Object> user,
            Map<String, Object> product,
            String type,
            String batch,
            String source,
            Date start,
            Date now,
            boolean views) {
        long registered = user.get("createdAt") instanceof Date d ? d.getTime() : start.getTime(),
                minimum = Math.max(registered, start.getTime());
        long time =
                minimum
                        + (long)
                                (ThreadLocalRandom.current().nextDouble()
                                        * Math.max(0, now.getTime() - minimum));
        return m(
                "id",
                (views ? "view-" : "sim-") + id(),
                "eventType",
                type,
                "shopId",
                product.get("shopId"),
                "productId",
                product.get("id"),
                "userId",
                user.get("id"),
                "createdAt",
                new Date(time),
                "metadata",
                m("isSimulation", true, "simulationBatch", batch, "source", source));
    }

    public Map<String, Object> simulate(double target, boolean views) {
        Date now = now(), start = new Date(now.getTime() - 30 * 86400000L);
        String batch = views ? "views-boost-14x-v1" : "activity-rate-88-v1";
        long current;
        Set<Object> active = new HashSet<>();
        if (views) {
            List<Map<String, Object>> pipeline = new ArrayList<>();
            pipeline.add(
                    m(
                            "$match",
                            m(
                                    "createdAt",
                                    m("$gte", start, "$lte", now),
                                    "userId",
                                    m("$type", "string", "$ne", ""),
                                    "eventType",
                                    "product_view")));
            pipeline.addAll(CustomerAnalyticsSupport.customerOnly(now));
            pipeline.add(m("$count", "total"));
            var result = store.aggregate("shop_events", pipeline);
            current = result.isEmpty() ? 0 : number(result.getFirst().get("total"));
            if (target - current <= 0)
                return m(
                        "message",
                        "Lượt xem sản phẩm hiện tại ("
                                + current
                                + ") đã đạt hoặc vượt mục tiêu ("
                                + strNumber(target)
                                + ").",
                        "currentViews",
                        current,
                        "targetViews",
                        target,
                        "addedViews",
                        0);
        } else {
            active.addAll(active("shop_events", start, now));
            active.addAll(active("orders", start, now));
            current = active.size();
        }
        var products = products();
        require(
                !products.isEmpty(),
                500,
                views
                        ? "Không tìm thấy shop hoặc sản phẩm để tạo lượt xem."
                        : "Không tìm thấy shop hoặc sản phẩm để tạo sự kiện hoạt động.");
        var users =
                store.find(
                        "users",
                        m("createdAt", m("$lte", now)),
                        views ? m() : m("createdAt", 1),
                        0,
                        0);
        if (!views && target <= current)
            return m(
                    "message",
                    "Hệ thống đã có "
                            + current
                            + " khách hàng hoạt động trong 30 ngày (đã đạt hoặc vượt mức "
                            + strNumber(target)
                            + ").",
                    "currentMau",
                    current,
                    "targetMau",
                    target,
                    "addedUsers",
                    0);
        List<Map<String, Object>> events = new ArrayList<>();
        int selected = 0;
        if (views) {
            require(!users.isEmpty(), 500, "Không tìm thấy khách hàng nào trong hệ thống.");
            for (long i = 0; i < Math.max(0, Math.ceil(target - current)); i++) {
                var user = users.get(ThreadLocalRandom.current().nextInt(users.size()));
                var product = products.get(ThreadLocalRandom.current().nextInt(products.size()));
                events.add(
                        event(
                                user,
                                product,
                                "product_view",
                                batch,
                                "customer_views_boost",
                                start,
                                now,
                                true));
            }
        } else {
            var inactive =
                    users.stream()
                            .filter(u -> !active.contains(u.get("id")))
                            .limit(Math.max(0, (long) (target - current)))
                            .toList();
            selected = inactive.size();
            for (var user : inactive) {
                int count = ThreadLocalRandom.current().nextInt(2, 5);
                for (int i = 0; i < count; i++) {
                    var product =
                            products.get(ThreadLocalRandom.current().nextInt(products.size()));
                    String type = TYPES.get(ThreadLocalRandom.current().nextInt(TYPES.size()));
                    events.add(
                            event(
                                    user,
                                    product,
                                    type,
                                    batch,
                                    "customer_activity_simulation",
                                    start,
                                    now,
                                    false));
                }
            }
        }
        for (var event : events) projections.appendShopEvent(event);
        return views
                ? m(
                        "success",
                        true,
                        "batchId",
                        batch,
                        "previousViews",
                        current,
                        "newViews",
                        current + events.size(),
                        "targetViews",
                        target,
                        "addedViews",
                        events.size())
                : m(
                        "success",
                        true,
                        "batchId",
                        batch,
                        "previousMau",
                        current,
                        "newMau",
                        current + selected,
                        "targetMau",
                        target,
                        "activatedUsersCount",
                        selected,
                        "eventsCreatedCount",
                        events.size());
    }

    private String strNumber(double n) {
        return n == (long) n ? String.valueOf((long) n) : String.valueOf(n);
    }

    public Map<String, Object> revert() {
        return m("success", true, "deletedCount", projections.removeSimulatedEvents());
    }
}
