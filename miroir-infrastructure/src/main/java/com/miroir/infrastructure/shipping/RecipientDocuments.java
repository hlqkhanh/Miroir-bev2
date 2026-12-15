package com.miroir.infrastructure.shipping;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shipping.model.RecipientSnapshot;
import com.miroir.application.shipping.model.ResolvedLocation;
import com.miroir.domain.shipping.PostalContact;

import java.util.*;

/** BSON/JSON presence is retained here without exposing a document to checkout business logic. */
public final class RecipientDocuments {
    private RecipientDocuments() {}

    private static String value(Map<String, Object> row, String field) {
        return row.get(field) == null ? null : str(row.get(field));
    }

    private static ResolvedLocation.Area area(Map<String, Object> row) {
        return new ResolvedLocation.Area(
                value(row, "provinceCode"),
                value(row, "provinceName"),
                value(row, "districtCode"),
                value(row, "districtName"),
                value(row, "wardCode"),
                value(row, "wardName"),
                value(row, "label"));
    }

    public static RecipientSnapshot read(Map<String, Object> row) {
        var fields = EnumSet.noneOf(RecipientSnapshot.Field.class);
        for (var field : RecipientSnapshot.Field.values())
            if (row.containsKey(field.key())) fields.add(field);
        String version =
                row.containsKey("addressVersion") ? value(row, "addressVersion") : "legacy";
        return new RecipientSnapshot(
                new PostalContact(
                        value(row, "recipientName"),
                        value(row, "phone"),
                        value(row, "addressLine"),
                        value(row, "provinceCode"),
                        value(row, "districtCode"),
                        value(row, "wardCode"),
                        version),
                area(row),
                value(row, "fullAddress"),
                value(row, "datasetVersion"),
                version,
                row.containsKey("carrierLegacyWardCode") ? value(row, "carrierLegacyWardCode") : "",
                row.get("carrierAddress") == null ? null : area(obj(row.get("carrierAddress"))),
                row.containsKey("note") ? value(row, "note") : "",
                yes(row.get("requiresAddressConfirmation")),
                fields,
                value(row, "province"),
                value(row, "district"),
                value(row, "ward"),
                value(row, "address_detail"));
    }

    public static Map<String, Object> order(RecipientSnapshot value) {
        var result = m();
        var area = value.area();
        for (var field : value.storedFields())
            result.put(
                    field.key(),
                    switch (field) {
                        case PHONE -> value.contact().phone();
                        case PROVINCE_CODE -> area.provinceCode();
                        case PROVINCE_NAME -> area.provinceName();
                        case DISTRICT_CODE -> area.districtCode();
                        case DISTRICT_NAME -> area.districtName();
                        case WARD_CODE -> area.wardCode();
                        case WARD_NAME -> area.wardName();
                        case ADDRESS_LINE -> value.contact().addressLine();
                        case FULL_ADDRESS -> value.fullAddress();
                        case DATASET_VERSION -> value.datasetVersion();
                    });
        result.putAll(
                m(
                        "name",
                        value.contact().recipientName(),
                        "note",
                        value.note(),
                        "addressVersion",
                        value.addressVersion(),
                        "carrierLegacyWardCode",
                        value.carrierLegacyWardCode(),
                        "carrierAddress",
                        value.carrierAddress() == null
                                ? null
                                : LocationDocuments.area(value.carrierAddress())));
        return result;
    }

    public static Map<String, Object> address(RecipientSnapshot value) {
        var result = order(value);
        result.remove("name");
        result.put("recipientName", value.contact().recipientName());
        result.put("requiresAddressConfirmation", value.requiresConfirmation());
        if (value.provinceAlias() != null) result.put("province", value.provinceAlias());
        if (value.districtAlias() != null) result.put("district", value.districtAlias());
        if (value.wardAlias() != null) result.put("ward", value.wardAlias());
        if (value.addressDetailAlias() != null)
            result.put("address_detail", value.addressDetailAlias());
        return result;
    }
}
