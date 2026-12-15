package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class StrategyReportDataSummaryResponse extends ResponseDto {
    public Number totalOrders;
    public Number completedOrders;
    public Number paidOrders;
    public Number collectedRevenue;
    public Number projectedRevenue;
    public Number refundValue;
    public Number averageOrderValue;
    public Number pendingOrders;
}
