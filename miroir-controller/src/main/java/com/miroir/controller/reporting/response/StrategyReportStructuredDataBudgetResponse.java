package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class StrategyReportStructuredDataBudgetResponse extends ResponseDto {
    public List<StrategyReportStructuredDataBudgetSegmentResponse> segments;
    public String aov;
    public String insight;
}
