package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class StrategyReportDataFinanceResponse extends ResponseDto {
    public Number eligibleRevenue;
    public Number knownCost;
    public Number grossProfit;
    public Number marginRate;
    public Number missingCostItems;
}
