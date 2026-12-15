package com.miroir.application.catalog.usecase;

import com.miroir.application.catalog.ProductDetailsPort;
import com.miroir.application.shared.*;
import com.miroir.domain.catalog.model.Product;
import com.miroir.domain.catalog.repository.ProductRepository;

import java.time.Instant;
import java.util.Map;

/** Explicit removal, independent of the partial-update missing/null convention. */
public class ClearProductFieldUseCase {

    private final ProductRepository products;

    private final ProductDetailsPort details;

    public ClearProductFieldUseCase(ProductRepository products, ProductDetailsPort details) {
        this.products = products;
        this.details = details;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> execute(String shop, String id, String variantId) {
        return DomainFailures.translate(
                () -> {
                    var product =
                            products.findById(id)
                                    .orElseThrow(
                                            () -> new ApiFailure(404, "Product was not found."));
                    product.requireShop(shop);
                    product.edit(
                            new Product.Edit(null, null, null, variantId == null),
                            true,
                            Instant.now());
                    products.save(product);
                    if (variantId == null) details.clearImage(id);
                    else details.clearVariantCost(id, variantId);
                    return details.view(id);
                });
    }
}
