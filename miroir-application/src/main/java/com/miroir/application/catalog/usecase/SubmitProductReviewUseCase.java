package com.miroir.application.catalog.usecase;

import com.miroir.application.shared.*;
import com.miroir.application.styling.FeedbackDocumentsPort;
import com.miroir.domain.catalog.model.*;
import com.miroir.domain.catalog.repository.*;

import java.time.Instant;
import java.util.*;

public class SubmitProductReviewUseCase {

    private final ProductRepository products;

    private final ProductReviewRepository reviews;

    private final FeedbackDocumentsPort documents;

    public SubmitProductReviewUseCase(
            ProductRepository products,
            ProductReviewRepository reviews,
            FeedbackDocumentsPort documents) {
        this.products = products;
        this.reviews = reviews;
        this.documents = documents;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> execute(
            String user,
            String product,
            double rating,
            String comment,
            String fit,
            String context,
            Map<String, Object> eventMetadata) {
        return DomainFailures.translate(
                () -> {
                    ProductReview.validateRating(rating);
                    {
                        var p =
                                products.findById(product)
                                        .orElseThrow(
                                                () ->
                                                        new ApiFailure(
                                                                404, "Product was not found."));
                        var now = Instant.now();
                        reviews.serializeProduct(product, now);
                        var review =
                                new ProductReview(
                                        UUID.randomUUID().toString(),
                                        product,
                                        p.shopId(),
                                        user,
                                        (int) rating,
                                        comment.trim(),
                                        fit.trim(),
                                        ProductReview.context(context),
                                        now);
                        reviews.append(review);
                        var summary =
                                ReviewSummary.calculate(product, reviews.signals(product), now);
                        reviews.saveSummary(summary);
                        documents.reviewEvent(review, eventMetadata);
                        return documents.reviewResult(review, summary);
                    }
                });
    }
}
