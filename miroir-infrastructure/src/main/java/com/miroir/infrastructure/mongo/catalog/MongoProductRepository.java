package com.miroir.infrastructure.mongo.catalog;

import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.shared.DomainViolation.*;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.CatalogCacheOutboxPort;
import com.miroir.application.catalog.ProductDetailsPort;
import com.miroir.application.shared.Store;
import com.miroir.domain.catalog.model.*;
import com.miroir.domain.catalog.repository.ProductRepository;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Instant;
import java.util.*;

public final class MongoProductRepository
        implements ProductRepository,
                ProductDetailsPort,
                com.miroir.application.catalog.ProductEmbeddingPort {

    private final Store store;

    private final MongoTemplate mongo;
    private final com.miroir.application.catalog.image.ProductImageWork imageWork;
    private final CatalogCacheOutboxPort outbox;

    public MongoProductRepository(Store store, MongoTemplate mongo) {
        this(store, mongo, null, CatalogCacheOutboxPort.disabled());
    }

    public MongoProductRepository(Store store, MongoTemplate mongo,
            com.miroir.application.catalog.image.ProductImageWork imageWork) {
        this(store, mongo, imageWork, CatalogCacheOutboxPort.disabled());
    }

    public MongoProductRepository(
            Store store,
            MongoTemplate mongo,
            com.miroir.application.catalog.image.ProductImageWork imageWork,
            CatalogCacheOutboxPort outbox) {
        this.store = store;
        this.mongo = mongo;
        this.imageWork = imageWork;
        this.outbox = outbox == null ? CatalogCacheOutboxPort.disabled() : outbox;
    }

    private ProductPrice price(Object value) {
        double n = numberValue(value);
        return Double.isFinite(n) && n >= 0 ? new ProductPrice(n) : null;
    }

    private Instant instant(Object x) {
        return x instanceof Date d ? d.toInstant() : null;
    }

    public Optional<Product> findById(String id) {
        var d =
                mongo.findOne(
                        Query.query(Criteria.where("businessId").is(id)), ProductDocument.class);
        return d == null
                ? Optional.empty()
                : Optional.of(
                        new Product(
                                id,
                                str(d.shopId()),
                                str(d.name()),
                                price(d.price()),
                                str(d.status()),
                                d.createdAt(),
                                d.updatedAt(),
                                false));
    }

    public void save(Product p) {
        if (p.isNew()) {
            mongo.insert(
                    new ProductDocument(
                            null,
                            p.id(),
                            p.shopId(),
                            p.name(),
                            p.price().amount(),
                            p.status(),
                            null,
                            p.createdAt(),
                            p.updatedAt(),
                            true,
                            null));
            outbox.recordInvalidation("products", p.id(), p.updatedAt());
            return;
        }
        var patch = new Update().set("updatedAt", p.updatedAt());
        if (p.changes().contains(Product.Field.NAME)) patch.set("name", p.name());
        if (p.changes().contains(Product.Field.PRICE)) patch.set("price", p.price().amount());
        if (p.changes().contains(Product.Field.STATUS)) patch.set("status", p.status());
        if (p.changes().contains(Product.Field.EMBEDDING_RESET))
            patch.set("embeddingStale", true)
                    .set("embeddingTextHash", null)
                    .set("embeddingUpdatedAt", null);
        var filter = Criteria.where("businessId").is(p.id()).and("shopId").is(p.shopId());
        if (p.originalUpdatedAt() != null) filter.and("updatedAt").is(p.originalUpdatedAt());
        var query = Query.query(filter);
        long changed = mongo.updateFirst(query, patch, ProductDocument.class).getModifiedCount();
        require(
                changed > 0 || mongo.exists(query, ProductDocument.class),
                Kind.CONFLICT,
                "Product changed; reload and try again.");
        outbox.recordInvalidation("products", p.id(), p.updatedAt());
    }

    public void delete(Product p) {
        mongo.remove(
                Query.query(Criteria.where("businessId").is(p.id()).and("shopId").is(p.shopId())),
                ProductDocument.class);
        outbox.recordInvalidation("products", p.id(), Instant.now());
    }

    public void apply(String id, Map<String, Object> attributes) {
        var patch = copy(attributes);
        for (String key :
                List.of(
                        "id",
                        "shopId",
                        "name",
                        "price",
                        "status",
                        "createdAt",
                        "updatedAt",
                        "embeddingStale",
                        "embeddingTextHash",
                        "embeddingUpdatedAt",
                        "_id")) patch.remove(key);
        if (!patch.isEmpty()) store.update("products", m("id", id), m("$set", patch), false, false);
        if (imageWork != null && (patch.containsKey("imageUrl") || patch.containsKey("imagePublicId")))
            imageWork.enqueue(id, false, Instant.now());
    }

    public void applyChanges(
            String id, com.miroir.application.catalog.model.ProductChanges changes) {
        apply(id, ProductChangesMapper.document(changes));
    }

    public Map<String, Object> view(String id) {
        return store.one("products", m("id", id));
    }

    public void clearImage(String id) {
        store.update(
                "products",
                m("id", id),
                m("$set", m("imageUrl", "", "imagePublicId", "")),
                false,
                false);
        if (imageWork != null) imageWork.enqueue(id, false, Instant.now());
        outbox.recordInvalidation("products", id, Instant.now());
    }

    public void clearVariantCost(String id, String variantId) {
        var filter = m("id", id, "variants.id", variantId);
        require(
                store.one("products", filter) != null,
                Kind.NOT_FOUND,
                "Product variant was not found.");
        store.update("products", filter, m("$set", m("variants.$.costPrice", null)), false, false);
        outbox.recordInvalidation("products", id, Instant.now());
    }

    public void applyEmbedding(String id, Map<String, Object> fields) {
        var patch = m();
        for (String key :
                List.of("embedding", "embeddingStale", "embeddingTextHash", "embeddingUpdatedAt"))
            if (fields.containsKey(key)) patch.put(key, fields.get(key));
        if (!patch.isEmpty()) store.update("products", m("id", id), m("$set", patch), false, false);
    }
}
