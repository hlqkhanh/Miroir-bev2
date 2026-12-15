package com.miroir.application.shipping.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record CredentialsInput(String client_id, String api_token) {
    public static CredentialsInput empty() {
        return new CredentialsInput(null, null);
    }
}
