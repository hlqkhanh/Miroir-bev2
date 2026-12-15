package com.miroir.controller.billing.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class GrantResponse extends ResponseDto {
    public String expiresAt;
    public String grantType;
    public Number orderCode;
    public String ownerId;
    public String planCode;
    public String startsAt;
    public Boolean suspended;
}
