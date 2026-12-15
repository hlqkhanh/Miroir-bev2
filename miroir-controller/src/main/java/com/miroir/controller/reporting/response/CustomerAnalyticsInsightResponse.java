package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class CustomerAnalyticsInsightResponse extends ResponseDto {
    public Number registeredAtEnd;
    public Number dau;
    public Number wau;
    public Number mau;
    public Number engagementRate;
    public CustomerAnalyticsInsightComparisonResponse comparison;
    public CustomerAnalyticsInsightActivityWindowResponse activityWindows;
    public List<CustomerAnalyticsInsightGrowthResponse> growth;
    public List<CustomerAnalyticsInsightDailyResponse> daily;
}
