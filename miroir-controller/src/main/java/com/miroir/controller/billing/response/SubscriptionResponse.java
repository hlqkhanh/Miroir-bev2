package com.miroir.controller.billing.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class SubscriptionResponse extends ResponseDto {
    public Boolean allFeaturesIncluded;
    public String expiresAt;
    public List<String> features;
    public Boolean isPremium;
    public String planCode;
    public String status;
    public SubscriptionUsageResponse usage;
    public Number commissionRate;
    public Number creditBalance;
    public String cycleId;
    public String grantType;
    public Number overagePrice;
    public PendingRenewalResponse pendingRenewal;
    public String planName;
    public String previousPlanCode;
    public String startsAt;
    public String tier;
    public Boolean trialEligible;
    public Number tryOnQuota;
    public String suspendedAt;
}
