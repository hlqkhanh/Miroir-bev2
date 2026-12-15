package com.miroir.controller.billing.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class PlanResponse extends ResponseDto {
    public String accountType;
    public Number amount;
    public String code;
    public Number commissionRate;
    public Number defaultAmount;
    public Number defaultDurationDays;
    public String description;
    public Number durationDays;
    public Number durationMonths;
    public List<String> features;
    public String name;
    public Number overagePrice;
    public String tier;
    public Boolean trialEnabled;
    public Number tryOnQuota;
    public String planCode;
    public String planName;
    public Number revenue;
    public Number transactions;
    public Number payingShops;
    public Number newSubscriptions;
    public Number renewals;
    public Number changes;
    public Number grantedSubscriptions;
    public Number activeShops;
    public Number share;
    public Number catalogAmount;
}
