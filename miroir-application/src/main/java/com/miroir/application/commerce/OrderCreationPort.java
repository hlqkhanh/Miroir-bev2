package com.miroir.application.commerce;

import com.miroir.domain.commerce.model.Order;

import java.util.Map;

/** Preserves legacy presentation snapshots; business amounts/state come from Order only. */
public interface OrderCreationPort {
    Map<String, Object> insert(Order order, OrderPlacementSnapshot snapshot);
}
