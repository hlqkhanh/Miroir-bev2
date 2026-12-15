package com.miroir.controller.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;

import java.util.List;

/** Authentication request using the existing user/shop/admin JWT profile. */
public final class BearerAccountToken extends AbstractAuthenticationToken {
    private String authorization;
    private final AccountRole role;

    public BearerAccountToken(String authorization, AccountRole role) {
        super(List.of());
        this.authorization = authorization;
        this.role = role;
    }

    public AccountRole role() {
        return role;
    }

    @Override
    public Object getPrincipal() {
        return "";
    }

    @Override
    public String getCredentials() {
        return authorization;
    }

    @Override
    public void eraseCredentials() {
        super.eraseCredentials();
        authorization = null;
    }
}
