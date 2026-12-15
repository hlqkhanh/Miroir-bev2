package com.miroir.domain.conversation.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;

public record ChatMessage(
        String id,
        String conversationId,
        ChatParticipant sender,
        String text,
        String clientMessageId,
        int imageCount,
        String contextType,
        String contextLabel,
        Instant createdAt) {
    public ChatMessage {
        validate(text, clientMessageId, imageCount, contextType != null && !contextType.isBlank());
    }

    public static void validate(String text, String clientId, int imageCount, boolean hasContext) {
        require(
                text.length() <= 2000,
                Kind.INVALID_INPUT,
                "Message text must not exceed 2000 characters.");
        require(
                !clientId.isBlank() && clientId.length() <= 100,
                Kind.INVALID_INPUT,
                "clientMessageId is required.");
        require(imageCount <= 3, Kind.INVALID_INPUT, "A message can contain at most 3 images.");
        require(
                !text.isBlank() || imageCount > 0 || hasContext,
                Kind.INVALID_INPUT,
                "Message text, image, or context is required.");
    }

    public String preview() {
        return !text.isEmpty()
                ? text.substring(0, Math.min(160, text.length()))
                : imageCount > 0
                        ? (imageCount > 1 ? imageCount + " images" : "Image")
                        : contextType != null
                                ? ("product".equals(contextType) ? "Product: " : "Order: ")
                                        + contextLabel
                                : "Message";
    }
}
