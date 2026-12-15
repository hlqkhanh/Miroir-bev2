package com.miroir.controller.reporting.response;

import com.miroir.controller.identity.response.ShopResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class ShopDashboardResponse extends ResponseDto {
    public String range;
    public ShopResponse shop;
    public ShopDashboardDataQualityResponse dataQuality;
    public ShopDashboardSummaryResponse summary;
    public ShopDashboardFinanceResponse finance;
    public List<ShopDashboardSalesSeriesResponse> salesSeries;
    public List<ShopDashboardOrderStatusBreakdownResponse> orderStatusBreakdown;
    public List<ShopDashboardPaymentStatusBreakdownResponse> paymentStatusBreakdown;
    public ShopDashboardFunnelResponse funnel;
    public ShopDashboardFitFinderResponse fitFinder;
    public List<ShopDashboardTopProductResponse> topProducts;
    public ShopDashboardInventoryHealthResponse inventoryHealth;
    public String tier;
}
