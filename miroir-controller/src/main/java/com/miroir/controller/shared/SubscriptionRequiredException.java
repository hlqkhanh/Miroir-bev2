package com.miroir.controller.shared;

public final class SubscriptionRequiredException extends RuntimeException {
    private final boolean growth;

    public SubscriptionRequiredException(boolean growth) {
        super(
                growth
                        ? "Growth or Pro Insight plan is required."
                        : "Active shop owner subscription is required.");
        this.growth = growth;
    }

    public boolean growth() {
        return growth;
    }
}
