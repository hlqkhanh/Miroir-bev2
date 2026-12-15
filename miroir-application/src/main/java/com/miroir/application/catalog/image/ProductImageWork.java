package com.miroir.application.catalog.image;

import com.miroir.domain.catalog.model.ProductImageSuggestions;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ProductImageWork {
    record Source(
            String productId,
            String shopId,
            String imageUrl,
            String imagePublicId,
            String version,
            Instant productUpdatedAt) {}

    record State(
            String jobId,
            String productId,
            String imageVersion,
            String imageUrl,
            String status,
            String analysisStatus,
            String embeddingStatus,
            String reviewStatus,
            ProductImageSuggestions suggestions,
            String analysisError,
            String embeddingError,
            Instant updatedAt) {}

    record Lease(State state, String token) {}

    record Embedding(String model, int dimensions, List<Double> values) {
        public Embedding {
            values = List.copyOf(values);
            if (values.size() != dimensions
                    || values.stream().anyMatch(v -> v == null || !Double.isFinite(v))) {
                throw new IllegalArgumentException("Invalid image embedding dimensions or values");
            }
        }
    }

    Optional<Source> source(String productId);

    Optional<State> current(String productId);

    State enqueue(String productId, boolean retry, Instant now);

    Optional<Lease> claim(Instant now);

    boolean renew(Lease lease, Instant now);

    void analysisReady(Lease lease, ProductImageSuggestions suggestions, String hash, Instant now);

    void embeddingReady(Lease lease, Embedding embedding, String hash, Instant now);

    void branchFailed(Lease lease, String branch, boolean retryable, Instant now);

    void finish(Lease lease, Instant now);

    boolean review(String productId, String version, String decision, Instant now);
}
