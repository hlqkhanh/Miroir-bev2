package com.miroir.domain.commerce.model;

public record OrderLine(String productId, String variantId, long quantity) {}
