package com.miroir.application.commerce;

import com.miroir.application.commerce.query.OrderFilterQuery;
import com.miroir.domain.commerce.model.Order;

import java.util.*;

/** Typed business projection, with lossless legacy JSON produced only at the output boundary. */
public interface OrderViewPort {
    interface View {
        String id();

        String userId();

        String shopId();

        String orderCode();
    }

    Optional<View> find(String id, String userId, String shopId);

    String shopOwner(String shopId);

    List<Map<String, Object>> list(String userId, String shopId, OrderFilterQuery query);

    Map<String, Object> presentation(View original);

    Map<String, Object> changedView(View original, Order changed);
}
