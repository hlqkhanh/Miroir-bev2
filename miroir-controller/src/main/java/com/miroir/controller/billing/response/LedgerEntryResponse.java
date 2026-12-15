package com.miroir.controller.billing.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class LedgerEntryResponse extends ResponseDto {
    public String id;
    public String ownerId;
    public String shopId;
    public String cycleId;
    public String invoiceId;
    public String kind;
    public String type;
    public Number amount;
    public Number quantity;
    public Number unitPrice;
    public String orderId;
    public String taskId;
    public String createdAt;
    public String description;
    public String referenceId;
    public String sourceCycleId;
    public Number revision;
}
