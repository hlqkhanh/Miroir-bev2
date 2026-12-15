package com.miroir.application.catalog.image;

import static com.miroir.application.shared.ApiFailure.require;

import com.miroir.application.catalog.AiUpdateSupport;
import com.miroir.application.catalog.ProductManagementQueries;
import com.miroir.application.catalog.ProductSupport;
import com.miroir.application.catalog.command.AiUpdateCommand;
import com.miroir.application.catalog.command.ProductEditCommand;
import com.miroir.application.shared.ApiFailure;
import com.miroir.application.shared.ProviderException;
import com.miroir.application.styling.AiFailure;
import com.miroir.domain.catalog.model.ProductImageSuggestions;

import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Set;

public class ProductImageService {
    private final ProductImageWork work;
    private final ProductImageGateway gateway;
    private final ProductManagementQueries queries;
    private final ProductSupport products;
    private final AiUpdateSupport textUpdates;
    private final Clock clock;
    private final boolean enabled;

    public ProductImageService(
            ProductImageWork work,
            ProductImageGateway gateway,
            ProductManagementQueries queries,
            ProductSupport products,
            AiUpdateSupport textUpdates,
            Clock clock,
            boolean enabled) {
        this.work = work;
        this.gateway = gateway;
        this.queries = queries;
        this.products = products;
        this.textUpdates = textUpdates;
        this.clock = clock;
        this.enabled = enabled;
    }

    private ProductImageWork.Source owned(String ownerId, String productId) {
        var shop =
                queries.shopForOwner(ownerId)
                        .orElseThrow(() -> new ApiFailure(404, "Shop was not found."));
        var source =
                work.source(productId)
                        .orElseThrow(() -> new ApiFailure(404, "Product was not found."));
        require(shop.id().equals(source.shopId()), 404, "Product was not found.");
        return source;
    }

    public ProductImageWork.State get(String ownerId, String productId) {
        owned(ownerId, productId);
        return work.current(productId).orElse(null);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public ProductImageWork.State request(String ownerId, String productId) {
        require(enabled, 503, "Product image AI is temporarily disabled.");
        products.activeOwner(ownerId);
        var source = owned(ownerId, productId);
        require(
                source.imageUrl() != null && !source.imageUrl().isBlank(),
                400,
                "Save a product image first.");
        return work.enqueue(productId, true, clock.instant());
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public ProductImageWork.State apply(
            String ownerId, String productId, ReviewProductImageCommand command) {
        products.activeOwner(ownerId);
        var source = owned(ownerId, productId);
        var state =
                work.current(productId)
                        .orElseThrow(
                                () -> new ApiFailure(409, "No image suggestions are available."));
        require(
                command != null && source.version().equals(command.imageVersion()),
                409,
                "Product image changed; reload suggestions.");
        require(
                command.expectedUpdatedAt() != null
                        && command.expectedUpdatedAt().equals(source.productUpdatedAt()),
                409,
                "Product changed; save or reload before applying suggestions.");
        require(
                "ready".equals(state.analysisStatus()) && "pending".equals(state.reviewStatus()),
                409,
                "These suggestions have already been reviewed or are not ready.");
        require(
                !state.suggestions().requiresProductSelection(),
                400,
                "Choose a clear image of one product first.");
        ProductImageSuggestions values =
                command.values() == null ? state.suggestions() : command.values();
        require(
                command.fields() != null
                        && !command.fields().isEmpty()
                        && command.fields().stream().noneMatch(java.util.Objects::isNull),
                400,
                "Select at least one valid suggestion.");
        Set<String> fields = Set.copyOf(command.fields());
        require(
                Set.of("category", "description", "colors", "styleTags", "occasionTags")
                        .containsAll(fields),
                400,
                "Unsupported image suggestion field.");
        var edit =
                new ProductEditCommand(
                        null,
                        null,
                        null,
                        fields.contains("category") ? values.category() : null,
                        fields.contains("description") ? values.visualDescription() : null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        fields.contains("colors") ? values.colors() : null,
                        null,
                        fields.contains("styleTags") ? values.styleTags() : null,
                        fields.contains("occasionTags") ? values.occasionTags() : null,
                        null,
                        null,
                        null);
        products.save(ownerId, productId, edit);
        require(
                work.review(productId, command.imageVersion(), "applied", clock.instant()),
                409,
                "Image suggestions changed; reload and try again.");
        textUpdates.create(ownerId, new AiUpdateCommand(List.of(productId)));
        return work.current(productId).orElseThrow();
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public ProductImageWork.State dismiss(
            String ownerId, String productId, ReviewProductImageCommand command) {
        var source = owned(ownerId, productId);
        require(
                command != null && source.version().equals(command.imageVersion()),
                409,
                "Product image changed; reload suggestions.");
        require(
                work.review(productId, command.imageVersion(), "dismissed", clock.instant()),
                409,
                "These suggestions have already been reviewed.");
        return work.current(productId).orElseThrow();
    }

    private boolean retryable(RuntimeException error) {
        if (error instanceof AiFailure failure) return failure.retryable();
        int status =
                error instanceof ProviderException provider
                        ? provider.status()
                        : error instanceof ApiFailure failure ? failure.status() : 0;
        return status == 408 || status == 429 || status >= 500;
    }

    public void runPending() {
        if (!enabled) return;
        work.claim(clock.instant())
                .ifPresent(
                        lease -> {
                            if (!work.renew(lease, clock.instant())) return;
                            ProductImageGateway.Image image;
                            try {
                                image = gateway.load(lease.state().imageUrl());
                            } catch (RuntimeException error) {
                                for (String branch : List.of("analysis", "embedding")) {
                                    if (!"ready"
                                            .equals(
                                                    branch.equals("analysis")
                                                            ? lease.state().analysisStatus()
                                                            : lease.state().embeddingStatus()))
                                        work.branchFailed(
                                                lease, branch, retryable(error), clock.instant());
                                }
                                work.finish(lease, clock.instant());
                                return;
                            }
                            if (!"ready".equals(lease.state().analysisStatus())
                                    && !"failed".equals(lease.state().analysisStatus())) {
                                try {
                                    if (!work.renew(lease, clock.instant())) return;
                                    var suggestions = gateway.analyze(image);
                                    if (!work.renew(lease, clock.instant())) return;
                                    work.analysisReady(
                                            lease, suggestions, image.hash(), clock.instant());
                                } catch (RuntimeException error) {
                                    work.branchFailed(
                                            lease, "analysis", retryable(error), clock.instant());
                                }
                            }
                            if (!"ready".equals(lease.state().embeddingStatus())
                                    && !"failed".equals(lease.state().embeddingStatus())) {
                                try {
                                    if (!work.renew(lease, clock.instant())) return;
                                    var embedding = gateway.embed(image);
                                    if (!work.renew(lease, clock.instant())) return;
                                    work.embeddingReady(
                                            lease, embedding, image.hash(), clock.instant());
                                } catch (RuntimeException error) {
                                    work.branchFailed(
                                            lease, "embedding", retryable(error), clock.instant());
                                }
                            }
                            work.finish(lease, clock.instant());
                        });
    }
}
