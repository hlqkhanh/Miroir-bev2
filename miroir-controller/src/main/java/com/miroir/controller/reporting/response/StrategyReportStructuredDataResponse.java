package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class StrategyReportStructuredDataResponse extends ResponseDto {
    public StrategyReportStructuredDataStyleResponse style;
    public StrategyReportStructuredDataBudgetResponse budget;
    public List<StrategyReportStructuredDataPrioritieResponse> priorities;
    public String additionalAdvice;
}
