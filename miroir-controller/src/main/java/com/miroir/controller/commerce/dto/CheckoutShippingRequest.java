package com.miroir.controller.commerce.dto;

import com.fasterxml.jackson.annotation.*;

@JsonIgnoreProperties(ignoreUnknown = true)
public record CheckoutShippingRequest(
        String provider, @JsonProperty("service_id") Object serviceId, Long fee) {}
