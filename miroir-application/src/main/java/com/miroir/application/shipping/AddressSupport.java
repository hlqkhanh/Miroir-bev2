package com.miroir.application.shipping;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;

import java.util.*;

public final class AddressSupport {
    public final ReadStore store;
    private final AddressCommands commands;
    public final LocationsPort locations;

    public AddressSupport(ReadStore store, LocationsPort locations, AddressCommands commands) {
        this.store = store;
        this.commands = commands;
        this.locations = locations;
    }

    public com.miroir.application.shipping.model.NormalizedAddress normalize(
            com.miroir.application.shipping.command.AddressEditCommand input) {
        String name =
                ((input.recipientName() != null) ? str(input.recipientName()) : str(input.name()))
                        .trim();
        String phone = str(input.phone()).trim(), line = str(input.addressLine()).trim();
        DomainFailures.translate(
                () -> {
                    new com.miroir.domain.shipping.PostalContact(
                                    name,
                                    phone,
                                    line,
                                    str(input.provinceCode()),
                                    str(input.districtCode()),
                                    str(input.wardCode()),
                                    str(input.addressVersion()))
                            .validate();
                    return null;
                });
        var location =
                locations.resolve(
                        com.miroir.application.shipping.model.LocationSelection.from(input));
        var area = location.area();
        var contact =
                new com.miroir.domain.shipping.PostalContact(
                        name,
                        phone,
                        line,
                        area.provinceCode(),
                        area.districtCode(),
                        area.wardCode(),
                        location.v2() ? "v2" : "");
        String full =
                List.of(line, area.wardName(), area.districtName(), area.provinceName()).stream()
                        .filter(s -> !s.isBlank())
                        .collect(java.util.stream.Collectors.joining(", "));
        return new com.miroir.application.shipping.model.NormalizedAddress(
                str(input.label()).isBlank() ? "Khác" : str(input.label()).trim(),
                contact,
                location,
                full,
                false);
    }

    public List<Map<String, Object>> list(String userId, boolean v2) {
        var rows =
                store.find(
                        "user_addresses",
                        m("userId", userId),
                        m("isDefault", -1, "createdAt", -1),
                        0,
                        0);
        return v2 ? rows.stream().map(locations::migrate).toList() : rows;
    }

    public Map<String, Object> save(
            String user,
            String id,
            com.miroir.application.shipping.command.AddressEditCommand body) {
        return commands.save(user, id, body, this::normalize);
    }

    public Map<String, Object> defaultAddress(String user, String id) {
        return commands.select(user, id);
    }

    public Map<String, Object> remove(String user, String id) {
        return commands.remove(user, id);
    }

    public com.miroir.application.shipping.model.RecipientSnapshot recipient(
            String userId,
            com.miroir.application.commerce.command.CheckoutCommand command,
            String cartAddressId) {
        if (command.recipient() != null) {
            var input = command.recipient().addressCommand(command.setAsDefault());
            var normalized = normalize(input);
            if (command.saveAddress()) save(userId, null, input);
            return com.miroir.application.shipping.model.RecipientSnapshot.from(
                    normalized, command.recipient().note().trim());
        }
        String selected = command.selectedAddressId(cartAddressId);
        if (!str(selected).isBlank()) {
            var row =
                    commands.recipient(userId, selected)
                            .orElseThrow(() -> new ApiFailure(404, "Address was not found."));
            if ("v2".equals(command.addressVersion())) row = locations.migrateRecipient(row);
            require(
                    !row.requiresConfirmation(),
                    409,
                    "Vui lòng cập nhật địa chỉ theo danh mục sau sáp nhập trước khi đặt hàng.");
            if ("v2".equals(row.addressVersion())) {
                var selection =
                        com.miroir.application.shipping.model.LocationSelection.from(
                                row.addressCommand());
                if (!command.carrierLegacyWardCode().isBlank())
                    selection =
                            new com.miroir.application.shipping.model.LocationSelection(
                                    selection.addressVersion(),
                                    selection.provinceCode(),
                                    selection.districtCode(),
                                    selection.wardCode(),
                                    command.carrierLegacyWardCode());
                row = row.withLocation(locations.resolve(selection));
            }
            return row.withNote(command.note().trim());
        }
        return com.miroir.application.shipping.model.RecipientSnapshot.from(
                normalize(com.miroir.application.shipping.command.AddressEditCommand.empty()), "");
    }
}
