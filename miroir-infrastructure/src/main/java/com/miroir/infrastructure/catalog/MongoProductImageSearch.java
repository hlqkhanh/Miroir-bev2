package com.miroir.infrastructure.catalog;

import com.miroir.application.catalog.image.ProductImageSearch;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.util.ArrayList;
import java.util.List;

public final class MongoProductImageSearch implements ProductImageSearch {
    private final MongoTemplate mongo;
    private final GeminiProductImageGateway gateway;
    private final String index;
    private final String fallbackIndex;
    private final boolean enabled;
    private volatile long nextIndexCheck;
    private volatile boolean queryable;
    private volatile String readyIndex;

    public MongoProductImageSearch(
            MongoTemplate mongo,
            GeminiProductImageGateway gateway,
            String index,
            String fallbackIndex,
            boolean enabled) {
        this.mongo = mongo;
        this.gateway = gateway;
        this.index = index;
        this.fallbackIndex = fallbackIndex;
        this.enabled = enabled;
    }

    public List<String> search(Request request) {
        if (!enabled || request.shopIds().isEmpty()) return List.of();
        try {
            if (!indexReady()) return List.of();
            if (!mongo.exists(
                    org.springframework.data.mongodb.core.query.Query.query(
                            org.springframework.data.mongodb.core.query.Criteria.where(
                                            "imageEmbeddingUsable")
                                    .is(true)
                                    .and("shopId")
                                    .in(request.shopIds())),
                    "products")) return List.of();
            var vector = gateway.query(request.text());
            Document filter =
                    new Document("shopId", new Document("$in", request.shopIds()))
                            .append("status", "published")
                            .append("imageEmbeddingUsable", true)
                            .append("imageEmbeddingModel", vector.model())
                            .append("imageEmbeddingDimensions", vector.dimensions());
            Document price = new Document();
            if (Double.isFinite(request.minimumPrice()) && request.minimumPrice() > 0)
                price.put("$gte", request.minimumPrice());
            if (Double.isFinite(request.maximumPrice()) && request.maximumPrice() > 0)
                price.put("$lte", request.maximumPrice());
            if (!price.isEmpty()) filter.put("price", price);
            if (request.gender() != null && !request.gender().isBlank())
                filter.put("gender", new Document("$in", List.of(request.gender(), "unisex")));
            var search =
                    new Document("index", readyIndex)
                            .append("path", "imageEmbedding")
                            .append("queryVector", vector.values())
                            .append("numCandidates", 600)
                            .append("limit", 120)
                            .append("filter", filter);
            var pipeline =
                    List.of(
                            new Document("$vectorSearch", search),
                            new Document("$project", new Document("id", 1).append("_id", 0)));
            var rows = mongo.getCollection("products").aggregate(pipeline).into(new ArrayList<>());
            return rows.stream()
                    .map(row -> row.getString("id"))
                    .filter(java.util.Objects::nonNull)
                    .toList();
        } catch (RuntimeException error) {
            // A missing/not-ready image index or provider outage must not break existing stylist
            // retrieval.
            org.slf4j.LoggerFactory.getLogger(getClass())
                    .debug("Image retrieval unavailable; preserving text/catalog retrieval");
            return List.of();
        }
    }

    private synchronized boolean indexReady() {
        long now = System.currentTimeMillis();
        if (now < nextIndexCheck) return queryable;
        nextIndexCheck = now + 30_000;
        try {
            queryable = false;
            for (String candidate : List.of(index, fallbackIndex)) {
                Document definition =
                        mongo.getCollection("products")
                                .aggregate(
                                        List.of(
                                                new Document(
                                                        "$listSearchIndexes",
                                                        new Document("name", candidate))))
                                .first();
                if (definition == null || !Boolean.TRUE.equals(definition.getBoolean("queryable")))
                    continue;
                Document latest = definition.get("latestDefinition", Document.class);
                if (latest != null
                        && latest.getList("fields", Document.class, List.of()).stream()
                                .anyMatch(
                                        field ->
                                                "imageEmbedding".equals(field.getString("path")))) {
                    readyIndex = candidate;
                    queryable = true;
                    break;
                }
            }
        } catch (RuntimeException error) {
            queryable = false;
        }
        return queryable;
    }
}
