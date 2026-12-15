package com.miroir.controller.shared.response;

import com.miroir.application.catalog.CatalogCacheKeys;
import com.miroir.application.catalog.CatalogSupport;
import com.miroir.application.catalog.query.CatalogFilterQuery;
import com.miroir.controller.catalog.response.CatalogProductsResponse;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class CatalogCacheContractTest {
    @Test
    void cachedResponseKeepsMissingNullAndNestedFieldsExactly() {
        var mapper = new ResponseMapper();
        var product = new LinkedHashMap<String, Object>();
        product.put("id", "p");
        product.put("description", null);
        product.put("price", 120000.0);
        product.put("colors", List.of());
        product.put("variants", List.of(Map.of("id", "v", "stockQuantity", 3)));
        var payload = mapper.read(Map.of("products", List.of(product), "pagination",
                Map.of("page", 1, "limit", 12, "total", 1, "totalPages", 1, "order", "mixed")),
                CatalogProductsResponse.class);
        var codec = mapper.cacheCodec(CatalogProductsResponse.class);
        String before = codec.encode(payload);
        String after = codec.encode(codec.decode(before));
        var json = JsonMapper.builder().build();
        assertEquals(json.readTree(before), json.readTree(after));
        assertTrue(json.readTree(after).path("products").get(0).has("description"));
        assertTrue(json.readTree(after).path("products").get(0).path("description").isNull());
        assertFalse(json.readTree(after).path("products").get(0).has("imageUrl"));
    }

    @Test
    void paginationFiltersAndResourceAreIsolatedWhileDefaultsAreCanonical() {
        var catalog = new CatalogSupport(null);
        var defaults = new CatalogFilterQuery(null, null, null, null, null, null, null, null, null);
        var explicit = new CatalogFilterQuery("", "", "", "", "", "", "1", "12", "");
        assertEquals(CatalogCacheKeys.listing("products", defaults, catalog),
                CatalogCacheKeys.listing("products", explicit, catalog));
        assertNotEquals(CatalogCacheKeys.listing("products", defaults, catalog),
                CatalogCacheKeys.listing("outfits", defaults, catalog));
        for (var query : List.of(
                new CatalogFilterQuery(null, null, null, null, null, null, "2", null, null),
                new CatalogFilterQuery("shop", null, null, null, null, null, null, null, null),
                new CatalogFilterQuery(null, "Dress", null, null, null, null, null, null, null),
                new CatalogFilterQuery(null, null, null, "500", null, null, null, null, null))) {
            assertNotEquals(CatalogCacheKeys.listing("products", defaults, catalog),
                    CatalogCacheKeys.listing("products", query, catalog));
        }
    }
}
