package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class StrategyReportDataResponse extends ResponseDto {
    public StrategyReportDataSummaryResponse summary;
    public StrategyReportDataFinanceResponse finance;
    public StrategyReportDataInventoryHealthResponse inventoryHealth;
    public List<String> topProducts;
    public StrategyReportDataInsightResponse insights;
}
