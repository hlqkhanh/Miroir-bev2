package com.miroir.controller.billing.response;

import com.miroir.controller.identity.response.AccountResponse;
import com.miroir.controller.identity.response.ShopResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class InvoiceResponse extends ResponseDto {
    public String _id;
    public String id;
    public String ownerId;
    public String cycleId;
    public String status;
    public Number amount;
    public Number subtotal;
    public Number total;
    public String issuedAt;
    public String dueAt;
    public String paidAt;
    public Number orderCode;
    public List<LedgerEntryResponse> entries;
    public String createdAt;
    public String updatedAt;
    public AccountResponse owner;
    public ShopResponse shop;
}
