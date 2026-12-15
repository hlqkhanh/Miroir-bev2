package com.miroir.infrastructure.mongo.identity;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.identity.ShopQueries;

import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.util.*;

public final class MongoShopQueries implements ShopQueries {
    private final MongoTemplate mongo;

    public MongoShopQueries(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    private Map<String, Object> project(Document shop) {
        var out = pick(shop, "id", "ownerId", "name", "slug", "status", "createdAt", "updatedAt");
        for (String field : List.of("description", "logoUrl", "coverUrl"))
            out.put(field, shop.getOrDefault(field, ""));
        out.put("contact", shop.getOrDefault("contact", m()));
        out.put(
                "paymentSettings",
                shop.getOrDefault(
                        "paymentSettings",
                        m(
                                "bankTransferEnabled",
                                false,
                                "bankName",
                                "",
                                "accountHolder",
                                "",
                                "accountNumber",
                                "",
                                "qrImageUrl",
                                "",
                                "qrImagePublicId",
                                "")));
        return out;
    }

    public Map<String, Object> presentation(String id) {
        return project(
                mongo.findOne(Query.query(Criteria.where("id").is(id)), Document.class, "shops"));
    }

    public List<Map<String, Object>> presentationsForOwner(String ownerId) {
        return mongo
                .find(
                        Query.query(Criteria.where("ownerId").is(ownerId))
                                .with(Sort.by(Sort.Direction.DESC, "createdAt")),
                        Document.class,
                        "shops")
                .stream()
                .map(this::project)
                .toList();
    }
}
