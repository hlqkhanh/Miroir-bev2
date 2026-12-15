package com.miroir.controller.identity.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ShopPaymentSettingResponse extends ResponseDto {
    public String accountHolder;
    public String accountNumber;
    public String bankName;
    public Boolean bankTransferEnabled;
    public String qrImageUrl;
    public String qrImagePublicId;
}
