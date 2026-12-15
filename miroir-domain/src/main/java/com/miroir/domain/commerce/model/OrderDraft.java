package com.miroir.domain.commerce.model;

import com.miroir.domain.shared.Money;
import static com.miroir.domain.shared.DomainViolation.*;
import java.util.List;

/** The accepted checkout price is computed from server-side snapshots, not client totals. */
public record OrderDraft(
        String id,
        String userId,
        String shopId,
        String code,
        String paymentMethod,
        List<PricedOrderLine> lines,
        Money discount,
        Money shippingFee) {
    public OrderDraft {
        lines = List.copyOf(lines);
        require(!lines.isEmpty(), Kind.CONFLICT, "Cart is empty.");
        require(
                "cash".equals(paymentMethod) || "bank_transfer".equals(paymentMethod),
                Kind.INVALID_INPUT,
                "Invalid payment method.");
        require(
                shippingFee.amount() >= 0 && discount.amount() >= 0,
                Kind.INVALID_INPUT,
                "Order amounts cannot be negative.");
        long subtotal =
                lines.stream()
                        .map(PricedOrderLine::lineTotal)
                        .reduce(Money.zero(), Money::add)
                        .amount();
        require(
                discount.amount() <= subtotal,
                Kind.INVALID_INPUT,
                "Discount cannot exceed subtotal.");
    }

    public Money subtotal() {
        return lines.stream().map(PricedOrderLine::lineTotal).reduce(Money.zero(), Money::add);
    }

    public Money total() {
        return subtotal().add(shippingFee).subtract(discount);
    }
}
