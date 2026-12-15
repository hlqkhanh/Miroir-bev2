package com.miroir.controller.commerce.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record CheckoutRecipientRequest(
        String recipientName,
        String name,
        String phone,
        String label,
        String addressLine,
        String provinceCode,
        String districtCode,
        String wardCode,
        String addressVersion,
        String carrierLegacyWardCode,
        String note,
        Boolean isDefault) {}
