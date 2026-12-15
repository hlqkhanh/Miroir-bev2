package com.miroir.application.catalog;

import com.miroir.application.catalog.query.CatalogFilterQuery;

/** Length-prefixed values avoid ambiguous keys and ignore HTTP parameter order. */
public final class CatalogCacheKeys {
    private CatalogCacheKeys() {}

    public static String listing(String resource, CatalogFilterQuery query, CatalogSupport catalog) {
        return parts(
                resource,
                Integer.toString(catalog.page(query)),
                Integer.toString(catalog.limit(query)),
                query.shopId(),
                query.category(),
                query.gender(),
                query.minPrice(),
                query.maxPrice(),
                query.search() == null ? null : query.search().trim(),
                query.status());
    }

    public static String shop(String id) {
        return parts("shop", id);
    }

    public static String product(String id) {
        return parts("product-detail", id);
    }

    private static String parts(String... values) {
        var key = new StringBuilder();
        for (String value : values) {
            String text = value == null ? "" : value;
            key.append(text.length()).append(':').append(text);
        }
        return key.toString();
    }
}
