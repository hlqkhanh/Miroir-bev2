package com.miroir.controller.billing.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class PaymentCreationResponse extends ResponseDto {

    public PaymentOrderResponse order;

    public String checkoutUrl;
}
