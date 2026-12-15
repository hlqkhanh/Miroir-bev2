package com.miroir.application.commerce;

import com.miroir.domain.commerce.CartPolicy;
import com.miroir.domain.commerce.model.CartPricing;

import java.util.List;

public record CartView(
        CartReadPort.Cart source,
        List<Group> groups,
        long itemCount,
        long subtotal,
        CartPricing.WelcomeDiscount discount,
        long discountAmount,
        long total) {
    public record Item(
            CartReadPort.Line source,
            CartReadPort.Product product,
            CartReadPort.Variant variant,
            CartPolicy.Assessment assessment) {
        public String productId() {
            return source.productId();
        }

        public String variantId() {
            return source.variantId();
        }

        public long quantity() {
            return source.quantity();
        }

        public String shopId() {
            return product == null ? null : product.shopId();
        }

        public boolean available() {
            return assessment.available();
        }

        public long lineTotal() {
            return assessment.lineTotal();
        }
    }

    public record Group(
            CartReadPort.Shop shop,
            List<Item> items,
            long subtotal,
            long discountAmount,
            long total) {}
}
