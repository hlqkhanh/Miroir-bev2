package com.miroir.application.shipping.model;

import com.miroir.domain.shipping.PostalContact;

public record NormalizedAddress(
        String label,
        PostalContact contact,
        ResolvedLocation location,
        String fullAddress,
        boolean migratingToV2) {}
