package com.miroir.domain.catalog.repository;

import com.miroir.domain.catalog.model.Product;
import java.util.Optional;

public interface ProductRepository {
    Optional<Product> findById(String id);

    void save(Product product);

    void delete(Product product);
}
