package com.miroir.domain.catalog.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;
import java.util.*;

public final class CatalogJob {
    public enum Kind {
        AI_UPDATE,
        PRODUCT_IMPORT
    }

    public record State(
            String id,
            Kind kind,
            String ownerId,
            String shopId,
            String status,
            long total,
            long succeeded,
            long failed,
            Instant createdAt,
            Instant updatedAt,
            Instant completedAt) {}

    public enum Field {
        STATUS,
        TOTAL,
        SUCCEEDED,
        FAILED,
        SHOP,
        COMPLETED
    }

    private final State original;
    private String status, shopId;
    private long total, succeeded, failed;
    private Instant updatedAt, completedAt;
    private final Set<Field> changes = EnumSet.noneOf(Field.class);

    public CatalogJob(State state) {
        original = state;
        status = state.status();
        shopId = state.shopId();
        total = state.total();
        succeeded = state.succeeded();
        failed = state.failed();
        updatedAt = state.updatedAt();
        completedAt = state.completedAt();
    }

    public void progress(
            String next,
            Long total,
            Long succeeded,
            Long failed,
            boolean shopProvided,
            String shop,
            boolean completionProvided,
            Instant completed,
            Instant now) {
        if (next != null) {
            require(
                    List.of("pending", "processing", "completed", "failed").contains(next),
                    com.miroir.domain.shared.DomainViolation.Kind.INVALID_INPUT,
                    "Invalid catalog job status.");
            require(
                    !List.of("completed", "failed").contains(status) || status.equals(next),
                    com.miroir.domain.shared.DomainViolation.Kind.CONFLICT,
                    "Catalog job is already complete.");
            status = next;
            changes.add(Field.STATUS);
        }
        if (total != null) {
            require(
                    total >= 0,
                    com.miroir.domain.shared.DomainViolation.Kind.INVALID_INPUT,
                    "Job counts cannot be negative.");
            this.total = total;
            changes.add(Field.TOTAL);
        }
        if (succeeded != null) {
            require(
                    succeeded >= 0,
                    com.miroir.domain.shared.DomainViolation.Kind.INVALID_INPUT,
                    "Job counts cannot be negative.");
            this.succeeded = succeeded;
            changes.add(Field.SUCCEEDED);
        }
        if (failed != null) {
            require(
                    failed >= 0,
                    com.miroir.domain.shared.DomainViolation.Kind.INVALID_INPUT,
                    "Job counts cannot be negative.");
            this.failed = failed;
            changes.add(Field.FAILED);
        }
        if (shopProvided) {
            shopId = shop;
            changes.add(Field.SHOP);
        }
        if (completionProvided) {
            completedAt = completed;
            changes.add(Field.COMPLETED);
        }
        updatedAt = now;
    }

    public State original() {
        return original;
    }

    public String status() {
        return status;
    }

    public String shopId() {
        return shopId;
    }

    public long total() {
        return total;
    }

    public long succeeded() {
        return succeeded;
    }

    public long failed() {
        return failed;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public Instant completedAt() {
        return completedAt;
    }

    public Set<Field> changes() {
        return Set.copyOf(changes);
    }
}
