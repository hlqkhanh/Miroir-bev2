package com.miroir.application.identity.usecase;

import com.miroir.application.identity.IdentitySupport;
import java.util.Map;

public final class LoginAdminUseCase {
    private final IdentitySupport support;

    public LoginAdminUseCase(IdentitySupport support) {
        this.support = support;
    }

    public Map<String, Object> execute(com.miroir.application.identity.command.LoginCommand body) {
        return support.login(body, "admin");
    }
}
