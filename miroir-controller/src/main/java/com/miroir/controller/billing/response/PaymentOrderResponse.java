package com.miroir.controller.billing.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class PaymentOrderResponse extends ResponseDto {
    public String _id;
    public String id;
    public String ownerId;
    public Number orderCode;
    public String planCode;
    public String planName;
    public String type;
    public String status;
    public Number amount;
    public String invoiceId;
    public String description;
    public String createdAt;
    public String updatedAt;
    public String expiresAt;
    public String paidAt;
    public String startsAt;
    public String checkoutUrl;
    public String paymentLinkId;
    public String qrCode;
    public PlanResponse planSnapshot;
    public BillingQuoteResponse quoteSnapshot;
    public tools.jackson.databind.JsonNode payosRaw;
    public String error;
    public String grantType;
    public String grantedBy;
    public Boolean suspended;
    public Number creditApplied;
    public String accountId;
    public String accountType;
    public BillingQuoteResponse quote;
    public String previousCycleId;
    public String checkoutKey;
    public String subscriptionExpiresAt;
    public tools.jackson.databind.JsonNode payosStatusRaw;
    public Boolean renewalScheduled;
    public String cycleId;
    public String failureReason;
    public String cancelledAt;
}
