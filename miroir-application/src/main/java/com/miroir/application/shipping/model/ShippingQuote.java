package com.miroir.application.shipping.model;

/** Carrier service IDs can be numeric or textual in the existing provider API. */
public record ShippingQuote(String provider, Object serviceId, String serviceName, long fee) {}
