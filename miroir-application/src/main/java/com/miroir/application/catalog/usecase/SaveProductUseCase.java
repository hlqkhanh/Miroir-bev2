package com.miroir.application.catalog.usecase;

import com.miroir.application.catalog.ProductDetailsPort;
import com.miroir.application.shared.*;
import com.miroir.domain.catalog.model.*;
import com.miroir.domain.catalog.repository.ProductRepository;

import java.time.Instant;
import java.util.Map;

public class SaveProductUseCase {

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> execute(
            String id,
            String shop,
            Product.Edit edit,
            boolean create,
            boolean shopActive,
            Instant now,
            com.miroir.application.catalog.model.ProductChanges changes) {
        return save(
                id, shop, edit, create, shopActive, now, () -> details.applyChanges(id, changes));
    }

    private final ProductRepository products;

    private final ProductDetailsPort details;

    public SaveProductUseCase(ProductRepository products, ProductDetailsPort details) {
        this.products = products;
        this.details = details;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> execute(
            String id,
            String shop,
            Product.Edit edit,
            boolean create,
            boolean shopActive,
            Instant now,
            Map<String, Object> attributes) {
        return save(id, shop, edit, create, shopActive, now, () -> details.apply(id, attributes));
    }

    private Map<String, Object> save(
            String id,
            String shop,
            Product.Edit edit,
            boolean create,
            boolean shopActive,
            Instant now,
            Runnable applyAttributes) {
        return DomainFailures.translate(
                () -> {
                    Product product;
                    if (create)
                        product =
                                Product.create(
                                        id,
                                        shop,
                                        edit.name(),
                                        edit.price(),
                                        edit.status(),
                                        shopActive,
                                        now);
                    else {
                        product =
                                products.findById(id)
                                        .orElseThrow(
                                                () ->
                                                        new ApiFailure(
                                                                404, "Product was not found."));
                        product.requireShop(shop);
                        product.edit(edit, shopActive, now);
                    }
                    products.save(product);
                    applyAttributes.run();
                    return details.view(id);
                });
    }
}
