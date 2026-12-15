package com.miroir.application.identity.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ContactInput(
        String email,
        String phone,
        String address,
        String website,
        String facebook,
        String instagram) {
    public static ContactInput empty() {
        return new ContactInput(null, null, null, null, null, null);
    }
}
