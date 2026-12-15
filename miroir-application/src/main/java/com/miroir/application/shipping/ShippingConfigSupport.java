package com.miroir.application.shipping;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.identity.IdentitySupport;
import com.miroir.application.shared.*;

import java.util.*;

public final class ShippingConfigSupport {
    public com.miroir.application.shipping.model.ResolvedLocation resolveLocation(
            com.miroir.application.shipping.model.LocationSelection selection) {
        return locations.resolve(selection);
    }

    private final ReadStore store;
    private final IdentitySupport identity;
    private final LocationsPort locations;
    private final com.miroir.application.shipping.usecase.SaveShippingConfigurationUseCase
            saveConfiguration;

    public ShippingConfigSupport(
            ReadStore s,
            IdentitySupport i,
            LocationsPort l,
            com.miroir.application.shipping.usecase.SaveShippingConfigurationUseCase
                    saveConfiguration) {
        store = s;
        identity = i;
        locations = l;
        this.saveConfiguration = saveConfiguration;
    }

    public Map<String, Object> carrierAddress(Map<String, Object> a) {
        if (!"v2".equals(a.get("addressVersion"))) {
            require(
                    !text(a, "provinceName").isBlank()
                            && !text(a, "districtName").isBlank()
                            && !text(a, "wardName").isBlank(),
                    400,
                    "Vui lòng xác nhận đầy đủ khu vực giao hàng.");
            return a;
        }
        var normalized = locations.resolve(a);
        require(
                normalized.get("carrierAddress") != null,
                400,
                "Vui lòng xác nhận khu vực giao hàng để hãng vận chuyển tính đúng phí.");
        var out = copy(a);
        out.putAll(obj(normalized.get("carrierAddress")));
        out.putAll(m("addressVersion", "legacy", "administrativeAddress", normalized));
        return out;
    }

    public List<Map<String, Object>> configs(String shopId) {
        return store.find("shop_shipping_configs", m("shopId", shopId), m(), 0, 0);
    }

    public Map<String, Object> providerConfig(Map<String, Object> c) {
        var out = copy(c);
        var raw = obj(c.get("pickup_address"));
        var input = copy(raw);
        for (String k : List.of("province", "district", "ward"))
            if (text(input, k + "Name").isBlank()) input.put(k + "Name", raw.get(k + "_name"));
        var pickup = copy(raw);
        pickup.putAll(carrierAddress(input));
        for (String k : List.of("province", "district", "ward"))
            pickup.put(k + "_name", pickup.get(k + "Name"));
        out.put("pickup_address", pickup);
        return out;
    }

    public List<Map<String, Object>> list(String ownerId, boolean v2) {
        String shopId = identity.ownerShopId(ownerId);
        return configs(shopId).stream()
                .map(
                        c -> {
                            var out = copy(c);
                            var credentials = copy(obj(c.get("credentials")));
                            String token = text(credentials, "api_token");
                            if (!token.isEmpty())
                                credentials.put(
                                        "api_token",
                                        "******"
                                                + token.substring(Math.max(0, token.length() - 4)));
                            out.put("credentials", credentials);
                            var pickup = obj(c.get("pickup_address"));
                            if (v2
                                    && !pickup.isEmpty()
                                    && !"v2".equals(pickup.get("addressVersion"))) {
                                var input = copy(pickup);
                                for (String k : List.of("province", "district", "ward"))
                                    input.put(
                                            k + "Code",
                                            pickup.getOrDefault(
                                                    k + "Code", pickup.get(k + "_code")));
                                input.put("addressLine", pickup.get("address_detail"));
                                out.put("pickup_address", locations.migrate(input));
                            }
                            return out;
                        })
                .toList();
    }

    public Map<String, Object> save(
            String ownerId,
            String provider,
            com.miroir.application.shipping.command.ShippingConfigurationCommand inputCommand) {
        var shop = identity.ownerShop(ownerId);
        provider = provider.toUpperCase(Locale.ROOT);
        var filter = m("shopId", shop.get("id"), "provider", provider);
        var previous = store.one("shop_shipping_configs", filter);
        com.miroir.application.shipping.model.ShippingMetadata.Pickup pickup = null;
        boolean migrate = false;
        if ((inputCommand.pickup_address() != null)) {
            var input =
                    java.util.Objects.requireNonNullElseGet(
                            inputCommand.pickup_address(),
                            com.miroir.application.shipping.command.PickupAddressInput::empty);
            if ("v2".equals(str(input.addressVersion()))) {
                var location =
                        locations.resolve(
                                com.miroir.application.shipping.model.LocationSelection.from(
                                        input));
                require(
                        !str(input.address_detail()).isBlank() && !str(input.phone()).isBlank(),
                        400,
                        "Vui lòng nhập địa chỉ chi tiết và số điện thoại lấy hàng.");
                require(
                        location.carrierArea() != null,
                        400,
                        "Vui lòng xác nhận khu vực giao hàng để hãng vận chuyển tính đúng phí.");
                pickup =
                        new com.miroir.application.shipping.model.ShippingMetadata.CurrentPickup(
                                location,
                                str(input.address_detail()).trim(),
                                str(input.phone()).trim(),
                                str(input.contact_name()).isBlank()
                                        ? text(shop, "name")
                                        : str(input.contact_name()).trim());
                migrate =
                        previous != null
                                && previous.get("pickup_address") != null
                                && !"v2".equals(at(previous, "pickup_address.addressVersion"));
            } else
                pickup =
                        new com.miroir.application.shipping.model.ShippingMetadata
                                .ExistingFormatPickup(inputCommand.pickup_address());
        }
        String environment =
                inputCommand.environment() == null && previous != null
                        ? text(previous, "environment")
                        : inputCommand.environment() == null || inputCommand.environment().isBlank()
                                ? "SANDBOX"
                                : inputCommand.environment();
        com.miroir.domain.shared.Change<String> shopCode =
                inputCommand.shop_code() == null
                        ? com.miroir.domain.shared.Change.unchanged()
                        : com.miroir.domain.shared.Change.set(inputCommand.shop_code());
        var metadata =
                new com.miroir.application.shipping.model.ShippingMetadata(
                        environment, shopCode, pickup, migrate);
        var credentials =
                java.util.Objects.requireNonNullElseGet(
                        inputCommand.credentials(),
                        com.miroir.application.shipping.command.CredentialsInput::empty);
        saveConfiguration.execute(
                text(shop, "id"),
                provider,
                (inputCommand.is_active() != null)
                        ? Boolean.TRUE.equals(inputCommand.is_active())
                        : previous != null && yes(previous.get("is_active")),
                pickup != null,
                (inputCommand.credentials() != null),
                (credentials.client_id() != null) ? str(credentials.client_id()).trim() : null,
                str(credentials.api_token()),
                metadata);
        return store.one("shop_shipping_configs", filter);
    }
}
