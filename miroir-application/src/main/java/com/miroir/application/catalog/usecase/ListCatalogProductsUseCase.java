package com.miroir.application.catalog.usecase;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.CatalogSupport;

import java.util.*;

public final class ListCatalogProductsUseCase {
    private final CatalogSupport catalog;

    public ListCatalogProductsUseCase(CatalogSupport catalog) {
        this.catalog = catalog;
    }

    private static void priceBound(Map<String, Object> filter, String field, String operator) {
        if (field == null) return;
        try {
            double value = Double.parseDouble(field);
            if (Double.isFinite(value)) filter.put(operator, value);
        } catch (NumberFormatException ignored) {
        }
    }

    public Map<String, Object> execute(
            com.miroir.application.catalog.query.CatalogFilterQuery inputQuery) {
        var query = inputQuery;
        var shops = catalog.eligibleShops();
        Map<Object, Map<String, Object>> byId = new HashMap<>();
        shops.forEach(s -> byId.put(s.get("id"), s));
        var filter = catalog.sellable();
        filter.put("shopId", m("$in", new ArrayList<>(byId.keySet())));
        String shop = str(query.shopId());
        if (!shop.isBlank())
            filter.put("shopId", byId.containsKey(shop) ? shop : "__missing_active_shop__");
        if (!str(query.category()).isBlank()) filter.put("category", str(query.category()));
        if (!str(query.gender()).isBlank())
            filter.put("gender", m("$in", List.of(str(query.gender()), "unisex")));
        Map<String, Object> price = m();
        priceBound(price, query.minPrice(), "$gte");
        priceBound(price, query.maxPrice(), "$lte");
        if (!price.isEmpty()) filter.put("price", price);
        String search = str(query.search()).trim();
        if (!search.isBlank())
            filter.put(
                    "$or",
                    List.of("name", "category", "description", "styleTags").stream()
                            .map(k -> m(k, m("$regex", search, "$options", "i")))
                            .toList());
        int page = catalog.page(query), limit = catalog.limit(query);
        long total = catalog.store.count("products", filter);
        var products =
                catalog.store.aggregate(
                        "products",
                        List.of(
                                m("$match", filter),
                                // Public catalog responses do not use vectors. Keep them out of
                                // the sorting working set, especially on memory-limited Atlas tiers.
                                m("$unset", "embedding"),
                                m("$addFields", m("_catalogOrder", m("$toHashedIndexKey", "$id"))),
                                m("$sort", m("_catalogOrder", 1, "_id", 1)),
                                m("$skip", (page - 1) * limit),
                                m("$limit", limit)));
        var result =
                catalog.sold(products).stream()
                        .map(
                                p -> {
                                    var out = catalog.publicProduct(p, false);
                                    out.put(
                                            "shop",
                                            byId.containsKey(p.get("shopId"))
                                                    ? catalog.publicShop(byId.get(p.get("shopId")))
                                                    : null);
                                    return out;
                                })
                        .toList();
        return m(
                "success",
                true,
                "products",
                result,
                "pagination",
                m(
                        "page",
                        page,
                        "limit",
                        limit,
                        "total",
                        total,
                        "totalPages",
                        Math.max(1, (total + limit - 1) / limit),
                        "order",
                        "mixed"));
    }
}
