package com.miroir.infrastructure.mongo.catalog;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.ProductManagementQueries;
import com.miroir.application.catalog.model.ManagedProduct;
import com.miroir.application.catalog.query.CatalogFilterQuery;
import com.miroir.application.shared.Store;
import com.miroir.application.shared.input.SnapshotInputReaders;
import com.miroir.domain.billing.model.ShopSubscription;
import com.miroir.domain.billing.repository.SubscriptionRepository;
import com.miroir.domain.shared.Change;

import java.util.*;

/** Legacy presentation fields stay at this boundary; editing consumes typed snapshots. */
public final class MongoProductManagementQueries implements ProductManagementQueries {
    private final Store store;
    private final SubscriptionRepository subscriptions;

    public MongoProductManagementQueries(Store store, SubscriptionRepository subscriptions) {
        this.store = store;
        this.subscriptions = subscriptions;
    }

    public Optional<Shop> shopForOwner(String ownerId) {
        var row = store.one("shops", m("ownerId", ownerId));
        return row == null
                ? Optional.empty()
                : Optional.of(new Shop(text(row, "id"), text(row, "status")));
    }

    public Optional<ManagedProduct> ownedProduct(String shopId, String productId) {
        var row = store.one("products", m("id", productId, "shopId", shopId));
        if (row == null) return Optional.empty();
        var variants =
                docs(row.get("variants")).stream()
                        .map(
                                variant ->
                                        new ManagedProduct.StoredVariant(
                                                SnapshotInputReaders.readVariantInput(variant),
                                                variant.containsKey("costPrice")
                                                        ? Change.set(
                                                                variant.get("costPrice") == null
                                                                        ? null
                                                                        : ((Number)
                                                                                        variant.get(
                                                                                                "costPrice"))
                                                                                .longValue())
                                                        : Change.<Long>unchanged()))
                        .toList();
        return Optional.of(new ManagedProduct(text(row, "id"), text(row, "shopId"), variants));
    }

    public Optional<ShopSubscription> subscription(String ownerId) {
        return subscriptions.findSubscription(ownerId);
    }

    public boolean productIdExists(String id) {
        return store.one("products", m("id", id)) != null;
    }

    public boolean skuUsedByAnotherProduct(String shopId, String excluded, String sku) {
        return store.one(
                        "products",
                        m("shopId", shopId, "id", m("$ne", excluded), "variants.sku", sku))
                != null;
    }

    public Map<String, Object> productPresentation(String id) {
        return store.one("products", m("id", id));
    }

    public List<Map<String, Object>> listPresentations(String shopId, CatalogFilterQuery query) {
        var filter = m("shopId", shopId);
        if (!str(query.status()).isBlank()) filter.put("status", query.status());
        if (!str(query.category()).isBlank()) filter.put("category", query.category());
        return store.find("products", filter, m("createdAt", -1), 0, 0);
    }
}
