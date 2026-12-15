package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ShopAnalyticsTopProductResponse extends ResponseDto {
    public String productId;
    public String name;
    public String imageUrl;
    public String status;
    public Number views;
    public Number tryOns;
    public Number stylistMatches;
    public Number feedbackCount;
    public Number ratingTotal;
    public Number averageRating;
    public Number conversionRate;
    public Number totalEngagement;
}
