package com.miroir.controller.identity.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ShopResponse extends ResponseDto {
    public String planCode;
    public ShopContactResponse contact;
    public String coverUrl;
    public String createdAt;
    public String description;
    public String id;
    public String logoUrl;
    public String name;
    public String ownerId;
    public ShopPaymentSettingResponse paymentSettings;
    public String slug;
    public String status;
    public String updatedAt;
    public Boolean bankTransferAvailable;
    public String displayName;
    public AccountResponse owner;
    public Number productCount;
}
