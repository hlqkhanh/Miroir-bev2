package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ShopAnalyticsSummaryResponse extends ResponseDto {
    public Number totalProducts;
    public Number publishedProducts;
    public Number draftProducts;
    public Number outOfStockProducts;
    public Number productViews;
    public Number tryOnClicks;
    public Number stylistMatches;
    public Number feedbackCount;
    public Number conversionRate;
}
