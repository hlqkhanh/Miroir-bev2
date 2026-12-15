package com.miroir.domain.styling;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;
import java.util.*;

public record FitFeedback(
        String id,
        String actorKey,
        String orderId,
        String productId,
        String shopId,
        String variantId,
        String outcome,
        Instant createdAt) {
    public FitFeedback {
        validateOutcome(outcome);
    }

    public record OrderLine(
            String userId,
            String status,
            String shopId,
            String productId,
            String variantId,
            boolean found) {
        public void authorize(String user) {
            require(
                    Objects.equals(userId, user) && "delivered".equals(status),
                    Kind.NOT_FOUND,
                    "Delivered order was not found.");
            require(found, Kind.NOT_FOUND, "Order item was not found.");
        }
    }

    public static void validateOutcome(String outcome) {
        require(
                List.of("too_small", "true_to_size", "too_large").contains(outcome),
                Kind.INVALID_INPUT,
                "Invalid fit outcome.");
    }
}
