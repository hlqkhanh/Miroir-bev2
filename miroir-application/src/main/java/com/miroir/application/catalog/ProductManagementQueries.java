package com.miroir.application.catalog;

import com.miroir.application.catalog.model.ManagedProduct;
import com.miroir.application.catalog.query.CatalogFilterQuery;
import com.miroir.domain.billing.model.ShopSubscription;

import java.util.*;

public interface ProductManagementQueries {
    record Shop(String id, String status) {
        public boolean active() {
            return "active".equals(status);
        }
    }

    Optional<Shop> shopForOwner(String ownerId);

    Optional<ManagedProduct> ownedProduct(String shopId, String productId);

    Optional<ShopSubscription> subscription(String ownerId);

    boolean productIdExists(String id);

    boolean skuUsedByAnotherProduct(String shopId, String excludedProductId, String sku);

    /** Response projection only; no business operation consumes this document. */
    Map<String, Object> productPresentation(String id);

    List<Map<String, Object>> listPresentations(String shopId, CatalogFilterQuery query);
}
