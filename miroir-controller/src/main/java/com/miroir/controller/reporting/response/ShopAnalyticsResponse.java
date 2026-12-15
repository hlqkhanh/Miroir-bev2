package com.miroir.controller.reporting.response;

import com.miroir.controller.identity.response.ShopResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class ShopAnalyticsResponse extends ResponseDto {
    public String range;
    public ShopResponse shop;
    public ShopAnalyticsSummaryResponse summary;
    public List<ShopAnalyticsTimeSeriesResponse> timeSeries;
    public List<ShopAnalyticsTopProductResponse> topProducts;
}
