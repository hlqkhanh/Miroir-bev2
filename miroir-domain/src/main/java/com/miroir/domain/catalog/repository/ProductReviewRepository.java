package com.miroir.domain.catalog.repository;

import com.miroir.domain.catalog.model.*;
import java.util.List;

public interface ProductReviewRepository {
    void append(ProductReview review);

    void serializeProduct(String productId, java.time.Instant now);

    List<ReviewSummary.Signal> signals(String productId);

    void saveSummary(ReviewSummary summary);
}
