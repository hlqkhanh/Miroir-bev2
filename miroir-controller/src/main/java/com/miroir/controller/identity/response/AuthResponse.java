package com.miroir.controller.identity.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class AuthResponse extends ResponseDto {

    public String token;

    public AccountResponse user;

    public AccountResponse owner;

    public AccountResponse admin;
}
