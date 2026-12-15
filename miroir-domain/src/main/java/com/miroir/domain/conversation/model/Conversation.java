package com.miroir.domain.conversation.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;
import java.util.Objects;

public final class Conversation {
    public record State(
            String id, String userId, String shopId, long userUnread, long shopUnread) {}

    private final State original;
    private ChatMessage message;
    private ChatParticipant reader;
    private Instant changedAt;

    public Conversation(State state) {
        original = state;
    }

    public void requireParticipant(ChatParticipant actor) {
        require(
                "user".equals(actor.type())
                        ? Objects.equals(original.userId(), actor.id())
                        : "shop".equals(actor.type())
                                && Objects.equals(original.shopId(), actor.shopId()),
                Kind.NOT_FOUND,
                "Conversation was not found.");
    }

    public void append(ChatMessage message) {
        requireParticipant(message.sender());
        require(
                original.id().equals(message.conversationId()),
                Kind.CONFLICT,
                "Conversation was not found.");
        this.message = message;
        changedAt = message.createdAt();
    }

    public void markRead(ChatParticipant actor, Instant now) {
        requireParticipant(actor);
        reader = actor;
        changedAt = now;
    }

    public State original() {
        return original;
    }

    public String id() {
        return original.id();
    }

    public ChatMessage message() {
        return message;
    }

    public ChatParticipant reader() {
        return reader;
    }

    public Instant changedAt() {
        return changedAt;
    }
}
