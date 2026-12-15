package com.miroir.domain.catalog.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;
import java.util.List;

public record ProductReview(
        String id,
        String productId,
        String shopId,
        String userId,
        int rating,
        String comment,
        String fitFeedback,
        String context,
        Instant createdAt) {
    public ProductReview {
        validateRating(rating);
        comment = comment.trim();
        fitFeedback = fitFeedback.trim();
        context = context(context);
    }

    public static void validateRating(double rating) {
        require(
                Double.isFinite(rating) && rating == (int) rating && rating >= 1 && rating <= 5,
                Kind.INVALID_INPUT,
                "rating must be an integer from 1 to 5.");
    }

    public static String context(String context) {
        return List.of("tryon", "stylist", "product").contains(context) ? context : "product";
    }
}
