package com.miroir.application.catalog.usecase;

import com.miroir.application.catalog.ProductDetailsPort;
import com.miroir.application.shared.*;
import com.miroir.domain.catalog.repository.ProductRepository;

import java.time.Instant;
import java.util.Map;

public class ChangeProductStatusUseCase {

    private final ProductRepository products;

    private final ProductDetailsPort details;

    public ChangeProductStatusUseCase(ProductRepository products, ProductDetailsPort details) {
        this.products = products;
        this.details = details;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> execute(String id, String shop, String status) {
        return DomainFailures.translate(
                () -> {
                    var product =
                            products.findById(id)
                                    .orElseThrow(
                                            () -> new ApiFailure(404, "Product was not found."));
                    product.requireShop(shop);
                    product.changeStatus(status, Instant.now());
                    products.save(product);
                    return details.view(id);
                });
    }
}
