package com.miroir.application.catalog;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;

import java.util.*;

public final class PublicCatalogSupport {
    private final ReadStore store;
    private final com.miroir.application.catalog.usecase.SubmitProductReviewUseCase reviews;
    private final CatalogSupport catalog;

    public PublicCatalogSupport(
            ReadStore s,
            CatalogSupport c,
            com.miroir.application.catalog.usecase.SubmitProductReviewUseCase reviews) {
        this.reviews = reviews;
        store = s;
        catalog = c;
    }

    public Map<String, Object> shop(String id) {
        require(
                store.one("shops", m("id", id, "status", "active")) != null,
                404,
                "Shop was not found.");
        return catalog.publicShop(catalog.eligibleShop(id));
    }

    private List<Object> productIds(Map<String, Object> o) {
        return arr(o.getOrDefault("productIds", o.get("products"))).stream()
                .map(
                        v ->
                                v instanceof String
                                        ? v
                                        : obj(v).getOrDefault("productId", obj(v).get("id")))
                .filter(Objects::nonNull)
                .toList();
    }

    public Map<String, Object> outfits(
            com.miroir.application.catalog.query.CatalogFilterQuery inputQuery) {
        var q = inputQuery;
        int page = catalog.page(q), limit = catalog.limit(q);
        var f = m();
        if (!str(q.gender()).isBlank())
            f.put("gender", m("$in", List.of(str(q.gender()), "unisex")));
        if (!str(q.search()).isBlank())
            f.put(
                    "$or",
                    List.of(
                            m("title", m("$regex", str(q.search()).trim(), "$options", "i")),
                            m("name", m("$regex", str(q.search()).trim(), "$options", "i")),
                            m("styleTags", m("$regex", str(q.search()).trim(), "$options", "i"))));
        long total = store.count("outfits", f);
        var outfits = store.find("outfits", f, m("createdAt", -1), (page - 1) * limit, limit);
        var ids = outfits.stream().flatMap(o -> productIds(o).stream()).distinct().toList();
        var shops = catalog.eligibleShops();
        var products =
                catalog.sold(
                        store.find(
                                "products",
                                m(
                                        "id",
                                        m("$in", ids),
                                        "status",
                                        "published",
                                        "shopId",
                                        m("$in", shops.stream().map(s -> s.get("id")).toList())),
                                m(),
                                0,
                                0));
        Map<Object, Map<String, Object>> byId = new HashMap<>();
        for (var p : products) {
            var out = catalog.publicProduct(p, false);
            out.put(
                    "shop",
                    shops.stream()
                            .filter(s -> s.get("id").equals(p.get("shopId")))
                            .map(catalog::publicShop)
                            .findFirst()
                            .orElse(null));
            byId.put(p.get("id"), out);
        }
        return m(
                "outfits",
                outfits.stream()
                        .map(
                                o ->
                                        m(
                                                "id",
                                                o.get("id"),
                                                "title",
                                                o.getOrDefault(
                                                        "title", o.getOrDefault("name", "Outfit")),
                                                "description",
                                                o.getOrDefault("description", ""),
                                                "imageUrl",
                                                o.getOrDefault("imageUrl", ""),
                                                "gender",
                                                o.getOrDefault("gender", ""),
                                                "styleTags",
                                                o.getOrDefault("styleTags", List.of()),
                                                "products",
                                                productIds(o).stream()
                                                        .map(byId::get)
                                                        .filter(Objects::nonNull)
                                                        .toList()))
                        .toList(),
                "pagination",
                m(
                        "page",
                        page,
                        "limit",
                        limit,
                        "total",
                        total,
                        "totalPages",
                        Math.max(1, (long) Math.ceil((double) total / limit))));
    }

    public Map<String, Object> feedback(
            String user,
            String productId,
            com.miroir.application.catalog.command.ProductReviewCommand inputCommand) {
        var p = store.one("products", m("id", productId));
        var metadata =
                m(
                        "productStyleTags",
                        p == null ? List.of() : p.getOrDefault("styleTags", List.of()),
                        "productColors",
                        p == null ? List.of() : p.getOrDefault("colors", List.of()));
        return reviews.execute(
                user,
                productId,
                numberValue(inputCommand.rating()),
                str(inputCommand.comment()),
                str(inputCommand.fitFeedback()),
                str(inputCommand.context()),
                metadata);
    }
}
