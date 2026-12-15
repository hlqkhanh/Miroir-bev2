package com.miroir.infrastructure.mongo.catalog;

import static com.miroir.domain.shared.Values.*;
import static com.miroir.domain.shared.DomainViolation.*;
import com.miroir.application.shared.Store;
import com.miroir.application.catalog.CatalogJobDetailsPort;
import com.miroir.domain.catalog.model.CatalogJob;
import com.miroir.domain.catalog.repository.CatalogJobRepository;
import java.time.Instant;
import java.util.*;

public final class MongoCatalogJobRepository
        implements CatalogJobRepository, CatalogJobDetailsPort {
    private final Store store;

    public MongoCatalogJobRepository(Store store) {
        this.store = store;
    }

    private String collection(CatalogJob.Kind kind) {
        return kind == CatalogJob.Kind.AI_UPDATE ? "ai_update_jobs" : "product_import_jobs";
    }

    private String total(CatalogJob.Kind kind) {
        return kind == CatalogJob.Kind.AI_UPDATE ? "totalCount" : "totalRows";
    }

    private String success(CatalogJob.Kind kind) {
        return kind == CatalogJob.Kind.AI_UPDATE ? "processedCount" : "successCount";
    }

    private Instant instant(Object d) {
        return d instanceof Date date ? date.toInstant() : null;
    }

    public Optional<CatalogJob> find(CatalogJob.Kind kind, String id) {
        var d = store.one(collection(kind), m("id", id));
        return d == null
                ? Optional.empty()
                : Optional.of(
                        new CatalogJob(
                                new CatalogJob.State(
                                        id,
                                        kind,
                                        text(d, "ownerId"),
                                        d.get("shopId") == null ? null : text(d, "shopId"),
                                        text(d, "status"),
                                        number(d.get(total(kind))),
                                        number(d.get(success(kind))),
                                        number(d.get("failedCount")),
                                        instant(d.get("createdAt")),
                                        instant(d.get("updatedAt")),
                                        instant(d.get("completedAt")))));
    }

    public void save(CatalogJob r) {
        var s = r.original();
        var patch = m();
        if (r.updatedAt() != null) patch.put("updatedAt", Date.from(r.updatedAt()));
        for (var field : r.changes())
            switch (field) {
                case STATUS -> patch.put("status", r.status());
                case TOTAL -> patch.put(total(s.kind()), r.total());
                case SUCCEEDED -> patch.put(success(s.kind()), r.succeeded());
                case FAILED -> patch.put("failedCount", r.failed());
                case SHOP -> patch.put("shopId", r.shopId());
                case COMPLETED ->
                        patch.put(
                                "completedAt",
                                r.completedAt() == null ? null : Date.from(r.completedAt()));
            }
        var filter = m("id", s.id(), "status", s.status());
        long n = store.update(collection(s.kind()), filter, m("$set", patch), false, false);
        require(
                n > 0 || store.one(collection(s.kind()), filter) != null,
                Kind.CONFLICT,
                "Catalog job changed; reload and try again.");
    }

    public void insert(CatalogJob root, Map<String, Object> details) {
        var row = copy(details);
        var s = root.original();
        row.putAll(
                m(
                        "id",
                        s.id(),
                        "ownerId",
                        s.ownerId(),
                        "shopId",
                        s.shopId(),
                        "status",
                        s.status(),
                        total(s.kind()),
                        s.total(),
                        success(s.kind()),
                        s.succeeded(),
                        "failedCount",
                        s.failed()));
        store.insert(collection(s.kind()), row);
        if (row.containsKey("_id")) details.put("_id", row.get("_id"));
    }

    public void metadata(CatalogJob.Kind kind, String id, Map<String, Object> fields) {
        var patch = copy(fields);
        for (String key :
                List.of(
                        "_id",
                        "id",
                        "ownerId",
                        "shopId",
                        "status",
                        "createdAt",
                        "updatedAt",
                        "completedAt",
                        total(kind),
                        success(kind),
                        "failedCount")) patch.remove(key);
        if (!patch.isEmpty())
            store.update(collection(kind), m("id", id), m("$set", patch), false, false);
    }
}
