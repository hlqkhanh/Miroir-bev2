package com.miroir.infrastructure.mongo.identity;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.identity.IdentityQueries;
import com.miroir.application.identity.model.AccountSnapshot;
import com.miroir.domain.billing.SubscriptionPolicy;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.time.Instant;
import java.util.*;

public final class MongoIdentityQueries implements IdentityQueries {
    private final MongoTemplate mongo;

    public MongoIdentityQueries(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    private String collection(String role) {
        return "admin".equals(role) ? "admin_users" : "shop".equals(role) ? "shop_owners" : "users";
    }

    private Document find(String role, String id) {
        return mongo.findOne(
                Query.query(Criteria.where("id").is(id)), Document.class, collection(role));
    }

    private String nullable(Map<String, Object> value, String field) {
        return value.get(field) == null ? null : str(value.get(field));
    }

    private Instant expiry(Object value) {
        if (value instanceof Date date) return date.toInstant();
        try {
            return Instant.parse(str(value));
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public Optional<AccountSnapshot> account(String role, String id) {
        var row = find(role, id);
        if (row == null) return Optional.empty();
        var terms = obj(row.get("subscription"));
        var subscription =
                new AccountSnapshot.SubscriptionAccess(
                        text(terms, "planCode"),
                        text(terms, "status"),
                        expiry(terms.get("expiresAt")),
                        nullable(terms, "cycleId"),
                        terms.get("suspendedAt") != null);
        return Optional.of(
                new AccountSnapshot(
                        text(row, "id"),
                        role,
                        nullable(row, "email"),
                        nullable(row, "name"),
                        text(row, "status"),
                        subscription));
    }

    public Optional<ShopRef> shopForOwner(String ownerId) {
        var shop = ownerShopPresentation(ownerId);
        return shop == null
                ? Optional.empty()
                : Optional.of(
                        new ShopRef(text(shop, "id"), text(shop, "ownerId"), text(shop, "status")));
    }

    public Map<String, Object> ownerShopPresentation(String ownerId) {
        return mongo.findOne(
                Query.query(Criteria.where("ownerId").is(ownerId)), Document.class, "shops");
    }

    public Map<String, Object> publicAccount(String role, String id) {
        var user = find(role, id);
        var result = pick(user, "id", "email", "name", "status", "createdAt", "updatedAt");
        if ("user".equals(role)) {
            result.put("profile", user.getOrDefault("profile", m()));
            result.put("welcomeOffer", user.get("welcomeOffer"));
            result.put("favoriteProductIds", user.getOrDefault("favoriteProductIds", List.of()));
            result.put("profileCompleted", yes(user.get("profileCompleted")));
            result.put("profileSkipped", yes(user.get("profileSkipped")));
        }
        if (!"admin".equals(role))
            result.put(
                    "subscription",
                    SubscriptionPolicy.summary(
                            "shop".equals(role) ? "shop_owner" : "user",
                            obj(user.get("subscription"))));
        return result;
    }
}
