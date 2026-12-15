package com.miroir.controller.billing.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class PendingRenewalResponse extends ResponseDto {
    public String planCode;
    public String paymentOrderId;
    public Number orderCode;
    public String startsAt;
    public String expiresAt;
    public PlanResponse planSnapshot;
    public BillingQuoteResponse quoteSnapshot;
}
