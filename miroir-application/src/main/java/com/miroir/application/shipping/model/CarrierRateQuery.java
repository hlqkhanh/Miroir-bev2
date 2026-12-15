package com.miroir.application.shipping.model;

public record CarrierRateQuery(
        String provinceName,
        String districtName,
        String wardName,
        String addressLine,
        long itemsWeight,
        long itemsValue) {}
