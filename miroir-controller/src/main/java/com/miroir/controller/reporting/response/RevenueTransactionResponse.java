package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class RevenueTransactionResponse extends ResponseDto {
    public String id;
    public Number orderCode;
    public String ownerId;
    public String ownerName;
    public String ownerEmail;
    public String shopId;
    public String shopName;
    public String paidAt;
    public Number amount;
    public String type;
    public String planCode;
    public String planName;
    public String invoiceId;
    public RevenueBreakdownResponse breakdown;
    public String purchaseKind;
    public String cycleId;
}
