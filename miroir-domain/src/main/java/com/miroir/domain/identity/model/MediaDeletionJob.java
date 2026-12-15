package com.miroir.domain.identity.model;

import java.time.*;

public final class MediaDeletionJob {
    public record State(
            String id,
            MediaAsset asset,
            String status,
            long attempts,
            Instant nextAttemptAt,
            Instant leaseUntil,
            Instant createdAt) {}

    private final State original;
    private String status;
    private long attempts;
    private Instant nextAttemptAt, leaseUntil;
    private Boolean retained;
    private String error;
    private boolean completed;

    public MediaDeletionJob(State state) {
        original = state;
        status = state.status();
        attempts = state.attempts();
        nextAttemptAt = state.nextAttemptAt();
        leaseUntil = state.leaseUntil();
    }

    public static MediaDeletionJob pending(String id, MediaAsset asset, Instant now) {
        return new MediaDeletionJob(new State(id, asset, "pending", 0, now, null, now));
    }

    public boolean claim(Instant now) {
        boolean due =
                "pending".equals(status) && nextAttemptAt != null && !nextAttemptAt.isAfter(now)
                        || "processing".equals(status)
                                && leaseUntil != null
                                && !leaseUntil.isAfter(now);
        if (!due) return false;
        attempts = Math.addExact(attempts, 1);
        status = "processing";
        leaseUntil = now.plus(Duration.ofMinutes(5));
        return true;
    }

    private void requireProcessing() {
        if (!"processing".equals(status))
            throw new IllegalStateException("Media job must be claimed before completing it");
    }

    public void retain(Instant now) {
        requireProcessing();
        status = "pending";
        nextAttemptAt = now.plus(Duration.ofDays(1));
        retained = true;
    }

    public void retry(Instant now) {
        requireProcessing();
        status = "pending";
        nextAttemptAt = now.plus(Duration.ofHours(1));
        error = "Media cleanup unavailable; retry scheduled.";
    }

    public void complete() {
        requireProcessing();
        completed = true;
    }

    public State original() {
        return original;
    }

    public String id() {
        return original.id();
    }

    public MediaAsset asset() {
        return original.asset();
    }

    public String status() {
        return status;
    }

    public long attempts() {
        return attempts;
    }

    public Instant nextAttemptAt() {
        return nextAttemptAt;
    }

    public Instant leaseUntil() {
        return leaseUntil;
    }

    public Boolean retained() {
        return retained;
    }

    public String error() {
        return error;
    }

    public boolean completed() {
        return completed;
    }
}
