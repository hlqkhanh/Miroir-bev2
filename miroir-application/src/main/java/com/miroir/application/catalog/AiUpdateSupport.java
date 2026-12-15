package com.miroir.application.catalog;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.application.styling.*;
import com.miroir.domain.catalog.EmbeddingText;

import java.util.*;

public final class AiUpdateSupport {
    private final ReadStore store;
    private final CatalogJobCommands jobs;
    private final ProductEmbeddingPort embeddings;
    private final AiGateway ai;
    private final TaskExecutorPort tasks;
    private final AiUpdateWorkPort workQueue;
    private final boolean externalWorker;

    public AiUpdateSupport(
            ReadStore s,
            AiGateway a,
            TaskExecutorPort t,
            ProductEmbeddingPort embeddings,
            CatalogJobCommands jobs) {
        this(s, a, t, embeddings, jobs, null, false);
    }

    public AiUpdateSupport(ReadStore s, AiGateway a, TaskExecutorPort t,
            ProductEmbeddingPort embeddings, CatalogJobCommands jobs,
            AiUpdateWorkPort workQueue, boolean externalWorker) {
        this.workQueue = workQueue;
        this.externalWorker = externalWorker;
        this.jobs = jobs;
        store = s;
        this.embeddings = embeddings;
        ai = a;
        tasks = t;
    }

    public Map<String, Object> create(
            String ownerId, com.miroir.application.catalog.command.AiUpdateCommand command) {
        var shop = store.one("shops", m("ownerId", ownerId));
        require(shop != null, 404, "Shop not found.");
        var active =
                store.one(
                        "ai_update_jobs",
                        m(
                                "shopId",
                                shop.get("id"),
                                "status",
                                m("$in", List.of("pending", "processing"))));
        if (active != null) return active;
        var f = m("shopId", shop.get("id"));
        if (!listOrEmpty(command.productIds()).isEmpty())
            f.put("id", m("$in", listOrEmpty(command.productIds())));
        else
            f.put(
                    "$or",
                    List.of(
                            m("embeddingStale", true),
                            m("embeddingTextHash", m("$in", Arrays.asList(null, ""))),
                            m("embedding", m("$in", Arrays.asList(null, List.of()))),
                            m("embedding", m("$exists", false))));
        var products = store.find("products", f, m(), 0, 0);
        Date now = now();
        String id = id();
        var job =
                m(
                        "id",
                        id,
                        "ownerId",
                        ownerId,
                        "shopId",
                        shop.get("id"),
                        "status",
                        products.isEmpty() ? "completed" : "pending",
                        "totalCount",
                        products.size(),
                        "processedCount",
                        0,
                        "failedCount",
                        0,
                        "errors",
                        List.of(),
                        "createdAt",
                        now,
                        "updatedAt",
                        now,
                        "completedAt",
                        products.isEmpty() ? now : null);
        if (externalWorker && !products.isEmpty()) {
            job.put("executionMode", "worker");
            job.put("productIds", products.stream().map(p -> text(p, "id")).toList());
        }
        jobs.create(com.miroir.domain.catalog.model.CatalogJob.Kind.AI_UPDATE, job);
        if (!externalWorker && !products.isEmpty()) tasks.submit(() -> run(id, products));
        return presentation(job);
    }

    public Map<String, Object> get(String ownerId, String jobId) {
        var job = store.one("ai_update_jobs", m("id", jobId, "ownerId", ownerId));
        require(job != null, 404, "AI update job not found.");
        return presentation(job);
    }

    private Map<String, Object> presentation(Map<String, Object> job) {
        var result = copy(job);
        for (String field : List.of("executionMode", "productIds", "workerToken", "workerLeaseUntil"))
            result.remove(field);
        return result;
    }

    private void patch(String id, Map<String, Object> fields) {
        fields.put("updatedAt", now());
        jobs.update(com.miroir.domain.catalog.model.CatalogJob.Kind.AI_UPDATE, id, fields);
    }

    public void runPending() {
        if (!externalWorker) return;
        workQueue.claim(java.time.Instant.now()).ifPresent(work -> {
            var products = work.productIds().stream().map(id -> store.one("products", m("id", id)))
                    .filter(Objects::nonNull).toList();
            run(work.jobId(), products, work);
        });
    }

    public void run(String jobId, List<Map<String, Object>> products) {
        run(jobId, products, null);
    }

    private void run(String jobId, List<Map<String, Object>> products, AiUpdateWorkPort.Work work) {
        patch(jobId, m("status", "processing"));
        int processed = 0, failed = 0;
        List<Map<String, Object>> errors = new ArrayList<>();
        for (var p : products)
            try {
                if (work != null && !workQueue.renew(work, java.time.Instant.now())) return;
                String text = EmbeddingText.product(p);
                if (!text.isBlank()) {
                    var embedding = ai.embed(text);
                    if (work != null && !workQueue.renew(work, java.time.Instant.now())) return;
                    embeddings.applyEmbedding(
                            text(p, "id"),
                            m(
                                    "embedding",
                                    embedding,
                                    "embeddingTextHash",
                                    EmbeddingText.hash(text),
                                    "embeddingStale",
                                    false,
                                    "embeddingUpdatedAt",
                                    now()));
                }
                patch(jobId, m("processedCount", ++processed));
            } catch (RuntimeException e) {
                failed++;
                boolean limited =
                        e instanceof AiFailure a && "GEMINI_RATE_LIMITED".equals(a.code());
                errors.add(
                        m(
                                "productId",
                                p.get("id"),
                                "name",
                                p.get("name"),
                                "message",
                                limited
                                        ? "Gemini đang giới hạn lưu lượng. Các sản phẩm chưa xử lý vẫn được giữ ở trạng"
                                                + " thái cần cập nhật AI; vui lòng thử lại sau."
                                        : e.getMessage() == null
                                                ? "Failed to generate embedding"
                                                : e.getMessage()));
                if (limited) failed = products.size() - processed;
                patch(jobId, m("failedCount", failed, "errors", errors));
                if (limited) break;
            }
        patch(
                jobId,
                m(
                        "status",
                        failed == products.size() ? "failed" : "completed",
                        "completedAt",
                        now()));
    }
}
