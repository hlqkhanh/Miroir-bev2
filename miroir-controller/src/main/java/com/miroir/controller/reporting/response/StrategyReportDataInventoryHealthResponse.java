package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class StrategyReportDataInventoryHealthResponse extends ResponseDto {
    public Number total;
    public Number published;
    public Number draft;
    public Number outOfStock;
    public Number needsEmbedding;
}
