package com.miroir.controller.billing.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class SubscriptionUsageResponse extends ResponseDto {
    public Number estimatedFees;
    public Number outstanding;
    public Number overage;
    public Number quota;
    public Number used;
}
