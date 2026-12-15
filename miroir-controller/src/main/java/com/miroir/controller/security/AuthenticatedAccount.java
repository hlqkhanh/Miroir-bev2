package com.miroir.controller.security;

import com.miroir.application.identity.model.AccountSnapshot;

import java.security.Principal;
import java.util.*;

/** A fresh, verified account snapshot for this request; never contains the bearer token. */
public record AuthenticatedAccount(String id, AccountRole role, AccountSnapshot account)
        implements Principal {
    @Override
    public String getName() {
        return id;
    }

    // Account documents may contain password hashes; do not expose them in security logs.
    @Override
    public String toString() {
        return "AuthenticatedAccount[id=" + id + ", role=" + role + "]";
    }
}
