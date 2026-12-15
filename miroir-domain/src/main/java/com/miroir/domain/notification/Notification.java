package com.miroir.domain.notification;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;
import java.util.Objects;

public final class Notification {
    public record State(
            String id,
            String audience,
            String audienceId,
            String type,
            String title,
            String message,
            String orderId,
            String disputeId,
            Instant createdAt,
            Instant readAt) {}

    private final State state;
    private Instant readAt;

    public Notification(State state) {
        this.state = state;
        readAt = state.readAt();
    }

    public void read(String audience, String actor, Instant now) {
        require(
                Objects.equals(state.audience(), audience)
                        && (actor == null || Objects.equals(state.audienceId(), actor)),
                Kind.NOT_FOUND,
                "Notification was not found.");
        readAt = now;
    }

    public State state() {
        return state;
    }

    public Instant readAt() {
        return readAt;
    }
}
