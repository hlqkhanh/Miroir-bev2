package com.miroir.domain.styling;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;
import java.util.*;

public record FashionPreferenceFeedback(
        String userId,
        String eventType,
        List<String> productIds,
        List<String> styles,
        List<String> colors,
        List<String> categories,
        String fit,
        Instant at) {
    public FashionPreferenceFeedback {
        require(!eventType.isBlank(), Kind.INVALID_INPUT, "eventType is required.");
        productIds = List.copyOf(productIds);
        styles = List.copyOf(styles);
        colors = List.copyOf(colors);
        categories = List.copyOf(categories);
    }

    public boolean positive() {
        return List.of("liked", "purchased", "tried_on").contains(eventType);
    }

    public boolean negative() {
        return List.of("disliked", "returned").contains(eventType);
    }
}
