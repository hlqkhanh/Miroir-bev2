package com.miroir.controller.commerce.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record CheckoutBuyNowItemRequest(String productId, String variantId, Double quantity) {}
