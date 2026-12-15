package com.miroir.infrastructure.catalog;

import com.miroir.application.catalog.image.ProductImageWork;
import com.miroir.application.shared.ApiFailure;
import com.miroir.domain.catalog.model.ProductImageSuggestions;

import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Durable per-image jobs. All worker writes are fenced by lease token and image version. */
public class MongoProductImageWork implements ProductImageWork {
    public static final String COLLECTION = "product_image_jobs";
    private final MongoTemplate mongo;
    private final String pipeline;
    private final boolean enabled;

    public MongoProductImageWork(MongoTemplate mongo, String pipeline, boolean enabled) {
        this.mongo = mongo;
        this.pipeline = pipeline;
        this.enabled = enabled;
    }

    private Query product(String id) {
        return Query.query(Criteria.where("id").is(id));
    }

    private String text(Document doc, String key) {
        Object value = doc.get(key);
        return value == null ? "" : value.toString();
    }

    private Instant instant(Document doc, String key) {
        return doc.getDate(key) == null ? null : doc.getDate(key).toInstant();
    }

    public Optional<Source> source(String id) {
        Document doc = mongo.findOne(product(id), Document.class, "products");
        if (doc == null) return Optional.empty();
        Document marker = doc.get("imageAi", Document.class);
        return Optional.of(
                new Source(
                        id,
                        text(doc, "shopId"),
                        text(doc, "imageUrl"),
                        text(doc, "imagePublicId"),
                        marker == null ? "" : text(marker, "version"),
                        instant(doc, "updatedAt")));
    }

    private ProductImageSuggestions suggestions(Document doc) {
        Document value = doc.get("suggestions", Document.class);
        if (value == null) return null;
        return new ProductImageSuggestions(
                text(value, "category"),
                value.getList("colors", String.class, List.of()),
                text(value, "pattern"),
                text(value, "visualDescription"),
                value.getList("styleTags", String.class, List.of()),
                value.getList("occasionTags", String.class, List.of()),
                Boolean.TRUE.equals(value.getBoolean("requiresProductSelection")));
    }

    private State state(Document doc) {
        return new State(
                text(doc, "_id"),
                text(doc, "productId"),
                text(doc, "version"),
                text(doc, "imageUrl"),
                text(doc, "status"),
                text(doc, "analysisStatus"),
                text(doc, "embeddingStatus"),
                text(doc, "reviewStatus"),
                suggestions(doc),
                text(doc, "analysisError"),
                text(doc, "embeddingError"),
                instant(doc, "updatedAt"));
    }

    public Optional<State> current(String id) {
        return source(id)
                .flatMap(
                        source ->
                                Optional.ofNullable(
                                        mongo.findOne(
                                                Query.query(
                                                        Criteria.where("productId")
                                                                .is(id)
                                                                .and("version")
                                                                .is(source.version())),
                                                Document.class,
                                                COLLECTION)))
                .map(this::state);
    }

    public State enqueue(String id, boolean retry, Instant now) {
        Document p = mongo.findOne(product(id), Document.class, "products");
        if (p == null) return null;
        String url = text(p, "imageUrl"), publicId = text(p, "imagePublicId");
        Document marker = p.get("imageAi", Document.class);
        boolean same =
                marker != null
                        && url.equals(text(marker, "url"))
                        && publicId.equals(text(marker, "publicId"))
                        && pipeline.equals(text(marker, "pipeline"));
        if (same && (!enabled || url.isBlank() || current(id).isPresent())) {
            var existing = current(id);
            if (retry && existing.isPresent() && !"processing".equals(existing.get().status())) {
                var patch =
                        new Update()
                                .set("status", "queued")
                                .set("nextAttemptAt", Date.from(now))
                                .set("updatedAt", Date.from(now));
                boolean changed = false;
                if ("failed".equals(existing.get().analysisStatus())) {
                    patch.set("analysisStatus", "pending")
                            .set("analysisAttempts", 0)
                            .set("analysisError", "");
                    changed = true;
                }
                if ("failed".equals(existing.get().embeddingStatus())) {
                    patch.set("embeddingStatus", "pending")
                            .set("embeddingAttempts", 0)
                            .set("embeddingError", "");
                    changed = true;
                }
                if (changed)
                    mongo.updateFirst(
                            Query.query(Criteria.where("_id").is(existing.get().jobId())),
                            patch,
                            COLLECTION);
            }
            return current(id).orElse(null);
        }
        String version = UUID.randomUUID().toString();
        Criteria condition =
                Criteria.where("id")
                        .is(id)
                        .and("imageUrl")
                        .is(p.get("imageUrl"))
                        .and("imageAi.version")
                        .is(marker == null ? null : marker.get("version"));
        var patch =
                new Update()
                        .set(
                                "imageAi",
                                new Document("version", version)
                                        .append("url", url)
                                        .append("publicId", publicId)
                                        .append("pipeline", pipeline))
                        .unset("imageEmbedding")
                        .unset("imageEmbeddingVersion")
                        .unset("imageEmbeddingModel")
                        .unset("imageEmbeddingDimensions")
                        .unset("imageEmbeddingSourceHash")
                        .unset("imageEmbeddingUpdatedAt")
                        .set("imageEmbeddingUsable", false);
        if (mongo.updateFirst(Query.query(condition), patch, "products").getMatchedCount() != 1)
            throw new ApiFailure(409, "Product image changed; reload and try again.");
        if (!enabled || url.isBlank()) return null;
        Document job =
                new Document("_id", id + ":" + version)
                        .append("productId", id)
                        .append("shopId", p.get("shopId"))
                        .append("version", version)
                        .append("imageUrl", url)
                        .append("pipeline", pipeline)
                        .append("status", "queued")
                        .append("analysisStatus", "pending")
                        .append("embeddingStatus", "pending")
                        .append("reviewStatus", "pending")
                        .append("createdAt", Date.from(now))
                        .append("updatedAt", Date.from(now))
                        .append("nextAttemptAt", Date.from(now));
        mongo.insert(job, COLLECTION);
        return state(job);
    }

    public Optional<Lease> claim(Instant now) {
        Criteria due =
                new Criteria()
                        .orOperator(
                                new Criteria()
                                        .andOperator(
                                                Criteria.where("status").is("queued"),
                                                Criteria.where("nextAttemptAt")
                                                        .lte(Date.from(now))),
                                new Criteria()
                                        .andOperator(
                                                Criteria.where("status").is("processing"),
                                                Criteria.where("leaseUntil").lt(Date.from(now))));
        String token = UUID.randomUUID().toString();
        var job =
                mongo.findAndModify(
                        Query.query(due).with(Sort.by("nextAttemptAt")),
                        new Update()
                                .set("status", "processing")
                                .set("token", token)
                                .set("leaseUntil", Date.from(now.plusSeconds(600))),
                        FindAndModifyOptions.options().returnNew(true),
                        Document.class,
                        COLLECTION);
        return Optional.ofNullable(job).map(doc -> new Lease(state(doc), token));
    }

    private Query lease(Lease lease, Instant now) {
        return Query.query(
                Criteria.where("_id")
                        .is(lease.state().jobId())
                        .and("token")
                        .is(lease.token())
                        .and("status")
                        .is("processing")
                        .and("leaseUntil")
                        .gt(Date.from(now)));
    }

    private boolean currentImage(Lease lease) {
        return mongo.exists(
                Query.query(
                        Criteria.where("id")
                                .is(lease.state().productId())
                                .and("imageAi.version")
                                .is(lease.state().imageVersion())
                                .and("imageUrl")
                                .is(lease.state().imageUrl())),
                "products");
    }

    public boolean renew(Lease lease, Instant now) {
        if (!currentImage(lease)) {
            mongo.updateFirst(
                    lease(lease, now), new Update().set("status", "obsolete"), COLLECTION);
            return false;
        }
        return mongo.updateFirst(
                                lease(lease, now),
                                new Update().set("leaseUntil", Date.from(now.plusSeconds(600))),
                                COLLECTION)
                        .getMatchedCount()
                == 1;
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void analysisReady(
            Lease lease, ProductImageSuggestions value, String hash, Instant now) {
        if (!renew(lease, now)) return;
        Document doc = new Document();
        mongo.getConverter().write(value, doc);
        mongo.updateFirst(
                lease(lease, now),
                new Update()
                        .set("suggestions", doc)
                        .set("analysisStatus", "ready")
                        .set("analysisError", "")
                        .set("contentHash", hash)
                        .set("updatedAt", Date.from(now)),
                COLLECTION);
        mongo.updateFirst(
                Query.query(
                        Criteria.where("id")
                                .is(lease.state().productId())
                                .and("imageAi.version")
                                .is(lease.state().imageVersion())
                                .and("imageEmbeddingVersion")
                                .is(lease.state().imageVersion())),
                new Update().set("imageEmbeddingUsable", !value.requiresProductSelection()),
                "products");
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void embeddingReady(Lease lease, Embedding value, String hash, Instant now) {
        if (!renew(lease, now)) return;
        State latest = current(lease.state().productId()).orElseThrow();
        boolean usable =
                latest.suggestions() != null && !latest.suggestions().requiresProductSelection();
        mongo.updateFirst(
                Query.query(
                        Criteria.where("id")
                                .is(lease.state().productId())
                                .and("imageAi.version")
                                .is(lease.state().imageVersion())),
                new Update()
                        .set("imageEmbedding", value.values())
                        .set("imageEmbeddingVersion", lease.state().imageVersion())
                        .set("imageEmbeddingModel", value.model())
                        .set("imageEmbeddingDimensions", value.dimensions())
                        .set("imageEmbeddingSourceHash", hash)
                        .set("imageEmbeddingUpdatedAt", Date.from(now))
                        .set("imageEmbeddingUsable", usable),
                "products");
        mongo.updateFirst(
                lease(lease, now),
                new Update()
                        .set("embeddingStatus", "ready")
                        .set("embeddingError", "")
                        .set("updatedAt", Date.from(now)),
                COLLECTION);
    }

    public void branchFailed(Lease lease, String branch, boolean retryable, Instant now) {
        if (!List.of("analysis", "embedding").contains(branch) || !renew(lease, now)) return;
        Document job = mongo.findOne(lease(lease, now), Document.class, COLLECTION);
        if (job == null || "ready".equals(job.getString(branch + "Status"))) return;
        int attempts = job.getInteger(branch + "Attempts", 0) + 1;
        mongo.updateFirst(
                lease(lease, now),
                new Update()
                        .set(branch + "Attempts", attempts)
                        .set(branch + "Status", retryable && attempts < 3 ? "pending" : "failed")
                        .set(
                                branch + "Error",
                                retryable
                                        ? "AI tạm thời không khả dụng; hãy thử lại sau."
                                        : "Không xử lý được ảnh. Hãy kiểm tra hoặc đổi ảnh.")
                        .set(
                                "nextAttemptAt",
                                Date.from(now.plusSeconds(30L << Math.min(3, attempts - 1))))
                        .set("updatedAt", Date.from(now)),
                COLLECTION);
    }

    public void finish(Lease lease, Instant now) {
        if (!renew(lease, now)) return;
        Document job = mongo.findOne(lease(lease, now), Document.class, COLLECTION);
        if (job == null) return;
        boolean pending =
                "pending".equals(job.getString("analysisStatus"))
                        || "pending".equals(job.getString("embeddingStatus"));
        mongo.updateFirst(
                lease(lease, now),
                new Update()
                        .set("status", pending ? "queued" : "completed")
                        .set("updatedAt", Date.from(now))
                        .unset("token")
                        .unset("leaseUntil"),
                COLLECTION);
    }

    public boolean review(String id, String version, String decision, Instant now) {
        if (!List.of("applied", "dismissed").contains(decision)) return false;
        return mongo.updateFirst(
                                Query.query(
                                        Criteria.where("productId")
                                                .is(id)
                                                .and("version")
                                                .is(version)
                                                .and("analysisStatus")
                                                .is("ready")
                                                .and("reviewStatus")
                                                .is("pending")),
                                new Update()
                                        .set("reviewStatus", decision)
                                        .set("updatedAt", Date.from(now)),
                                COLLECTION)
                        .getMatchedCount()
                == 1;
    }
}
