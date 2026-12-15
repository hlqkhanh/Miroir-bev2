package com.miroir.controller.identity.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class AccountWelcomeOfferResponse extends ResponseDto {
    public Number percent;
    public String status;
    public String grantedAt;
    public String redeemedOrderId;
    public String redeemedAt;
}
