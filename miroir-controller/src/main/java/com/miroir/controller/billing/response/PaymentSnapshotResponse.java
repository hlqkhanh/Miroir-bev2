package com.miroir.controller.billing.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class PaymentSnapshotResponse extends ResponseDto {
    public String accountHolder;
    public String accountNumber;
    public String bankName;
    public String qrImageUrl;
}
