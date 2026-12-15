package com.miroir.domain.shared;

/** Integer VND value. Signed values also represent ledger credits/reversals. */
public record Money(long amount) {
    public Money add(Money other) {
        return new Money(Math.addExact(amount, other.amount));
    }

    public Money subtract(Money other) {
        return new Money(Math.subtractExact(amount, other.amount));
    }

    public Money multiply(long quantity) {
        return new Money(Math.multiplyExact(amount, quantity));
    }

    public static Money zero() {
        return new Money(0);
    }
}
