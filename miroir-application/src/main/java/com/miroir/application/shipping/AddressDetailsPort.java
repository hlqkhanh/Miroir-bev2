package com.miroir.application.shipping;

import com.miroir.domain.shipping.CustomerAddress;

import java.util.Map;

public interface AddressDetailsPort {
    java.util.Optional<com.miroir.application.shipping.model.RecipientSnapshot> recipient(
            String userId, String addressId);

    Map<String, Object> find(String userId, String addressId);

    Map<String, Object> save(CustomerAddress address, Map<String, Object> details);

    record Stored(
            com.miroir.application.shipping.command.AddressEditCommand input,
            java.time.Instant createdAt) {}

    Stored stored(String userId, String addressId);

    Map<String, Object> save(
            CustomerAddress address,
            com.miroir.application.shipping.model.NormalizedAddress details);

    Map<String, Object> presentation(
            com.miroir.application.shipping.model.NormalizedAddress details);

    boolean selectedInCart(String userId, String addressId);
}
