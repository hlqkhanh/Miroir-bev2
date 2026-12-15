package com.miroir.controller.security;

import com.miroir.application.identity.IdentitySupport;
import com.miroir.application.shared.ApiFailure;

import org.springframework.security.authentication.*;
import org.springframework.security.core.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

/** Adapts the existing issuer/claim/key contracts to Spring Authentication. */
public final class BearerAccountAuthenticationProvider implements AuthenticationProvider {
    private final IdentitySupport identity;

    public BearerAccountAuthenticationProvider(IdentitySupport identity) {
        this.identity = identity;
    }

    @Override
    public Authentication authenticate(Authentication authentication) {
        var token = (BearerAccountToken) authentication;
        try {
            var role = token.role();
            var account = identity.authenticate(token.getCredentials(), role.accountType(), false);
            var principal = new AuthenticatedAccount(account.id(), role, account);
            return UsernamePasswordAuthenticationToken.authenticated(
                    principal, null, List.of(new SimpleGrantedAuthority(role.authority())));
        } catch (ApiFailure failure) {
            throw new Failure(failure);
        } finally {
            token.eraseCredentials();
        }
    }

    @Override
    public boolean supports(Class<?> type) {
        return BearerAccountToken.class.isAssignableFrom(type);
    }

    public static final class Failure extends AuthenticationException {
        private final ApiFailure failure;

        public Failure(ApiFailure failure) {
            super(failure.getMessage(), failure);
            this.failure = failure;
        }

        public ApiFailure failure() {
            return failure;
        }
    }
}
