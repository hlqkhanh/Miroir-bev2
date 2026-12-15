package com.miroir.application.catalog.usecase;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.CatalogSupport;
import java.util.*;

public final class GetCatalogProductUseCase {
    private final CatalogSupport catalog;
    public GetCatalogProductUseCase(CatalogSupport catalog) {
        this.catalog = catalog;
    }

    public Map<String, Object> execute(String id) {
        var product = catalog.product(id);
        var shop = catalog.eligibleShop(text(product, "shopId"));
        product = copy(product);
        product.remove("embedding");
        var publicShop = catalog.publicShop(shop);
        publicShop.remove("displayName");
        product.put("shop", publicShop);
        return product;
    }
}
