package com.miroir.controller.reporting.response;

import com.miroir.controller.identity.response.ShopResponse;
import com.miroir.controller.shared.response.ResponseDto;

public final class InsightsResultInsightResponse extends ResponseDto {
    public String range;
    public ShopResponse shop;
    public Boolean enoughData;
    public String message;
    public Number minimumEvents;
    public Number eventCount;
    public Number userCount;
    public InsightsBreakdownsResponse breakdowns;
}
