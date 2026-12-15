package com.miroir.infrastructure.mongo.identity;

import static com.miroir.domain.shared.DomainViolation.*;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.CatalogCacheOutboxPort;
import com.miroir.application.identity.ShopDetailsPort;
import com.miroir.application.identity.model.ShopAttributes;
import com.miroir.domain.identity.model.*;
import com.miroir.domain.identity.repository.ShopRepository;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.util.*;

public final class MongoShopRepository implements ShopRepository, ShopDetailsPort {
    private final MongoTemplate mongo;
    private final CatalogCacheOutboxPort outbox;

    public MongoShopRepository(MongoTemplate mongo) {
        this(mongo, CatalogCacheOutboxPort.disabled());
    }

    public MongoShopRepository(MongoTemplate mongo, CatalogCacheOutboxPort outbox) {
        this.mongo = mongo;
        this.outbox = outbox == null ? CatalogCacheOutboxPort.disabled() : outbox;
    }

    private Query id(String id) {
        return Query.query(Criteria.where("businessId").is(id));
    }

    private Optional<Shop> find(Query query) {
        var stored = mongo.findOne(query, ShopDocument.class);
        if (stored == null) return Optional.empty();
        var settings = stored.paymentSettings();
        var bank =
                settings == null
                        ? BankTransferSettings.empty()
                        : new BankTransferSettings(
                                Boolean.TRUE.equals(settings.bankTransferEnabled()),
                                settings.bankName(),
                                settings.accountHolder(),
                                settings.accountNumber(),
                                settings.qrImageUrl(),
                                settings.qrImagePublicId());
        return Optional.of(
                new Shop(
                        str(stored.businessId()),
                        stored.ownerId(),
                        str(stored.name()),
                        str(stored.slug()),
                        str(stored.status()),
                        bank,
                        stored.createdAt(),
                        stored.updatedAt(),
                        false));
    }

    public Optional<Shop> findById(String id) {
        return find(id(id));
    }

    public Optional<Shop> findByOwnerId(String ownerId) {
        return find(Query.query(Criteria.where("ownerId").is(ownerId)));
    }

    public boolean ownerHasShop(String ownerId) {
        return mongo.exists(Query.query(Criteria.where("ownerId").is(ownerId)), ShopDocument.class);
    }

    public boolean slugUsed(String slug, String excluded) {
        var condition = Criteria.where("slug").is(slug);
        if (excluded != null) condition.and("businessId").ne(excluded);
        return mongo.exists(Query.query(condition), ShopDocument.class);
    }

    private Document bank(Shop shop) {
        var stored =
                mongo.findOne(
                        Query.query(Criteria.where("id").is(shop.id())), Document.class, "shops");
        var result = new Document(obj(stored == null ? null : stored.get("paymentSettings")));
        var bank = shop.bank();
        result.putAll(
                m(
                        "bankTransferEnabled",
                        bank.enabled(),
                        "bankName",
                        bank.bankName(),
                        "accountHolder",
                        bank.accountHolder(),
                        "accountNumber",
                        bank.accountNumber(),
                        "qrImageUrl",
                        bank.qrImageUrl(),
                        "qrImagePublicId",
                        bank.qrImagePublicId()));
        return result;
    }

    public void save(Shop shop) {
        if (shop.isNew()) {
            var document = new Document();
            mongo.getConverter()
                    .write(
                            new ShopDocument(
                                    null,
                                    shop.id(),
                                    shop.ownerId(),
                                    shop.name(),
                                    shop.slug(),
                                    shop.status(),
                                    null,
                                    shop.createdAt(),
                                    shop.updatedAt()),
                            document);
            document.put("ownerId", shop.ownerId());
            if (shop.changes().contains(Shop.Field.BANK))
                document.put("paymentSettings", bank(shop));
            mongo.insert(document, "shops");
            outbox.recordInvalidation("shops", shop.id(), shop.updatedAt());
            return;
        }
        var patch = new Update().set("updatedAt", shop.updatedAt());
        for (var field : shop.changes())
            switch (field) {
                case OWNER -> patch.set("ownerId", shop.ownerId());
                case NAME -> patch.set("name", shop.name());
                case SLUG -> patch.set("slug", shop.slug());
                case STATUS -> patch.set("status", shop.status());
                case BANK -> patch.set("paymentSettings", bank(shop));
            }
        var condition =
                Criteria.where("businessId")
                        .is(shop.id())
                        .and("ownerId")
                        .is(shop.originalOwnerId());
        if (shop.originalUpdatedAt() != null)
            condition.and("updatedAt").is(shop.originalUpdatedAt());
        var query = Query.query(condition);
        long changed = mongo.updateFirst(query, patch, ShopDocument.class).getModifiedCount();
        require(
                changed > 0 || mongo.exists(query, ShopDocument.class),
                Kind.CONFLICT,
                "Shop changed; reload and try again.");
        outbox.recordInvalidation("shops", shop.id(), shop.updatedAt());
    }

    public void applyAttributes(String id, ShopAttributes attributes) {
        var patch = new Update();
        if (attributes.description().specified())
            patch.set("description", attributes.description().value());
        if (attributes.logoUrl().specified()) patch.set("logoUrl", attributes.logoUrl().value());
        if (attributes.coverUrl().specified()) patch.set("coverUrl", attributes.coverUrl().value());
        if (attributes.contact().specified()) {
            var stored =
                    mongo.findOne(
                            Query.query(Criteria.where("id").is(id)), Document.class, "shops");
            var contact = new Document(obj(stored.get("contact")));
            var input = attributes.contact().value();
            put(contact, "email", input.email());
            put(contact, "phone", input.phone());
            put(contact, "address", input.address());
            put(contact, "website", input.website());
            put(contact, "facebook", input.facebook());
            put(contact, "instagram", input.instagram());
            patch.set("contact", contact);
        }
        if (!patch.getUpdateObject().isEmpty())
            mongo.updateFirst(id(id), patch, ShopDocument.class);
    }

    private void put(Document document, String field, String value) {
        if (value != null) document.put(field, value);
    }
}
