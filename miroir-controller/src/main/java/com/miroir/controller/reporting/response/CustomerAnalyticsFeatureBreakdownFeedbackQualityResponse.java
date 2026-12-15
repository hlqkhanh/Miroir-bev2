package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class CustomerAnalyticsFeatureBreakdownFeedbackQualityResponse extends ResponseDto {
    public Number averageRating;
    public Number totalReviews;
    public List<CustomerAnalyticsFeatureBreakdownFeedbackQualityFitDistributionResponse>
            fitDistribution;
}
