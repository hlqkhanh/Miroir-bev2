package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class CustomerAnalyticsResponse extends ResponseDto {
    public String generatedAt;
    public String timezone;
    public String range;
    public String month;
    public String start;
    public String end;
    public CustomerAnalyticsSummaryResponse summary;
    public CustomerAnalyticsUsageResponse usage;
    public List<CustomerAnalyticsDailyResponse> daily;
    public CustomerAnalyticsInsightResponse insights;
    public List<CustomerAnalyticsCustomerResponse> customers;
    public CustomerAnalyticsFeatureBreakdownResponse featureBreakdown;
    public PaginationResponse pagination;
}
