package com.miroir.domain.commerce;

import java.util.*;

public final class CartPolicy {
    private CartPolicy() {}

    public record Product(String shopId, String status, String availability, long price) {}

    public record Variant(boolean active, long stockQuantity) {}

    public record Shop(String id, String status) {}

    public record Assessment(boolean available, String issue, long lineTotal) {}

    public static Assessment assess(
            Product p, Variant v, Shop shop, long quantity, Set<String> eligible) {
        boolean available =
                p != null
                        && v != null
                        && v.active()
                        && v.stockQuantity() >= quantity
                        && "published".equals(p.status())
                        && "in_stock".equals(p.availability())
                        && shop != null
                        && "active".equals(shop.status())
                        && eligible.contains(shop.id());
        String issue =
                p == null
                        ? "product_removed"
                        : v == null || !v.active()
                                ? "variant_unavailable"
                                : v.stockQuantity() < quantity
                                        ? "insufficient_stock"
                                        : !eligible.contains(p.shopId())
                                                ? "shop_subscription_inactive"
                                                : null;
        return new Assessment(
                available, issue, p == null ? 0 : Math.multiplyExact(p.price(), quantity));
    }
}
