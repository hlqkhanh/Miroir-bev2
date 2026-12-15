package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class RevenueShopResponse extends ResponseDto {
    public String ownerId;
    public String ownerName;
    public String ownerEmail;
    public String shopId;
    public String shopName;
    public String currentPlanCode;
    public String lastPaidAt;
    public Number planRevenue;
    public Number overageRevenue;
    public Number commissionRevenue;
    public Number otherRevenue;
    public Number total;
    public Number transactions;
}
