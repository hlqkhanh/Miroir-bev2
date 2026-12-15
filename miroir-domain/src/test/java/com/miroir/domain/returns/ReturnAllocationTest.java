package com.miroir.domain.returns;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ReturnAllocationTest {
    @Test
    void partialDiscountAllocationConservesIntegerTotal() {
        var discount = new ReturnPolicy.Discount("welcome", "p", "v", 100001);
        var item = new ReturnPolicy.PurchasedLine("p", "v", 3);
        long a = ReturnPolicy.discount(discount, item, 1, 0),
                b = ReturnPolicy.discount(discount, item, 1, 1),
                c = ReturnPolicy.discount(discount, item, 1, 2);
        assertEquals(100001, a + b + c);
        assertEquals(33333, a);
        assertEquals(33334, c);
    }

    @Test
    void unrelatedItemsNeverConsumeDiscount() {
        assertEquals(
                0,
                ReturnPolicy.discount(
                        new ReturnPolicy.Discount("welcome", "p", "v", 100000),
                        new ReturnPolicy.PurchasedLine("p", "other", 1),
                        1,
                        0));
    }
}
