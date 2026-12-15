package com.miroir.controller.billing.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class BillingQuoteResponse extends ResponseDto {
    public String planCode;
    public String planName;
    public Number planAmount;
    public Number durationDays;
    public Number durationMonths;
    public Number tryOnQuota;
    public Number overagePrice;
    public Number commissionRate;
    public String currentPlanCode;
    public String currentExpiresAt;
    public Number creditBalance;
    public Number subscriptionCredit;
    public Number remainingCredit;
    public Number creditUsed;
    public Number amountDue;
    public Number amount;
    public String startsAt;
    public String expiresAt;
    public String quotedAt;
    public String changeType;
    public String previousPlanCode;
    public Number remainingDays;
    public Number remainingValue;
    public Number appliedCredit;
    public String oldPlanCode;
    public Number proratedCredit;
    public Number existingCredit;
    public Number prepaidRenewalCredit;
    public Number payable;
}
