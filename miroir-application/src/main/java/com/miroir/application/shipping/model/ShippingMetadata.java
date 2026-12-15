package com.miroir.application.shipping.model;

import com.miroir.application.shipping.command.PickupAddressInput;
import com.miroir.domain.shared.Change;

public record ShippingMetadata(
        String environment, Change<String> shopCode, Pickup pickup, boolean preserveLegacyPickup) {
    public sealed interface Pickup permits CurrentPickup, ExistingFormatPickup {}

    public record CurrentPickup(
            ResolvedLocation location, String addressDetail, String phone, String contactName)
            implements Pickup {}

    public record ExistingFormatPickup(PickupAddressInput fields) implements Pickup {}
}
