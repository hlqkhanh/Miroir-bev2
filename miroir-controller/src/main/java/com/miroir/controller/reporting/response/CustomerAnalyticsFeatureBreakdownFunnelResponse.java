package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class CustomerAnalyticsFeatureBreakdownFunnelResponse extends ResponseDto {
    public String key;
    public String label;
    public Number count;
    public Number percentOfTotal;
    public Number stepConversion;
}
