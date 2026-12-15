package com.miroir.application.catalog;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.domain.billing.SubscriptionPolicy;

import java.util.*;

public final class CatalogSupport {
    public final ReadStore store;

    public CatalogSupport(ReadStore store) {
        this.store = store;
    }

    public List<Map<String, Object>> eligibleShops() {
        List<Map<String, Object>> shops = store.find("shops", m("status", "active"), m(), 0, 0);
        Map<String, Map<String, Object>> owners = new HashMap<>();
        for (var owner :
                store.find(
                        "shop_owners",
                        m("id", m("$in", shops.stream().map(x -> x.get("ownerId")).toList())),
                        m(),
                        0,
                        0)) owners.put(text(owner, "id"), owner);
        return shops.stream()
                .filter(
                        s -> {
                            var owner = owners.get(text(s, "ownerId"));
                            return owner != null
                                    && "active".equals(owner.get("status"))
                                    && SubscriptionPolicy.active(obj(owner.get("subscription")))
                                    && at(owner, "subscription.suspendedAt") == null;
                        })
                .toList();
    }

    public Map<String, Object> publicShop(Map<String, Object> shop) {
        Map<String, Object> out = pick(shop, "id", "name", "slug");
        out.put("displayName", shop.get("name"));
        for (String k : List.of("description", "logoUrl", "coverUrl"))
            out.put(k, shop.getOrDefault(k, ""));
        var contact = obj(shop.get("contact"));
        out.put(
                "contact",
                m(
                        "address",
                        contact.getOrDefault("address", ""),
                        "email",
                        contact.getOrDefault("email", ""),
                        "phone",
                        contact.getOrDefault("phone", "")));
        return out;
    }

    public Map<String, Object> publicProduct(Map<String, Object> p, boolean cost) {
        Map<String, Object> out =
                pick(
                        p,
                        "id",
                        "shopId",
                        "name",
                        "category",
                        "price",
                        "gender",
                        "availability",
                        "status",
                        "createdAt",
                        "updatedAt",
                        "embeddingUpdatedAt");
        for (String k :
                List.of(
                        "description",
                        "imageUrl",
                        "imagePublicId",
                        "material",
                        "fitType",
                        "fitCategory")) out.put(k, p.getOrDefault(k, ""));
        for (String k : List.of("colors", "sizes", "styleTags", "occasionTags"))
            out.put(k, p.getOrDefault(k, List.of()));
        out.put("fitIntent", p.getOrDefault("fitIntent", "regular"));
        out.put("embeddingStale", yes(p.get("embeddingStale")));
        out.put("soldCount", Math.max(0, number(p.get("soldCount"))));
        out.put(
                "variants",
                docs(p.get("variants")).stream()
                        .map(
                                v -> {
                                    var x = copy(v);
                                    if (!cost) x.remove("costPrice");
                                    return x;
                                })
                        .toList());
        return out;
    }

    public List<Map<String, Object>> sold(List<Map<String, Object>> products) {
        var ids = products.stream().map(p -> p.get("id")).toList();
        if (ids.isEmpty()) return products;
        Map<Object, Long> counts = new HashMap<>();
        for (var row :
                store.aggregate(
                        "orders",
                        List.of(
                                m(
                                        "$match",
                                        m(
                                                "orderStatus",
                                                "delivered",
                                                "paymentStatus",
                                                "paid",
                                                "mockSeed",
                                                m("$exists", false),
                                                "items.productId",
                                                m("$in", ids))),
                                m("$unwind", "$items"),
                                m("$match", m("items.productId", m("$in", ids))),
                                m(
                                        "$group",
                                        m(
                                                "_id",
                                                "$items.productId",
                                                "quantity",
                                                m("$sum", "$items.quantity"))))))
            counts.merge(row.get("_id"), number(row.get("quantity")), Long::sum);
        for (var row :
                store.aggregate(
                        "catalog_sales",
                        List.of(
                                m("$match", m("productId", m("$in", ids))),
                                m(
                                        "$group",
                                        m(
                                                "_id",
                                                "$productId",
                                                "quantity",
                                                m("$sum", "$quantity"))))))
            counts.merge(row.get("_id"), number(row.get("quantity")), Long::sum);
        return products.stream()
                .map(
                        p -> {
                            var x = copy(p);
                            x.put("soldCount", counts.getOrDefault(p.get("id"), 0L));
                            return x;
                        })
                .toList();
    }

    public Map<String, Object> sellable() {
        return m(
                "status",
                "published",
                "availability",
                "in_stock",
                "variants",
                m("$elemMatch", m("active", true, "stockQuantity", m("$gt", 0))));
    }

    public Map<String, Object> product(String id) {
        var filter = sellable();
        filter.put("id", id);
        var p = store.one("products", filter);
        require(p != null, 404, "Product was not found.");
        return sold(List.of(p)).getFirst();
    }

    public Map<String, Object> eligibleShop(String id) {
        return eligibleShops().stream()
                .filter(s -> id.equals(s.get("id")))
                .findFirst()
                .orElseThrow(() -> new ApiFailure(404, "Shop subscription is inactive."));
    }

    public int page(Map<String, Object> q) {
        return Math.max(1, parse(q.getOrDefault("page", 1), 1));
    }

    public int page(com.miroir.application.catalog.query.CatalogFilterQuery query) {
        return Math.max(1, parse(str(query.page()), 1));
    }

    public int limit(com.miroir.application.catalog.query.CatalogFilterQuery query) {
        return Math.max(1, Math.min(48, parse(str(query.limit()), 12)));
    }

    public int limit(Map<String, Object> q) {
        return Math.max(1, Math.min(48, parse(q.getOrDefault("limit", 12), 12)));
    }

    private int parse(Object x, int fallback) {
        try {
            return Integer.parseInt(str(x));
        } catch (Exception e) {
            return fallback;
        }
    }
}
