package com.miroir.domain.returns;

import java.math.BigInteger;
import java.util.Objects;

public final class ReturnPolicy {
    private ReturnPolicy() {}

    public record Discount(String type, String productId, String variantId, long amount) {}

    public record PurchasedLine(String productId, String variantId, long quantity) {}

    /** Allocate integer discount cumulatively so partial returns conserve the original amount. */
    public static long discount(
            Discount discount, PurchasedLine item, long quantity, long reserved) {
        if (discount == null
                || !"welcome".equals(discount.type())
                || !Objects.equals(discount.productId(), item.productId())
                || !Objects.equals(discount.variantId(), item.variantId())) return 0;
        var amount = BigInteger.valueOf(discount.amount());
        var total = BigInteger.valueOf(item.quantity());
        return amount.multiply(BigInteger.valueOf(reserved + quantity))
                .divide(total)
                .subtract(amount.multiply(BigInteger.valueOf(reserved)).divide(total))
                .longValueExact();
    }
}
