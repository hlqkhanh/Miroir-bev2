package com.miroir.infrastructure.mongo.identity;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.CatalogCacheOutboxPort;
import com.miroir.application.identity.AccountProfilePort;
import com.miroir.domain.identity.model.Account;
import com.miroir.domain.identity.repository.AccountRepository;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.util.*;

public final class MongoAccountRepository implements AccountRepository, AccountProfilePort {
    private final MongoTemplate mongo;
    private final CatalogCacheOutboxPort outbox;

    public MongoAccountRepository(MongoTemplate mongo) {
        this(mongo, CatalogCacheOutboxPort.disabled());
    }

    public MongoAccountRepository(MongoTemplate mongo, CatalogCacheOutboxPort outbox) {
        this.mongo = mongo;
        this.outbox = outbox == null ? CatalogCacheOutboxPort.disabled() : outbox;
    }

    private String collection(String role) {
        return "admin".equals(role) ? "admin_users" : "shop".equals(role) ? "shop_owners" : "users";
    }

    private Query id(String id) {
        return Query.query(Criteria.where("businessId").is(id));
    }

    private Optional<Account> find(String role, Query query) {
        var row = mongo.findOne(query, AccountDocument.class, collection(role));
        if (row == null) return Optional.empty();
        return Optional.of(
                new Account(
                        new Account.State(
                                str(row.businessId()),
                                role,
                                str(row.email()),
                                str(row.name()),
                                str(row.passwordHash()),
                                str(row.status()),
                                Boolean.TRUE.equals(row.profileCompleted()),
                                Boolean.TRUE.equals(row.profileSkipped()),
                                row.createdAt(),
                                row.updatedAt()),
                        false));
    }

    public Optional<Account> findById(String role, String id) {
        return find(role, id(id));
    }

    public Optional<Account> findByEmail(String role, String email) {
        return find(role, Query.query(Criteria.where("email").is(email)));
    }

    public void save(Account root) {
        var state = root.original();
        if (root.isNew()) {
            boolean customer = "user".equals(root.role());
            var document = new Document();
            mongo.getConverter()
                    .write(
                            new AccountDocument(
                                    null,
                                    state.id(),
                                    state.email(),
                                    state.name(),
                                    state.passwordHash(),
                                    state.status(),
                                    customer ? false : null,
                                    customer ? false : null,
                                    state.createdAt(),
                                    state.createdAt()),
                            document);
            if (customer) {
                document.put("profile", new Document());
                document.put(
                        "welcomeOffer",
                        new Document("status", "available")
                                .append("percent", 50)
                                .append("grantedAt", Date.from(state.createdAt()))
                                .append("redeemedOrderId", null));
            }
            mongo.insert(document, collection(root.role()));
        } else if (root.changedStatus() != null) {
            mongo.updateFirst(
                    id(root.id()),
                    new Update()
                            .set("status", root.changedStatus())
                            .set("updatedAt", root.updatedAt()),
                    AccountDocument.class,
                    "shop_owners");
            outbox.recordInvalidation("shop_owners", root.id(), root.updatedAt());
        } else if (root.adminProvisioned()) {
            mongo.updateFirst(
                    id(root.id()),
                    new Update()
                            .set("email", state.email())
                            .set("name", root.provisionedName())
                            .set("passwordHash", root.provisionedHash())
                            .set("status", "active")
                            .set("updatedAt", root.updatedAt()),
                    AccountDocument.class,
                    "admin_users");
        } else if (root.profileChanged()) {
            var update =
                    new Update()
                            .set("profileSkipped", root.skipped())
                            .set("updatedAt", root.updatedAt());
            if (root.completedChanged()) update.set("profileCompleted", root.completed());
            mongo.updateFirst(
                    id(root.id()), update, AccountDocument.class, collection(root.role()));
        }
    }

    public void applyChanges(
            String userId, com.miroir.application.identity.model.ProfileChanges changes) {
        var account =
                mongo.findOne(
                        Query.query(Criteria.where("id").is(userId)), Document.class, "users");
        var profile = new Document(obj(account == null ? null : account.get("profile")));
        profileField(profile, "gender", changes.gender());
        profileField(profile, "bodyShape", changes.bodyShape());
        profileField(profile, "skinTone", changes.skinTone());
        profileField(profile, "modelImageUrl", changes.modelImageUrl());
        profileField(profile, "modelImagePublicId", changes.modelImagePublicId());
        profileField(profile, "fitPreference", changes.fitPreference());
        if (changes.stylePreferences().specified())
            profile.put(
                    "stylePreferences",
                    changes.stylePreferences().value().stream()
                            .collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
        if (changes.measurements().specified()) {
            var measures = m();
            var value = changes.measurements().value();
            if (value.height() != null) measures.put("height", value.height());
            if (value.weight() != null) measures.put("weight", value.weight());
            if (value.bust() != null) measures.put("bust", value.bust());
            if (value.waist() != null) measures.put("waist", value.waist());
            if (value.hips() != null) measures.put("hips", value.hips());
            if (value.shoulder() != null) measures.put("shoulder", value.shoulder());
            profile.put("measurements", measures);
        }
        if (changes.fitConsentAt().specified())
            profile.put(
                    "fitConsentAt",
                    changes.fitConsentAt().value() == null
                            ? null
                            : Date.from(changes.fitConsentAt().value()));
        mongo.updateFirst(
                id(userId), new Update().set("profile", profile), AccountDocument.class, "users");
    }

    private static void profileField(
            Map<String, Object> profile,
            String name,
            com.miroir.domain.shared.Change<String> field) {
        if (field.specified()) profile.put(name, field.value());
    }
}
