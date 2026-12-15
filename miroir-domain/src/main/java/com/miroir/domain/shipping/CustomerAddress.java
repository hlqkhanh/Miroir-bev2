package com.miroir.domain.shipping;

import java.time.Instant;

public record CustomerAddress(
        String id,
        String userId,
        PostalContact contact,
        Boolean defaultPatch,
        boolean isNew,
        Instant createdAt,
        Instant updatedAt) {
    public CustomerAddress {
        contact.validate();
    }
}
