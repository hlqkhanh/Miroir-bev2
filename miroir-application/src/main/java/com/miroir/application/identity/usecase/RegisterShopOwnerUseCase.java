package com.miroir.application.identity.usecase;

import com.miroir.application.identity.IdentitySupport;
import java.util.Map;

public final class RegisterShopOwnerUseCase {
    private final IdentitySupport support;

    public RegisterShopOwnerUseCase(IdentitySupport support) {
        this.support = support;
    }

    public Map<String, Object> execute(
            com.miroir.application.identity.command.RegistrationCommand body) {
        return support.register(body, "shop");
    }
}
