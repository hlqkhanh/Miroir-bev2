package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ShopDashboardSalesSeriesResponse extends ResponseDto {
    public String date;
    public Number orders;
    public Number collectedRevenue;
    public Number projectedRevenue;
    public Number refunds;
}
