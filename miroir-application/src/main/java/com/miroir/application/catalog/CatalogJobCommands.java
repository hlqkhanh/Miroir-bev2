package com.miroir.application.catalog;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.domain.catalog.model.CatalogJob;
import com.miroir.domain.catalog.repository.CatalogJobRepository;

import java.time.Instant;
import java.util.*;

public class CatalogJobCommands {

    private final CatalogJobRepository jobs;

    private final CatalogJobDetailsPort details;

    public CatalogJobCommands(CatalogJobRepository jobs, CatalogJobDetailsPort details) {
        this.jobs = jobs;
        this.details = details;
    }

    private Instant instant(Object date) {
        return date instanceof Date d ? d.toInstant() : null;
    }

    public void create(CatalogJob.Kind kind, Map<String, Object> d) {
        var root =
                new CatalogJob(
                        new CatalogJob.State(
                                text(d, "id"),
                                kind,
                                text(d, "ownerId"),
                                d.get("shopId") == null ? null : text(d, "shopId"),
                                text(d, "status"),
                                number(
                                        d.get(
                                                kind == CatalogJob.Kind.AI_UPDATE
                                                        ? "totalCount"
                                                        : "totalRows")),
                                number(
                                        d.get(
                                                kind == CatalogJob.Kind.AI_UPDATE
                                                        ? "processedCount"
                                                        : "successCount")),
                                number(d.get("failedCount")),
                                instant(d.get("createdAt")),
                                instant(d.get("updatedAt")),
                                instant(d.get("completedAt"))));
        details.insert(root, d);
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void update(CatalogJob.Kind kind, String id, Map<String, Object> fields) {
        DomainFailures.translate(
                () -> {
                    var root =
                            jobs.find(kind, id)
                                    .orElseThrow(
                                            () ->
                                                    new ApiFailure(
                                                            404, "Catalog job was not found."));
                    String total = kind == CatalogJob.Kind.AI_UPDATE ? "totalCount" : "totalRows",
                            success =
                                    kind == CatalogJob.Kind.AI_UPDATE
                                            ? "processedCount"
                                            : "successCount";
                    root.progress(
                            fields.containsKey("status") ? text(fields, "status") : null,
                            fields.containsKey(total) ? number(fields.get(total)) : null,
                            fields.containsKey(success) ? number(fields.get(success)) : null,
                            fields.containsKey("failedCount")
                                    ? number(fields.get("failedCount"))
                                    : null,
                            fields.containsKey("shopId"),
                            fields.get("shopId") == null ? null : text(fields, "shopId"),
                            fields.containsKey("completedAt"),
                            instant(fields.get("completedAt")),
                            fields.get("updatedAt") instanceof Date d
                                    ? d.toInstant()
                                    : root.original().updatedAt());
                    jobs.save(root);
                    details.metadata(kind, id, fields);
                    return null;
                });
    }
}
