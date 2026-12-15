package com.miroir.infrastructure.mongo.styling;

import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.CatalogCacheOutboxPort;
import com.miroir.application.shared.Store;
import com.miroir.application.styling.FeedbackDocumentsPort;
import com.miroir.domain.catalog.model.*;
import com.miroir.domain.catalog.repository.ProductReviewRepository;
import com.miroir.domain.styling.*;

import java.util.*;

public final class MongoFeedbackRepository
        implements ProductReviewRepository,
                FashionMemoryRepository,
                FitFeedbackRepository,
                FeedbackDocumentsPort {
    private final Store store;
    private final CatalogCacheOutboxPort outbox;

    public MongoFeedbackRepository(Store store) {
        this(store, CatalogCacheOutboxPort.disabled());
    }

    public MongoFeedbackRepository(Store store, CatalogCacheOutboxPort outbox) {
        this.store = store;
        this.outbox = outbox == null ? CatalogCacheOutboxPort.disabled() : outbox;
    }

    private Map<String, Object> review(ProductReview r) {
        return m(
                "id",
                r.id(),
                "productId",
                r.productId(),
                "shopId",
                r.shopId(),
                "userId",
                r.userId(),
                "rating",
                r.rating(),
                "comment",
                r.comment(),
                "fitFeedback",
                r.fitFeedback(),
                "context",
                r.context(),
                "createdAt",
                Date.from(r.createdAt()),
                "updatedAt",
                Date.from(r.createdAt()));
    }

    public void serializeProduct(String product, java.time.Instant now) {
        var row = store.one("products", m("id", product));
        long previous =
                row != null && row.get("updatedAt") instanceof Date d
                        ? d.getTime()
                        : Long.MIN_VALUE;
        var at =
                new Date(
                        Math.max(
                                now.toEpochMilli(),
                                previous == Long.MIN_VALUE ? now.toEpochMilli() : previous + 1));
        store.update("products", m("id", product), m("$set", m("updatedAt", at)), false, false);
    }

    public void append(ProductReview r) {
        store.insert("product_feedback_reviews", review(r));
    }

    public List<ReviewSummary.Signal> signals(String id) {
        return store.find("product_feedback_reviews", m("productId", id), m(), 0, 0).stream()
                .map(
                        r ->
                                new ReviewSummary.Signal(
                                        numberValue(r.get("rating")),
                                        text(r, "comment"),
                                        text(r, "fitFeedback")))
                .toList();
    }

    private Map<String, Object> summary(ReviewSummary s) {
        return m(
                "productId",
                s.productId(),
                "ratingCount",
                s.count(),
                "averageRating",
                s.average(),
                "summary",
                s.text(),
                "fitSignals",
                m("trueToSize", s.trueToSize(), "comfortScore", s.average()),
                "commonFeedback",
                s.commonFeedback(),
                "updatedAt",
                Date.from(s.updatedAt()));
    }

    public void saveSummary(ReviewSummary s) {
        store.update(
                "product_review_summaries",
                m("productId", s.productId()),
                m("$set", summary(s), "$setOnInsert", m("createdAt", Date.from(s.updatedAt()))),
                false,
                true);
        outbox.recordInvalidation("product_reviews", s.productId(), s.updatedAt());
    }

    public Map<String, Object> reviewResult(ProductReview r, ReviewSummary s) {
        return m(
                "review",
                pick(
                        review(r),
                        "id",
                        "productId",
                        "rating",
                        "comment",
                        "fitFeedback",
                        "context",
                        "createdAt"),
                "summary",
                summary(s));
    }

    public void reviewEvent(ProductReview r, Map<String, Object> metadata) {
        var fields = copy(metadata);
        fields.putAll(
                m(
                        "rating",
                        r.rating(),
                        "comment",
                        r.comment(),
                        "fitFeedback",
                        r.fitFeedback(),
                        "context",
                        r.context()));
        store.insert(
                "shop_events",
                m(
                        "id",
                        id(),
                        "eventType",
                        "product_feedback",
                        "shopId",
                        r.shopId(),
                        "productId",
                        r.productId(),
                        "userId",
                        r.userId(),
                        "metadata",
                        fields,
                        "createdAt",
                        Date.from(r.createdAt())));
    }

    public void fashionEvent(
            FashionPreferenceFeedback f,
            com.miroir.application.styling.model.FashionFeedbackMetadata metadata) {
        var row = m();
        if (metadata.outfitId().specified()) row.put("outfitId", metadata.outfitId().value());
        if (metadata.reason().specified()) row.put("reason", metadata.reason().value());
        row.putAll(
                m(
                        "userId",
                        f.userId(),
                        "productIds",
                        f.productIds(),
                        "eventType",
                        f.eventType(),
                        "createdAt",
                        Date.from(f.at())));
        store.insert("fashion_feedback_events", row);
    }

    public Map<String, Object> memory(String user) {
        return store.one("user_fashion_memory", m("userId", user));
    }

    public void apply(FashionPreferenceFeedback f) {
        var now = Date.from(f.at());
        store.update(
                "user_fashion_memory",
                m("userId", f.userId()),
                m(
                        "$set",
                        m("userId", f.userId(), "lastUpdatedAt", now),
                        "$setOnInsert",
                        m(
                                "fitPreference",
                                "",
                                "preferredOccasions",
                                List.of(),
                                "sizeHints",
                                m(),
                                "likedStyles",
                                List.of(),
                                "dislikedStyles",
                                List.of(),
                                "favoriteColors",
                                List.of(),
                                "avoidedColors",
                                List.of(),
                                "preferredCategories",
                                List.of(),
                                "dislikedCategories",
                                List.of())),
                false,
                true);
        var set = m("lastUpdatedAt", now);
        var update = m("$set", set);
        if (f.positive() || f.negative()) {
            update.put(
                    "$addToSet",
                    m(
                            f.positive() ? "likedStyles" : "dislikedStyles",
                            m("$each", f.styles()),
                            f.positive() ? "favoriteColors" : "avoidedColors",
                            m("$each", f.colors()),
                            f.positive() ? "preferredCategories" : "dislikedCategories",
                            m("$each", f.categories())));
            if (f.positive() && !f.fit().isBlank()) set.put("fitPreference", f.fit());
        } else set.put("lastFeedbackEventType", f.eventType());
        store.update("user_fashion_memory", m("userId", f.userId()), update, false, false);
    }

    public Optional<FitFeedback.OrderLine> orderLine(String order, String variant) {
        var o = store.one("orders", m("id", order));
        if (o == null) return Optional.empty();
        var line =
                docs(o.get("items")).stream()
                        .filter(i -> variant.equals(i.get("variantId")))
                        .findFirst()
                        .orElse(null);
        return Optional.of(
                new FitFeedback.OrderLine(
                        text(o, "userId"),
                        text(o, "orderStatus"),
                        text(o, "shopId"),
                        line == null ? "" : text(line, "productId"),
                        line == null ? "" : text(line, "variantId"),
                        line != null));
    }

    public Map<String, Object> observationDocument(FitObservation e) {
        var existing = store.one("fit_events", m("id", e.id()));
        if (existing != null) return existing;
        return m(
                "id",
                e.id(),
                "actorKey",
                e.actorKey(),
                "productId",
                e.productId(),
                "shopId",
                e.shopId(),
                "variantId",
                e.variantId(),
                "type",
                e.type(),
                "dataStatus",
                e.dataStatus(),
                "confidence",
                e.confidence(),
                "createdAt",
                Date.from(e.createdAt()));
    }

    public Map<String, Object> feedbackDocument(FitFeedback e) {
        var existing = store.one("fit_feedback", m("id", e.id()));
        if (existing != null) return existing;
        return m(
                "id",
                e.id(),
                "actorKey",
                e.actorKey(),
                "orderId",
                e.orderId(),
                "productId",
                e.productId(),
                "shopId",
                e.shopId(),
                "variantId",
                e.variantId(),
                "outcome",
                e.outcome(),
                "createdAt",
                Date.from(e.createdAt()));
    }

    public void appendObservation(FitObservation e) {
        store.insert("fit_events", observationDocument(e));
    }

    public void appendFeedback(FitFeedback f) {
        store.insert("fit_feedback", feedbackDocument(f));
    }
}
