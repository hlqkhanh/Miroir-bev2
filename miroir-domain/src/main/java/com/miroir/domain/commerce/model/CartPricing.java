package com.miroir.domain.commerce.model;

import java.util.*;
import com.miroir.domain.shared.Money;

public final class CartPricing {
    public record Line(
            String productId,
            String variantId,
            String shopId,
            String name,
            Money unitPrice,
            long quantity,
            boolean available) {}

    public record WelcomeDiscount(
            String shopId,
            String productId,
            String variantId,
            String productName,
            Money unitPrice,
            Money amount) {}

    private CartPricing() {}

    public static Optional<WelcomeDiscount> welcomeDiscount(List<Line> lines, boolean available) {
        if (!available) return Optional.empty();
        Line chosen = null;
        for (var line : lines) {
            if (line.available()
                    && line.quantity() > 0
                    && line.unitPrice().amount() > 0
                    && (chosen == null || line.unitPrice().amount() > chosen.unitPrice().amount()))
                chosen = line;
        }
        if (chosen == null) return Optional.empty();
        return Optional.of(
                new WelcomeDiscount(
                        chosen.shopId(),
                        chosen.productId(),
                        chosen.variantId(),
                        chosen.name(),
                        chosen.unitPrice(),
                        new Money(Math.round(chosen.unitPrice().amount() * 0.5))));
    }
}
