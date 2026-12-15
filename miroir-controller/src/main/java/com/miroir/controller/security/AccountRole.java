package com.miroir.controller.security;

public enum AccountRole {
    USER("user", "ROLE_USER"),
    SHOP_OWNER("shop", "ROLE_SHOP_OWNER"),
    ADMIN("admin", "ROLE_ADMIN");
    private final String accountType, authority;

    AccountRole(String accountType, String authority) {
        this.accountType = accountType;
        this.authority = authority;
    }

    public String accountType() {
        return accountType;
    }

    public String authority() {
        return authority;
    }
}
