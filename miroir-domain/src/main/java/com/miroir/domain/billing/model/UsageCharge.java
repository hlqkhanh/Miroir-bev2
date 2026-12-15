package com.miroir.domain.billing.model;

import com.miroir.domain.shared.Money;

public record UsageCharge(long quantity, long overageQuantity, Money unitPrice, Money amount) {}
