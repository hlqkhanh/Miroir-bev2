package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class CustomerAnalyticsFeatureBreakdownResponse extends ResponseDto {
    public List<CustomerAnalyticsFeatureBreakdownTryonByShopResponse> tryonByShop;
    public List<CustomerAnalyticsFeatureBreakdownFunnelResponse> funnel;
    public CustomerAnalyticsFeatureBreakdownFeedbackQualityResponse feedbackQuality;
    public List<CustomerAnalyticsFeatureBreakdownStylistCategorieResponse> stylistCategories;
}
