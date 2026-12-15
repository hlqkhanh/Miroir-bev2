package com.miroir.domain.styling;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;
import java.util.List;

public record FitObservation(
        String id,
        String actorKey,
        String productId,
        String shopId,
        String variantId,
        String type,
        String dataStatus,
        String confidence,
        Instant createdAt) {
    public FitObservation {
        validateType(type);
    }

    public static void validateType(String type) {
        require(
                List.of("opened", "recommended", "applied", "add_to_cart", "checkout")
                        .contains(type),
                Kind.INVALID_INPUT,
                "Invalid fit event type.");
    }
}
