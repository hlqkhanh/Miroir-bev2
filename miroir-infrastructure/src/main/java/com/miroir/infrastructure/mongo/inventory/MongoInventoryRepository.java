package com.miroir.infrastructure.mongo.inventory;

import static com.miroir.domain.shared.DomainViolation.*;

import com.miroir.application.catalog.CatalogCacheOutboxPort;
import com.miroir.domain.inventory.*;
import com.miroir.infrastructure.mongo.catalog.ProductDocument;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Instant;
import java.util.Optional;

public final class MongoInventoryRepository implements InventoryRepository {
    private final MongoTemplate mongo;
    private final CatalogCacheOutboxPort outbox;

    public MongoInventoryRepository(MongoTemplate mongo) {
        this(mongo, CatalogCacheOutboxPort.disabled());
    }

    public MongoInventoryRepository(MongoTemplate mongo, CatalogCacheOutboxPort outbox) {
        this.mongo = mongo;
        this.outbox = outbox == null ? CatalogCacheOutboxPort.disabled() : outbox;
    }

    public Optional<InventoryItem> find(String productId, String variantId) {
        var product =
                mongo.findOne(
                        Query.query(Criteria.where("businessId").is(productId)),
                        ProductDocument.class);
        if (product == null) return Optional.empty();
        return product.variantList().stream()
                .filter(variant -> variantId.equals(variant.businessId()))
                .findFirst()
                .map(
                        variant ->
                                new InventoryItem(
                                        productId,
                                        variantId,
                                        product.shopId(),
                                        variant.enabled(),
                                        variant.available()));
    }

    public void reserve(StockReservation reservation, Instant now) {
        var available =
                Criteria.where("businessId")
                        .is(reservation.variantId())
                        .and("active")
                        .is(true)
                        .and("stockQuantity")
                        .gte(reservation.quantity());
        var query =
                Query.query(
                        Criteria.where("businessId")
                                .is(reservation.productId())
                                .and("status")
                                .is("published")
                                .and("variants")
                                .elemMatch(available));
        var update =
                new Update()
                        .inc("variants.$.stockQuantity", -reservation.quantity())
                        .set("updatedAt", now);
        long changed = mongo.updateFirst(query, update, ProductDocument.class).getModifiedCount();
        require(
                changed > 0,
                Kind.CONFLICT,
                "Stock changed for " + reservation.productName() + ". No order was created.");
        outbox.recordInvalidation("products", reservation.productId(), now);
    }

    public void restore(StockReservation reservation, Instant now) {
        var query =
                Query.query(
                        Criteria.where("businessId")
                                .is(reservation.productId())
                                .and("variants.businessId")
                                .is(reservation.variantId()));
        mongo.updateFirst(
                query,
                new Update()
                        .inc("variants.$.stockQuantity", reservation.quantity())
                        .set("availability", "in_stock")
                        .set("updatedAt", now),
                ProductDocument.class);
        outbox.recordInvalidation("products", reservation.productId(), now);
    }
}
