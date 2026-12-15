package com.miroir.infrastructure.mongo.identity;

import static com.miroir.domain.shared.Values.*;
import com.miroir.application.shared.Store;
import com.miroir.domain.identity.model.*;
import com.miroir.domain.identity.repository.MediaDeletionRepository;
import java.time.Instant;
import java.util.*;

public final class MongoMediaDeletionRepository implements MediaDeletionRepository {
    private final Store store;

    public MongoMediaDeletionRepository(Store store) {
        this.store = store;
    }

    private Instant instant(Object value) {
        return value instanceof Date d ? d.toInstant() : null;
    }

    public void enqueue(MediaDeletionJob job) {
        var s = job.original();
        store.insert(
                "account_media_deletions",
                m(
                        "id",
                        job.id(),
                        "publicId",
                        job.asset().publicId(),
                        "url",
                        job.asset().url(),
                        "status",
                        "pending",
                        "attempts",
                        0,
                        "nextAttemptAt",
                        Date.from(s.nextAttemptAt()),
                        "createdAt",
                        Date.from(s.createdAt())));
    }

    public List<MediaDeletionJob> due(Instant now, int limit) {
        return store
                .find(
                        "account_media_deletions",
                        m(
                                "$or",
                                List.of(
                                        m(
                                                "status",
                                                "pending",
                                                "nextAttemptAt",
                                                m("$lte", Date.from(now))),
                                        m(
                                                "status",
                                                "processing",
                                                "leaseUntil",
                                                m("$lte", Date.from(now))))),
                        m(),
                        0,
                        limit)
                .stream()
                .map(
                        j ->
                                new MediaDeletionJob(
                                        new MediaDeletionJob.State(
                                                text(j, "id"),
                                                new MediaAsset(text(j, "publicId"), text(j, "url")),
                                                text(j, "status"),
                                                number(j.get("attempts")),
                                                instant(j.get("nextAttemptAt")),
                                                instant(j.get("leaseUntil")),
                                                instant(j.get("createdAt")))))
                .toList();
    }

    public boolean claim(MediaDeletionJob job, Instant now) {
        var s = job.original();
        var filter =
                m(
                        "id",
                        job.id(),
                        "status",
                        s.status(),
                        "attempts",
                        s.attempts() == 0 ? m("$in", Arrays.asList(0, null)) : s.attempts());
        filter.put(
                "processing".equals(s.status()) ? "leaseUntil" : "nextAttemptAt",
                m("$lte", Date.from(now)));
        return store.update(
                        "account_media_deletions",
                        filter,
                        m(
                                "$set",
                                m(
                                        "status",
                                        "processing",
                                        "leaseUntil",
                                        Date.from(job.leaseUntil())),
                                "$inc",
                                m("attempts", 1)),
                        false,
                        false)
                > 0;
    }

    private Map<String, Object> lease(MediaDeletionJob job) {
        return m(
                "id",
                job.id(),
                "status",
                "processing",
                "attempts",
                job.attempts(),
                "leaseUntil",
                Date.from(job.leaseUntil()));
    }

    public boolean ownsLease(MediaDeletionJob job, Instant now) {
        return job.leaseUntil().isAfter(now)
                && store.one("account_media_deletions", lease(job)) != null;
    }

    public boolean saveOutcome(MediaDeletionJob job) {
        if (job.completed()) return store.delete("account_media_deletions", lease(job), false) > 0;
        var patch = m("status", job.status(), "nextAttemptAt", Date.from(job.nextAttemptAt()));
        if (job.retained() != null) patch.put("retainedReference", job.retained());
        if (job.error() != null) patch.put("lastError", job.error());
        return store.update("account_media_deletions", lease(job), m("$set", patch), false, false)
                > 0;
    }

    public boolean hasRetainedReference(MediaAsset asset) {
        String[][] fields = {
            {"products", "imagePublicId", "imageUrl"},
            {"users", "profile.modelImagePublicId", "profile.modelImageUrl"},
            {
                "shops",
                "paymentSettings.qrImagePublicId",
                "logoUrl",
                "coverUrl",
                "paymentSettings.qrImageUrl"
            },
            {"orders", "paymentSnapshot.qrImagePublicId", "items.imageUrl"},
            {"chat_messages", "images.publicId", "images.url", "context.imageUrl"},
            {"order_returns", "attachments.publicId"}
        };
        for (var source : fields) {
            var alternatives = new ArrayList<Map<String, Object>>();
            alternatives.add(m(source[1], asset.publicId()));
            if (!asset.url().isBlank())
                for (int i = 2; i < source.length; i++) alternatives.add(m(source[i], asset.url()));
            if (store.one(source[0], m("$or", alternatives)) != null) return true;
        }
        return false;
    }
}
