package com.miroir.domain.shipping;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;

public final class ShippingConfiguration {
    public record Credentials(
            String clientId, String apiToken, boolean clientPresent, boolean tokenPresent) {
        public Credentials merge(String client, String token) {
            boolean replaceToken = token != null && !token.isBlank() && !token.startsWith("******");
            return new Credentials(
                    client == null ? clientId : client.trim(),
                    replaceToken ? token.trim() : apiToken,
                    clientPresent || client != null,
                    tokenPresent || replaceToken);
        }
    }

    private final String shopId, provider;
    private final boolean pickupKnown;
    private Credentials credentials;
    private boolean active, credentialsChanged;
    private Instant updatedAt;

    public ShippingConfiguration(
            String shop, String provider, boolean pickup, Credentials credentials) {
        shopId = shop;
        this.provider = provider;
        pickupKnown = pickup;
        this.credentials = credentials;
    }

    public void configure(
            boolean active,
            boolean pickupProvided,
            boolean credentialsProvided,
            String client,
            String token,
            Instant now) {
        require(
                !active || pickupProvided || pickupKnown,
                Kind.INVALID_INPUT,
                "Vui lòng nhập địa chỉ lấy hàng trước khi bật vận chuyển.");
        this.active = active;
        updatedAt = now;
        if (credentialsProvided) {
            credentials = credentials.merge(client, token);
            credentialsChanged = true;
        }
    }

    public String shopId() {
        return shopId;
    }

    public String provider() {
        return provider;
    }

    public boolean active() {
        return active;
    }

    public Credentials credentials() {
        return credentials;
    }

    public boolean credentialsChanged() {
        return credentialsChanged;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
