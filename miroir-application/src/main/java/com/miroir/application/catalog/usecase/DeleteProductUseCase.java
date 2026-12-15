package com.miroir.application.catalog.usecase;

import com.miroir.application.catalog.ProductDetailsPort;
import com.miroir.application.shared.*;
import com.miroir.domain.catalog.repository.ProductRepository;

import java.util.Map;

public class DeleteProductUseCase {

    private final ProductRepository products;

    private final ProductDetailsPort details;

    public DeleteProductUseCase(ProductRepository products, ProductDetailsPort details) {
        this.products = products;
        this.details = details;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> execute(String id, String shop) {
        return DomainFailures.translate(
                () -> {
                    var product =
                            products.findById(id)
                                    .orElseThrow(
                                            () -> new ApiFailure(404, "Product was not found."));
                    product.requireShop(shop);
                    var before = details.view(id);
                    products.delete(product);
                    return before;
                });
    }
}
