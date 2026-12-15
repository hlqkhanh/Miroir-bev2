package com.miroir.controller.identity.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ProfileResponse extends ResponseDto {

    public AccountResponse user;

    public String imageUrl;

    public String imagePublicId;
}
