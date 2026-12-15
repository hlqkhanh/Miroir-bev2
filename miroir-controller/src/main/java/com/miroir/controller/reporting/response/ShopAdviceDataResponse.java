package com.miroir.controller.reporting.response;

import com.miroir.controller.identity.response.ShopResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class ShopAdviceDataResponse extends ResponseDto {
    public String range;
    public ShopResponse shop;
    public ShopAdviceDataSummaryResponse summary;
    public ShopAdviceDataFinanceResponse finance;
    public ShopAdviceDataInventoryHealthResponse inventoryHealth;
    public List<ShopAdviceDataTopProductResponse> topProducts;
    public ShopAdviceDataFitFinderResponse fitFinder;
    public ShopAdviceDataDataQualityResponse dataQuality;
}
