package com.miroir.domain.returns.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.*;
import java.util.*;

public final class Dispute {
    public record State(
            String id,
            String orderId,
            String userId,
            String shopId,
            String type,
            String status,
            Instant createdAt,
            Instant updatedAt) {}

    public record Attachment(String imageUrl, String publicId) {}

    public record Message(
            String id,
            String actorType,
            String actorId,
            String text,
            List<Attachment> attachments,
            Instant createdAt) {
        public Message {
            attachments = List.copyOf(attachments);
        }
    }

    public record Resolution(String text, String adminId, Instant createdAt) {}

    private final State original;
    private String status;
    private Instant updatedAt;
    private Resolution resolution;
    private final List<Message> messages = new ArrayList<>();

    public Dispute(State state) {
        original = state;
        status = state.status();
        updatedAt = state.updatedAt();
    }

    public static void requireRefundEligible(String paymentStatus, Instant pending, Instant now) {
        require(
                "refunded".equals(paymentStatus)
                        || "refund_pending".equals(paymentStatus)
                                && pending != null
                                && Duration.between(pending, now).toMillis() >= 72 * 3600000L,
                Kind.CONFLICT,
                "This order is not eligible for a refund dispute yet.");
    }

    public static Dispute open(State state, Message initial) {
        var root = new Dispute(state);
        root.messages.add(initial);
        return root;
    }

    public void requireParticipant(String role, String actor, String currentShop) {
        if ("customer".equals(role))
            require(original.userId().equals(actor), Kind.NOT_FOUND, "Dispute was not found.");
        else if ("shop".equals(role))
            require(
                    original.shopId().equals(currentShop),
                    Kind.NOT_FOUND,
                    "Dispute was not found.");
        else require("admin".equals(role), Kind.FORBIDDEN, "Admin access is required.");
    }

    public static void validateReply(String text, int attachmentCount) {
        require(
                !text.trim().isEmpty() || attachmentCount > 0,
                Kind.INVALID_INPUT,
                "A message or attachment is required.");
        require(
                attachmentCount <= 3,
                Kind.INVALID_INPUT,
                "A maximum of three attachments is allowed.");
    }

    public void reply(Message message) {
        validateReply(message.text(), message.attachments().size());
        require(
                !List.of("resolved", "closed").contains(status),
                Kind.CONFLICT,
                "Dispute is closed.");
        if ("shop".equals(message.actorType())) status = "shop_responded";
        updatedAt = message.createdAt();
        messages.add(message);
    }

    public static void validateStatus(String status) {
        require(
                List.of("under_review", "resolved", "closed").contains(status),
                Kind.INVALID_INPUT,
                "Invalid dispute status.");
    }

    public void update(String next, String admin, String resolution, Message message, Instant now) {
        validateStatus(next);
        status = next;
        updatedAt = now;
        if (resolution != null) this.resolution = new Resolution(resolution.trim(), admin, now);
        if (message != null) messages.add(message);
    }

    public State original() {
        return original;
    }

    public String id() {
        return original.id();
    }

    public String status() {
        return status;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public Resolution resolution() {
        return resolution;
    }

    public List<Message> messages() {
        return List.copyOf(messages);
    }
}
