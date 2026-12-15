package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class RevenueOutstandingResponse extends ResponseDto {
    public String id;
    public String ownerId;
    public String status;
    public String issuedAt;
    public String dueAt;
    public String ownerName;
    public String ownerEmail;
    public String shopName;
    public Number amount;
    public RevenueBreakdownResponse breakdown;
}
