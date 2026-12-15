package com.miroir.controller.commerce.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.*;

@JsonIgnoreProperties(ignoreUnknown = true)
public record CheckoutRequest(
        String idempotencyKey,
        String addressId,
        String addressVersion,
        String carrierLegacyWardCode,
        String note,
        Boolean saveAddress,
        Boolean setAsDefault,
        CheckoutRecipientRequest recipient,
        List<CheckoutBuyNowItemRequest> buyNowItems,
        Map<String, String> paymentMethods,
        Map<String, CheckoutShippingRequest> shippingMethods) {}
