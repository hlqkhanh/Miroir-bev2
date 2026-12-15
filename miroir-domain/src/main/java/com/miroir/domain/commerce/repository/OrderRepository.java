package com.miroir.domain.commerce.repository;

import com.miroir.domain.commerce.model.Order;
import java.util.Optional;

public interface OrderRepository {
    Optional<Order> findById(String id);

    void save(Order order);
}
