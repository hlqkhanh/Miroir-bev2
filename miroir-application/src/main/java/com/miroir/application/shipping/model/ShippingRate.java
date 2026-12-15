package com.miroir.application.shipping.model;

/** A carrier quote; invalid external fees are filtered before exposing a purchasable rate. */
public record ShippingRate(
        String provider,
        Object serviceId,
        String serviceName,
        Number fee,
        String expectedDeliveryTime,
        String description) {
    public boolean validFee() {
        return fee != null
                && Double.isFinite(fee.doubleValue())
                && fee.doubleValue() == fee.longValue()
                && fee.longValue() >= 0;
    }

    public ShippingQuote checkoutQuote() {
        return new ShippingQuote(provider, serviceId, serviceName, fee.longValue());
    }
}
