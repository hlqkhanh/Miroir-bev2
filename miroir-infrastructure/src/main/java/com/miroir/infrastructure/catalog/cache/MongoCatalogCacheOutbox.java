package com.miroir.infrastructure.catalog.cache;

import com.miroir.application.catalog.CatalogCacheOutboxPort;

import io.micrometer.core.instrument.MeterRegistry;

import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * MongoDB-backed catalog invalidation outbox participating in the caller's Mongo transaction.
 * Worker claim/complete/fail operations are non-transactional and fenced by workerToken + lease.
 */
public final class MongoCatalogCacheOutbox implements CatalogCacheOutboxPort {
    public static final String COLLECTION = "catalog_cache_outbox";
    private static final int MAX_ERROR_LENGTH = 500;

    private final MongoTemplate mongo;
    private final MeterRegistry metrics;

    public MongoCatalogCacheOutbox(MongoTemplate mongo) {
        this(mongo, null);
    }

    public MongoCatalogCacheOutbox(MongoTemplate mongo, MeterRegistry metrics) {
        this.mongo = mongo;
        this.metrics = metrics;
    }

    @Override
    public void recordInvalidation(String source, String entityId, Instant now) {
        Instant at = now == null ? Instant.now() : now;
        Date stamp = Date.from(at);
        var document =
                new Document("id", UUID.randomUUID().toString())
                        .append("source", source == null ? "catalog" : source)
                        .append("entityId", entityId == null ? "" : entityId)
                        .append("status", "pending")
                        .append("attempts", 0)
                        .append("nextAttemptAt", stamp)
                        .append("workerToken", null)
                        .append("workerLeaseUntil", null)
                        .append("lastError", null)
                        .append("completedAt", null)
                        .append("createdAt", stamp);
        mongo.insert(document, COLLECTION);
        count("recorded", 1);
    }

    @Override
    public Optional<Batch> claimBatch(Instant now, int limit, Duration lease) {
        Date current = Date.from(now);
        var due = dueCriteria(current);
        var candidateQuery =
                Query.query(due)
                        .with(Sort.by(Sort.Direction.ASC, "createdAt"))
                        .limit(limit);
        candidateQuery.fields().include("id");
        List<Document> candidates = mongo.find(candidateQuery, Document.class, COLLECTION);
        if (candidates.isEmpty()) return Optional.empty();
        List<String> candidateIds = new ArrayList<>(candidates.size());
        for (Document doc : candidates) {
            String id = doc.getString("id");
            if (id != null && !id.isBlank()) candidateIds.add(id);
        }
        if (candidateIds.isEmpty()) return Optional.empty();

        String token = UUID.randomUUID().toString();
        Date leaseUntil = Date.from(now.plus(lease));
        var claimQuery =
                Query.query(new Criteria().andOperator(Criteria.where("id").in(candidateIds), due));
        var claimUpdate =
                new Update()
                        .set("status", "processing")
                        .set("workerToken", token)
                        .set("workerLeaseUntil", leaseUntil);
        long claimed = mongo.updateMulti(claimQuery, claimUpdate, COLLECTION).getModifiedCount();
        if (claimed == 0) return Optional.empty();

        var ownedQuery =
                Query.query(
                        Criteria.where("workerToken").is(token).and("status").is("processing"));
        ownedQuery.fields().include("id").include("attempts");
        List<Document> owned = mongo.find(ownedQuery, Document.class, COLLECTION);
        if (owned.isEmpty()) return Optional.empty();
        List<String> ownedIds = new ArrayList<>(owned.size());
        int maxAttempts = 0;
        for (Document doc : owned) {
            String id = doc.getString("id");
            if (id != null) ownedIds.add(id);
            Number attempts = doc.get("attempts", Number.class);
            if (attempts != null) maxAttempts = Math.max(maxAttempts, attempts.intValue());
        }
        if (ownedIds.isEmpty()) return Optional.empty();
        count("claimed", ownedIds.size());
        return Optional.of(new Batch(token, List.copyOf(ownedIds), maxAttempts));
    }

    @Override
    public boolean completeBatch(Batch batch, Instant now) {
        if (batch == null || batch.eventIds().isEmpty()) return false;
        Date finished = Date.from(now);
        var query =
                Query.query(
                        Criteria.where("id")
                                .in(batch.eventIds())
                                .and("workerToken")
                                .is(batch.token())
                                .and("status")
                                .is("processing")
                                .and("workerLeaseUntil")
                                .gt(finished));
        var update =
                new Update()
                        .set("status", "completed")
                        .set("completedAt", finished)
                        .set("workerToken", null)
                        .set("workerLeaseUntil", null)
                        .set("lastError", null);
        long modified = mongo.updateMulti(query, update, COLLECTION).getModifiedCount();
        if (modified > 0) {
            count("completed", modified);
            return true;
        }
        count("fence_lost", batch.eventIds().size());
        return false;
    }

    @Override
    public void failBatch(Batch batch, String error, Instant nextAttemptAt) {
        if (batch == null || batch.eventIds().isEmpty()) return;
        var query =
                Query.query(
                        Criteria.where("id")
                                .in(batch.eventIds())
                                .and("workerToken")
                                .is(batch.token())
                                .and("status")
                                .is("processing"));
        String reason = error == null ? "Invalidation failed." : error.trim();
        if (reason.length() > MAX_ERROR_LENGTH) reason = reason.substring(0, MAX_ERROR_LENGTH);
        var update =
                new Update()
                        .set("status", "pending")
                        .set("nextAttemptAt", Date.from(nextAttemptAt))
                        .set("workerToken", null)
                        .set("workerLeaseUntil", null)
                        .set("lastError", reason)
                        .inc("attempts", 1);
        long modified = mongo.updateMulti(query, update, COLLECTION).getModifiedCount();
        if (modified > 0) count("failed", modified);
    }

    private static Criteria dueCriteria(Date now) {
        return new Criteria()
                .orOperator(
                        Criteria.where("status").is("pending").and("nextAttemptAt").lte(now),
                        Criteria.where("status")
                                .is("processing")
                                .and("workerLeaseUntil")
                                .lt(now));
    }

    private void count(String result, long amount) {
        if (metrics != null && amount > 0) {
            metrics.counter("miroir.catalog.cache.outbox.events", "result", result).increment(amount);
        }
    }
}
