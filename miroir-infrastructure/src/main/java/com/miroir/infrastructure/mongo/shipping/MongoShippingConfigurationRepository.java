package com.miroir.infrastructure.mongo.shipping;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.Store;
import com.miroir.application.shipping.ShippingConfigurationDetailsPort;
import com.miroir.domain.shipping.*;

import java.util.*;

public final class MongoShippingConfigurationRepository
        implements ShippingConfigurationRepository, ShippingConfigurationDetailsPort {
    private final Store store;

    public MongoShippingConfigurationRepository(Store store) {
        this.store = store;
    }

    public ShippingConfiguration find(String shop, String provider) {
        var row = store.one("shop_shipping_configs", m("shopId", shop, "provider", provider));
        var credentials = obj(row == null ? null : row.get("credentials"));
        return new ShippingConfiguration(
                shop,
                provider,
                row != null && row.get("pickup_address") != null,
                new ShippingConfiguration.Credentials(
                        credentials.get("client_id") == null
                                ? null
                                : text(credentials, "client_id"),
                        credentials.get("api_token") == null
                                ? null
                                : text(credentials, "api_token"),
                        credentials.containsKey("client_id"),
                        credentials.containsKey("api_token")));
    }

    public void save(ShippingConfiguration root) {
        var filter = m("shopId", root.shopId(), "provider", root.provider());
        var patch = m("is_active", root.active(), "updatedAt", Date.from(root.updatedAt()));
        if (root.credentialsChanged()) {
            var old = store.one("shop_shipping_configs", filter);
            var credentials = copy(obj(old == null ? null : old.get("credentials")));
            var c = root.credentials();
            if (c.clientPresent()) credentials.put("client_id", c.clientId());
            if (c.tokenPresent()) credentials.put("api_token", c.apiToken());
            patch.put("credentials", credentials);
        }
        store.update(
                "shop_shipping_configs",
                filter,
                m(
                        "$set",
                        patch,
                        "$setOnInsert",
                        m(
                                "createdAt",
                                Date.from(root.updatedAt()),
                                "shopId",
                                root.shopId(),
                                "provider",
                                root.provider())),
                false,
                true);
    }

    public void apply(String shop, String provider, Map<String, Object> metadata) {
        var patch = copy(metadata);
        for (String key :
                List.of(
                        "id",
                        "_id",
                        "shopId",
                        "provider",
                        "is_active",
                        "credentials",
                        "createdAt",
                        "updatedAt")) patch.remove(key);
        if (!patch.isEmpty())
            store.update(
                    "shop_shipping_configs",
                    m("shopId", shop, "provider", provider),
                    m("$set", patch),
                    false,
                    false);
    }

    public void applyMetadata(
            String shop,
            String provider,
            com.miroir.application.shipping.model.ShippingMetadata metadata) {
        var fields = m("environment", metadata.environment());
        if (metadata.shopCode().specified()) fields.put("shop_code", metadata.shopCode().value());
        var pickup = metadata.pickup();
        if (pickup
                instanceof
                com.miroir.application.shipping.model.ShippingMetadata.ExistingFormatPickup old) {
            var input = old.fields();
            var address =
                    m(
                            "addressVersion",
                            input.addressVersion(),
                            "provinceCode",
                            input.provinceCode(),
                            "districtCode",
                            input.districtCode(),
                            "wardCode",
                            input.wardCode(),
                            "province_code",
                            input.province_code(),
                            "district_code",
                            input.district_code(),
                            "ward_code",
                            input.ward_code(),
                            "province_name",
                            input.province_name(),
                            "district_name",
                            input.district_name(),
                            "ward_name",
                            input.ward_name(),
                            "address_detail",
                            input.address_detail(),
                            "phone",
                            input.phone(),
                            "contact_name",
                            input.contact_name(),
                            "carrierLegacyWardCode",
                            input.carrierLegacyWardCode());
            address.values().removeIf(Objects::isNull);
            fields.put("pickup_address", address);
        }
        if (pickup
                instanceof
                com.miroir.application.shipping.model.ShippingMetadata.CurrentPickup current) {
            var value =
                    com.miroir.infrastructure.shipping.LocationDocuments.resolved(
                            current.location());
            value.putAll(
                    m(
                            "address_detail",
                            current.addressDetail(),
                            "phone",
                            current.phone(),
                            "contact_name",
                            current.contactName()));
            fields.put("pickup_address", value);
        }
        if (metadata.preserveLegacyPickup()) {
            var before =
                    store.one("shop_shipping_configs", m("shopId", shop, "provider", provider));
            fields.put(
                    "legacy_pickup_address",
                    before.getOrDefault("legacy_pickup_address", before.get("pickup_address")));
        }
        apply(shop, provider, fields);
    }
}
