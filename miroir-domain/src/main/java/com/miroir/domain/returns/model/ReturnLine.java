package com.miroir.domain.returns.model;

import com.miroir.domain.shared.Money;

public record ReturnLine(String productId, String variantId, long quantity, Money refund) {}
