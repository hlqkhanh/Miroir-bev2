package com.miroir.application.shipping.model;

import com.miroir.application.shipping.command.AddressEditCommand;
import com.miroir.domain.shipping.PostalContact;

import java.util.*;

/** Checkout address data, including which optional fields exist in an older saved address. */
public record RecipientSnapshot(
        PostalContact contact,
        ResolvedLocation.Area area,
        String fullAddress,
        String datasetVersion,
        String addressVersion,
        String carrierLegacyWardCode,
        ResolvedLocation.Area carrierAddress,
        String note,
        boolean requiresConfirmation,
        Set<Field> storedFields,
        String provinceAlias,
        String districtAlias,
        String wardAlias,
        String addressDetailAlias) {
    public enum Field {
        PHONE("phone"),
        PROVINCE_CODE("provinceCode"),
        PROVINCE_NAME("provinceName"),
        DISTRICT_CODE("districtCode"),
        DISTRICT_NAME("districtName"),
        WARD_CODE("wardCode"),
        WARD_NAME("wardName"),
        ADDRESS_LINE("addressLine"),
        FULL_ADDRESS("fullAddress"),
        DATASET_VERSION("datasetVersion");
        private final String key;

        Field(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }
    }

    public RecipientSnapshot {
        storedFields = Set.copyOf(storedFields);
    }

    public static RecipientSnapshot from(NormalizedAddress address, String note) {
        var location = address.location();
        return new RecipientSnapshot(
                address.contact(),
                location.area(),
                address.fullAddress(),
                location.datasetVersion(),
                location.v2() ? "v2" : "legacy",
                !location.v2() || location.carrierArea() == null
                        ? ""
                        : location.carrierArea().wardCode(),
                location.v2() ? location.carrierArea() : null,
                note,
                false,
                EnumSet.allOf(Field.class),
                null,
                null,
                null,
                null);
    }

    public RecipientSnapshot withNote(String value) {
        return new RecipientSnapshot(
                contact,
                area,
                fullAddress,
                datasetVersion,
                addressVersion,
                carrierLegacyWardCode,
                carrierAddress,
                value,
                requiresConfirmation,
                storedFields,
                provinceAlias,
                districtAlias,
                wardAlias,
                addressDetailAlias);
    }

    public RecipientSnapshot withLocation(ResolvedLocation location) {
        var fields = EnumSet.noneOf(Field.class);
        fields.addAll(storedFields);
        fields.addAll(
                EnumSet.of(
                        Field.PROVINCE_CODE,
                        Field.PROVINCE_NAME,
                        Field.DISTRICT_CODE,
                        Field.DISTRICT_NAME,
                        Field.WARD_CODE,
                        Field.WARD_NAME,
                        Field.DATASET_VERSION));
        var nextArea = location.area();
        var nextContact =
                new PostalContact(
                        contact.recipientName(),
                        contact.phone(),
                        contact.addressLine(),
                        nextArea.provinceCode(),
                        nextArea.districtCode(),
                        nextArea.wardCode(),
                        location.v2() ? "v2" : contact.addressVersion());
        return new RecipientSnapshot(
                nextContact,
                nextArea,
                fullAddress,
                location.datasetVersion(),
                location.v2() ? "v2" : addressVersion,
                location.v2()
                        ? (location.carrierArea() == null ? "" : location.carrierArea().wardCode())
                        : carrierLegacyWardCode,
                location.v2() ? location.carrierArea() : carrierAddress,
                note,
                requiresConfirmation,
                fields,
                provinceAlias,
                districtAlias,
                wardAlias,
                addressDetailAlias);
    }

    public AddressEditCommand addressCommand() {
        return new AddressEditCommand(
                contact.recipientName(),
                null,
                contact.phone(),
                null,
                contact.addressLine(),
                area.provinceCode(),
                area.provinceName(),
                area.districtCode(),
                area.districtName(),
                area.wardCode(),
                area.wardName(),
                addressVersion,
                carrierLegacyWardCode,
                note,
                null,
                null,
                provinceAlias,
                districtAlias,
                wardAlias,
                addressDetailAlias);
    }
}
