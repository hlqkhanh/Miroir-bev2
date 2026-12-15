package com.miroir.application.commerce;

import com.miroir.domain.commerce.model.CartLine;

import java.time.Instant;
import java.util.*;

/** Typed catalog/identity projections. Raw BSON remains private to the response adapter. */
public interface CartReadPort {
    interface Line {
        String productId();

        String variantId();

        long quantity();
    }

    interface Cart {
        String id();

        String addressId();

        Instant updatedAt();

        List<Line> items();
    }

    interface Variant {
        String id();

        String sku();

        String color();

        String size();

        boolean active();

        long stock();
    }

    interface Product {
        String id();

        String shopId();

        String name();

        String imageUrl();

        long unitPrice();

        String status();

        String availability();

        List<Variant> variants();
    }

    interface Shop {
        String id();

        String name();

        String logoUrl();

        String status();

        boolean bankTransferAvailable();
    }

    record Snapshot(
            Cart cart,
            List<Product> products,
            List<Shop> shops,
            Set<String> eligibleShopIds,
            boolean welcomeAvailable) {}

    Snapshot load(String userId, List<CartLine> override);

    boolean ownsAddress(String userId, String addressId);

    List<OrderItemSnapshot> checkoutItems(CartView.Group group);

    List<OrderCostSnapshotPort.Line> costLines(CartView.Group group);

    Map<String, Object> presentation(CartView view, boolean includeCost);
}
