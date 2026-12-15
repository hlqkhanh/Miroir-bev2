package com.miroir.domain.shipping;

import static com.miroir.domain.shared.DomainViolation.*;
import com.miroir.domain.shared.Money;

public final class ShippingPrice {
    private ShippingPrice() {}

    public static Money shopDefault(long merchandiseTotal) {
        require(
                merchandiseTotal >= 0,
                Kind.INVALID_INPUT,
                "Invalid merchandise total for shipping.");
        return new Money(merchandiseTotal > 500000 ? 0 : 10000);
    }
}
