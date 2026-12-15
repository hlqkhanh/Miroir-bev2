package com.miroir.domain.commerce.repository;

import com.miroir.domain.commerce.model.Cart;
import java.util.Optional;

public interface CartRepository {
    Optional<Cart> findByUserId(String userId);

    void save(Cart cart);
}
