package com.miroir.domain.commerce;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.domain.catalog.ProductPolicy;

import org.junit.jupiter.api.Test;

import java.util.*;

class PoliciesTest {
    @Test
    void stockAndEligibilityAreBothRequired() {
        var product = new CartPolicy.Product("s", "published", "in_stock", 200000);
        var variant = new CartPolicy.Variant(true, 1);
        var shop = new CartPolicy.Shop("s", "active");
        assertEquals(true, CartPolicy.assess(product, variant, shop, 1, Set.of("s")).available());
        assertEquals(false, CartPolicy.assess(product, variant, shop, 2, Set.of("s")).available());
        assertEquals(false, CartPolicy.assess(product, variant, shop, 1, Set.of()).available());
    }

    @Test
    void transitionsRejectSkippingAndTerminalStates() {
        assertTrue(OrderPolicy.canTransition("confirmed", "preparing"));
        assertFalse(OrderPolicy.canTransition("pending_confirmation", "delivered"));
        assertFalse(OrderPolicy.canTransition("delivered", "cancelled"));
        assertEquals("refund_pending", OrderPolicy.cancellationPayment("paid"));
    }

    @Test
    void variantValidationRetainsCostsAndDerivesStock() {
        var result =
                ProductPolicy.normalize(
                        m(
                                "variants",
                                List.of(
                                        m(
                                                "id",
                                                "v",
                                                "sku",
                                                "sku-m",
                                                "color",
                                                "White",
                                                "size",
                                                "M",
                                                "stockQuantity",
                                                2,
                                                "costPrice",
                                                50000))),
                        true);
        assertTrue(result.errors().isEmpty());
        assertEquals("in_stock", result.value().get("availability"));
        assertEquals(List.of("M"), result.value().get("sizes"));
        assertEquals(50000L, docs(result.value().get("variants")).getFirst().get("costPrice"));
    }

    @Test
    void negativeStockAndDuplicateSkuAreRejected() {
        var result =
                ProductPolicy.normalize(
                        m(
                                "variants",
                                List.of(
                                        m("sku", "same", "stockQuantity", -1),
                                        m("sku", "SAME", "stockQuantity", 1))),
                        true);
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("stockQuantity")));
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("Duplicate SKU")));
    }
}
